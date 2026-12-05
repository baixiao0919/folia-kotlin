package dev.folia.data.online

import org.json.JSONObject
import java.util.Base64

/**
 * 酷狗请求层（原始接口全部收在这里，别的文件不碰平台 URL）。
 *
 * 游客可用能力，每条都能在 sonnet 里找到对应实现：
 *  - 匿名搜索：`kugou/kugouTransport.ts:252-307` `requestKugouAnonymousSearch`
 *  - 游客取流：`kugou.js` `fetchKGPlayInfo` → `m.kugou.com/app/i/getSongInfo.php`
 *  - 歌词：`android/.../online/KugouNativeLyrics.kt:15-38`（krcs → lyrics 下载 LRC）
 *
 * 所有函数都是 suspend：内部的 [HttpJson] 会切到 IO 线程，调用方在主线程也能安全调。
 */
internal object KugouTransport {

    /** 搜索签名盐（`kugouTransport.ts:296`，与官方 Android 客户端的匿名签名一致）。 */
    private const val SEARCH_SIGN_SALT = "LnT6xpN3khm36zse0QzvmgTZ3waWdRSA"

    private const val SEARCH_ENDPOINT = "http://complexsearch.kugou.com/v2/search/song"
    private const val LEGACY_PLAY_INFO = "https://m.kugou.com/app/i/getSongInfo.php"
    private const val LYRIC_SEARCH = "https://krcs.kugou.com/search"
    private const val LYRIC_DOWNLOAD = "https://lyrics.kugou.com/download"

    /** 官方 Android 客户端 appid（`kugou.js:28-30` `KG_ANDROID_APPID`）。 */
    private const val ANDROID_APPID = "3116"

    /** Android 客户端 UA（`kugou.js:27` `KG_ANDROID_UA`）。 */
    private const val ANDROID_UA = "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi"

    // ---------------------------------------------------------------------
    // 搜索
    // ---------------------------------------------------------------------

    /**
     * 匿名搜索（游客可用）。
     *
     * 参数顺序无关：签名按 key 排序后再拼，服务端也这么算。
     * `clienttime` 用秒、`mid` 用同一毫秒时间戳的 md5 —— 两者必须来自同一次取时，
     * 否则服务端会判签名过期。
     */
    suspend fun search(keyword: String, page: Int, pageSize: Int, device: KugouDevice): JSONObject {
        val clientTimeMs = System.currentTimeMillis()
        val clientTimeSec = clientTimeMs / 1000

        val params = linkedMapOf(
            "sorttype" to "0",
            "keyword" to keyword,
            "pagesize" to pageSize.toString(),
            "page" to page.toString(),
            "userid" to "0",
            "appid" to ANDROID_APPID,
            "token" to "",
            "clienttime" to clientTimeSec.toString(),
            "iscorrection" to "1",
            "uuid" to "-",
            "mid" to device.mid,
            "dfid" to "-",
            "clientver" to "11070",
            "platform" to "AndroidFilter",
        )
        val signatureSource = params.keys.sorted().joinToString("") { key -> "$key=${params[key]}" }
        val signature = md5Hex(SEARCH_SIGN_SALT + signatureSource + SEARCH_SIGN_SALT)

        val query = params.entries.joinToString("&") { (key, value) ->
            "${key.urlEncoded()}=${value.urlEncoded()}"
        } + "&signature=${signature.urlEncoded()}"

        return HttpJson.getJson(
            "$SEARCH_ENDPOINT?$query",
            headers = mapOf(
                "User-Agent" to "Android14-1070-11070-201-0-SearchSong-wifi",
                "KG-Rec" to "1",
                "KG-RC" to "1",
                "KG-CLIENTTIMEMS" to clientTimeMs.toString(),
                "mid" to device.mid,
                "x-router" to "complexsearch.kugou.com",
            ),
        )
    }

    /**
     * 游客取流的结果。
     *
     * 把「没给地址」和「为什么没给」一起带回来：酷狗的付费曲会回
     * `{"url":"", "error":"需要付费", "pay_type":3}`，把它压成一句「失败」会让用户
     * 反复点同一首，而实际上这首本来就播不了（契约 01 §6.2 的 `subscription-required`）。
     */
    data class PlayInfo(
        val url: String?,
        val reason: String?,
        val payType: Int,
    )

    /** 游客取流（免费曲的兜底通道）。 */
    suspend fun playInfo(
        hash: String,
        albumAudioId: String?,
        device: KugouDevice,
    ): PlayInfo {
        if (!HASH_PATTERN.matches(hash)) return PlayInfo(null, "hash 不合法", 0)
        val query = buildString {
            append("cmd=playInfo&hash=").append(hash.urlEncoded())
            if (!albumAudioId.isNullOrBlank()) {
                append("&album_audio_id=").append(albumAudioId.urlEncoded())
            }
        }
        val body = HttpJson.getJson(
            "$LEGACY_PLAY_INFO?$query",
            headers = mapOf(
                "User-Agent" to ANDROID_UA,
                "Referer" to "https://m.kugou.com/",
                "Cookie" to "dfid=${device.dfid}",
            ),
        )
        val url = firstHttpUrl(body.optString("url", ""))
            ?: firstHttpUrl(body.optString("play_url", ""))
            ?: firstHttpUrl(body.optString("backup_url", ""))
        val reason = body.optString("error", "").trim().ifEmpty { null }
        return PlayInfo(url = url, reason = reason, payType = body.optInt("pay_type", 0))
    }

    // ---------------------------------------------------------------------
    // 歌词
    // ---------------------------------------------------------------------

    /**
     * 歌词。返回带时间轴的 LRC 原文；拿不到返回 null。
     *
     * `krcs/search` 返回候选列表（同一 hash 常有多份，含翻译/罗马音），
     * 逐个下载到第一份**真的含时间戳**的为止 —— 服务端偶尔 HTTP 200 但内容是
     * `No Action Found!`，只看状态码会把空文本当成歌词。
     */
    suspend fun lyric(hash: String): String? {
        if (!HASH_PATTERN.matches(hash)) return null
        val search = HttpJson.getJson(
            "$LYRIC_SEARCH?ver=1&man=yes&client=mobi&hash=$hash&lrctxt=1",
            headers = LYRIC_HEADERS,
        )
        val candidates = search.optJSONArray("candidates") ?: return null
        for (index in 0 until minOf(candidates.length(), 4)) {
            val candidate = candidates.optJSONObject(index) ?: continue
            val id = candidate.optString("id", "")
            val accessKey = candidate.optString("accesskey", "")
            if (id.isEmpty() || accessKey.isEmpty()) continue
            val body = runCatching {
                HttpJson.getJson(
                    "$LYRIC_DOWNLOAD?ver=1&client=pc&id=${id.urlEncoded()}" +
                        "&accesskey=${accessKey.urlEncoded()}&fmt=lrc&charset=utf8",
                    headers = LYRIC_HEADERS,
                )
            }.getOrNull() ?: continue
            val content = body.optString("content", "")
            if (content.isEmpty()) continue
            val text = runCatching {
                String(Base64.getDecoder().decode(content.replace(Regex("\\s"), "")), Charsets.UTF_8)
            }.getOrNull() ?: continue
            if (TIMESTAMP.containsMatchIn(text)) return text
        }
        return null
    }

    private val LYRIC_HEADERS = mapOf(
        "User-Agent" to "Mozilla/5.0",
        "Referer" to "https://www.kugou.com/",
    )

    // ---------------------------------------------------------------------
    // 内部
    // ---------------------------------------------------------------------

    /** 酷狗 hash 是 32 位 hex；不合规的直接判死，别把脏参数发给平台。 */
    private val HASH_PATTERN = Regex("[a-fA-F0-9]{32}")

    /** LRC 时间戳：`[mm:ss]` / `[mm:ss.xx]` / `[mm:ss:xx]`。 */
    val TIMESTAMP = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]")

    private fun firstHttpUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.length < 8) return null
        return trimmed.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
    }
}
