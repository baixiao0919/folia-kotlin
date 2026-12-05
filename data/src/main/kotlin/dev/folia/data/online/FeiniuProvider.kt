package dev.folia.data.online

import dev.folia.data.online.login.FeiniuLoginClient
import dev.folia.data.online.login.LoginHttp
import dev.folia.domain.model.OnlineAlbum
import dev.folia.domain.model.OnlineArtist
import dev.folia.domain.model.OnlineAudioSource
import dev.folia.domain.model.OnlineErrorCode
import dev.folia.domain.model.OnlineLyricsResult
import dev.folia.domain.model.OnlinePage
import dev.folia.domain.model.OnlineProviderError
import dev.folia.domain.model.OnlineSong
import dev.folia.domain.model.PlaybackSourceRef
import dev.folia.domain.model.ProviderCapabilities
import dev.folia.domain.model.TimedLine
import dev.folia.domain.repository.OnlineLyricsProvider
import dev.folia.domain.repository.OnlineMusicProvider
import dev.folia.domain.repository.OnlinePlaybackProvider
import dev.folia.domain.repository.OnlineSearchProvider
import org.json.JSONArray
import org.json.JSONObject

/**
 * 飞牛（fnOS 官方音乐服务器）的在线能力：搜索、取流、歌词。
 *
 * 对应 sonnet `src/services/onlineMusic/fnmusic/fnmusicProvider.ts`：
 *  - 搜索 `GET /music/api/v1/search/track?q=&page=&size=`
 *  - 取流 `GET /music/api/v1/track/stream?guid=`（地址本身不带鉴权，必须带 `music-token` cookie）
 *  - 歌词 `GET /music/api/v1/lyric/list?trackGUID=`
 *
 * 认证与服务器地址全部来自登录留下的会话（[FeiniuLoginClient.session]），
 * 所以没登录时这个平台不会出现在可用音源里 —— 能力开关不能撒谎。
 */
class FeiniuProvider(
    private val login: FeiniuLoginClient,
) : OnlineMusicProvider {

    override val id: String = "feiniu"
    override val displayName: String = "飞牛"

    override val capabilities: ProviderCapabilities = ProviderCapabilities(
        search = true,
        playback = true,
        lyrics = true,
    )

    private data class Session(val base: String, val token: String)

    private fun session(): Session {
        val (base, token, _) = login.session() ?: throw OnlineProviderError(
            code = OnlineErrorCode.AUTH_REQUIRED,
            message = "飞牛还没登录",
            providerId = id,
        )
        return Session(base, token)
    }

    private fun cookie(token: String): String = "music-token=$token"

    private suspend fun api(
        session: Session,
        path: String,
        query: Map<String, String> = emptyMap(),
    ): JSONObject {
        val suffix = if (query.isEmpty()) "" else query.entries.joinToString("&", prefix = "?") {
            "${it.key}=${java.net.URLEncoder.encode(it.value, "UTF-8")}"
        }
        val reply = try {
            LoginHttp.get(
                "${session.base}/music/api/v1$path$suffix",
                headers = mapOf("Accept" to "application/json"),
                cookie = cookie(session.token),
                insecureTls = session.base.startsWith("https://") && isPrivateHost(session.base),
            )
        } catch (error: Exception) {
            throw OnlineProviderError(
                code = OnlineErrorCode.NETWORK,
                message = "连不上飞牛：${error.message ?: "网络错误"}",
                providerId = id,
                cause = error,
            )
        }
        if (reply.status !in 200..299) {
            throw OnlineProviderError(
                code = OnlineErrorCode.SERVICE_UNAVAILABLE,
                message = "飞牛返回 HTTP ${reply.status}",
                providerId = id,
                httpStatus = reply.status,
            )
        }
        val json = runCatching { JSONObject(reply.body) }.getOrElse {
            throw OnlineProviderError(OnlineErrorCode.INVALID_RESPONSE, "飞牛返回的不是 JSON", id)
        }
        val code = json.optInt("code", 0)
        // 信封：{code,msg,data}，0/200 才是成功（fnmusicApiBridge.cjs 的 SUCCESS_CODES）。
        if (code != 0 && code != 200) {
            val message = json.optString("msg").ifBlank { "code=$code" }
            throw OnlineProviderError(
                code = if (code == 401 || code == 120001) OnlineErrorCode.AUTH_REQUIRED else OnlineErrorCode.INVALID_RESPONSE,
                message = "飞牛：$message",
                providerId = id,
            )
        }
        return json
    }

    /** 歌曲对象 → [OnlineSong]：`artists` 是对象数组，`album.coverId` 拼封面地址。 */
    private fun normalize(item: JSONObject, base: String): OnlineSong? {
        val guid = item.optString("guid").ifBlank { item.optString("id") }
        if (guid.isBlank()) return null
        val artistArray = item.optJSONArray("artists")
        val artists = if (artistArray != null) {
            (0 until artistArray.length()).mapNotNull { index ->
                val entry = artistArray.optJSONObject(index)
                val name = entry?.optString("name")?.takeIf { it.isNotBlank() }
                    ?: artistArray.optString(index).takeIf { it.isNotBlank() }
                name?.let { OnlineArtist(id = entry?.optString("guid"), name = it) }
            }
        } else {
            emptyList()
        }
        val albumJson = item.optJSONObject("album")
        val album = albumJson?.let {
            val coverId = it.optString("coverId")
            OnlineAlbum(
                id = it.optString("guid").ifBlank { null },
                name = it.optString("name"),
                coverUrl = coverId.takeIf { value -> value.isNotBlank() }?.let { value ->
                    "$base/music/api/v1/static/cover?coverId=$value&size=480"
                },
            )
        }
        return OnlineSong(
            id = guid,
            name = item.optString("title").ifBlank { item.optString("name") }.ifBlank { "未命名" },
            artists = artists,
            album = album,
            durationMs = item.optLong("duration", 0L),
            sourceRef = PlaybackSourceRef.Online(providerId = id, mediaId = guid),
        )
    }

    override val search: OnlineSearchProvider = object : OnlineSearchProvider {
        override suspend fun searchSongs(query: String, limit: Int, offset: Int): OnlinePage<OnlineSong> {
            if (query.isBlank()) return OnlinePage(emptyList(), 0, hasMore = false, nextOffset = offset)
            val session = session()
            val page = offset / limit + 1
            val json = api(session, "/search/track", mapOf("q" to query.trim(), "page" to "$page", "size" to "$limit"))
            val data = json.optJSONObject("data")
            val list: JSONArray = data?.optJSONArray("list") ?: json.optJSONArray("list") ?: JSONArray()
            val total = data?.optInt("total", -1)?.takeIf { it >= 0 } ?: json.optInt("total", -1).takeIf { it >= 0 }
            val songs = (0 until list.length()).mapNotNull { index ->
                list.optJSONObject(index)?.let { normalize(it, session.base) }
            }
            val nextOffset = offset + list.length()
            return OnlinePage(
                items = songs,
                total = total,
                hasMore = if (total != null) nextOffset < total else list.length() == limit,
                nextOffset = nextOffset,
            )
        }
    }

    override val playback: OnlinePlaybackProvider = object : OnlinePlaybackProvider {
        override val audioQualityLevels: List<String> = listOf("standard")

        override suspend fun getAudioSource(song: OnlineSong): OnlineAudioSource {
            val session = session()
            val guid = song.sourceRef.mediaId
            val url = "${session.base}/music/api/v1/track/stream?guid=" +
                java.net.URLEncoder.encode(guid, "UTF-8")
            return OnlineAudioSource(
                url = url,
                fetchedAt = System.currentTimeMillis(),
                quality = "standard",
                headers = mapOf("Cookie" to cookie(session.token), "Accept" to "*/*"),
            )
        }
    }

    override val lyrics: OnlineLyricsProvider = object : OnlineLyricsProvider {
        override suspend fun getLyrics(song: OnlineSong): OnlineLyricsResult {
            val session = session()
            val json = runCatching {
                api(session, "/lyric/list", mapOf("trackGUID" to song.sourceRef.mediaId))
            }.getOrNull() ?: return OnlineLyricsResult(null, false)
            val data = json.optJSONObject("data")
            val list = data?.optJSONArray("list") ?: JSONArray()
            if (list.length() == 0) return OnlineLyricsResult(null, false)
            val preferred = data?.optInt("preferred", 0) ?: 0
            val order = buildList {
                if (preferred in 0 until list.length()) add(preferred)
                (0 until list.length()).forEach { if (it != preferred) add(it) }
            }
            for (index in order) {
                val entry = list.optJSONObject(index) ?: continue
                val raw = entry.optString("lrc").ifBlank { entry.optString("content") }
                if (raw.isBlank()) continue
                return OnlineLyricsResult(parseLrc(raw), false)
            }
            return OnlineLyricsResult(null, false)
        }
    }

    /** 简单 LRC 解析：`[mm:ss.xx]词`，多时间标签的行按每个时间各出一行。 */
    private fun parseLrc(raw: String): List<TimedLine> {
        val lines = mutableListOf<TimedLine>()
        val pattern = Regex("\\[(\\d{1,2}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
        raw.lineSequence().forEach { line ->
            val stamps = pattern.findAll(line).toList()
            if (stamps.isEmpty()) return@forEach
            val text = line.substring(stamps.last().range.last + 1).trim()
            if (text.isEmpty()) return@forEach
            stamps.forEach { stamp ->
                val minute = stamp.groupValues[1].toLongOrNull() ?: return@forEach
                val second = stamp.groupValues[2].toLongOrNull() ?: 0L
                val fraction = stamp.groupValues[3]
                val millis = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLong() * 100
                    2 -> fraction.toLong() * 10
                    else -> fraction.take(3).toLong()
                }
                lines += TimedLine(minute * 60_000 + second * 1_000 + millis, text)
            }
        }
        lines.sortBy { it.timeMs }
        return lines
    }

    private fun isPrivateHost(base: String): Boolean {
        val host = runCatching { java.net.URI(base).host?.lowercase() }.getOrNull() ?: return false
        if (host == "localhost" || host == "127.0.0.1") return true
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() != null }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31)
        }
        return host.endsWith(".local")
    }
}