package dev.folia.data.online

import dev.folia.data.online.login.LoginHttp
import dev.folia.data.online.login.LoginSessionStore
import dev.folia.domain.model.OnlineAlbum
import dev.folia.domain.model.OnlineArtist
import dev.folia.domain.model.OnlineAudioSource
import dev.folia.domain.model.OnlineErrorCode
import dev.folia.domain.model.OnlinePage
import dev.folia.domain.model.OnlineProviderError
import dev.folia.domain.model.OnlineSong
import dev.folia.domain.model.PlaybackSourceRef
import dev.folia.domain.model.ProviderCapabilities
import dev.folia.domain.repository.OnlineMusicProvider
import dev.folia.domain.repository.OnlinePlaybackProvider
import dev.folia.domain.repository.OnlineSearchProvider
import org.json.JSONObject

/**
 * 网易云音乐的在线能力：搜索 + 取流（`netease/netease.ts`）。
 *
 * 搜索 `GET /api/cloudsearch?keywords=&limit=&offset=`，取流
 * `GET /api/song/enhance/player/url?ids=[id]&br=320000`，两者都带登录 Cookie。
 * 没登录也能搜（游客可搜），但取流会因为没有版权/VIP 返空 —— 这时报
 * `subscription-required` 而不是假装成功。
 */
class NeteaseProvider(
    private val store: LoginSessionStore,
) : OnlineMusicProvider {

    override val id: String = "netease"
    override val displayName: String = "网易云音乐"

    override val capabilities: ProviderCapabilities = ProviderCapabilities(
        search = true,
        playback = true,
    )

    private val base = "https://music.163.com"

    private fun cookie(): String = store.credentials(id)["cookie"].orEmpty()

    private suspend fun api(path: String): JSONObject {
        val reply = try {
            LoginHttp.get(
                "$base$path",
                headers = mapOf(
                    "Referer" to "$base/",
                    "Cookie" to cookie().ifBlank { "os=pc" },
                    "User-Agent" to NETEASE_UA,
                ),
            )
        } catch (error: Exception) {
            throw OnlineProviderError(
                code = OnlineErrorCode.NETWORK,
                message = "连不上网易云：${error.message ?: "网络错误"}",
                providerId = id,
                cause = error,
            )
        }
        if (reply.status !in 200..299) {
            throw OnlineProviderError(
                code = OnlineErrorCode.SERVICE_UNAVAILABLE,
                message = "网易云返回 HTTP ${reply.status}",
                providerId = id,
                httpStatus = reply.status,
            )
        }
        return runCatching { JSONObject(reply.body) }.getOrElse {
            throw OnlineProviderError(OnlineErrorCode.INVALID_RESPONSE, "网易云返回的不是 JSON", id)
        }
    }

    private fun normalize(item: JSONObject): OnlineSong? {
        val songId = item.optLong("id").takeIf { it > 0 }?.toString() ?: return null
        val artistsJson = item.optJSONArray("ar") ?: item.optJSONArray("artists")
        val artists = if (artistsJson != null) {
            (0 until artistsJson.length()).mapNotNull { index ->
                val entry = artistsJson.optJSONObject(index) ?: return@mapNotNull null
                OnlineArtist(
                    id = entry.optLong("id").takeIf { it > 0 }?.toString(),
                    name = entry.optString("name").ifBlank { entry.optString("nickname") },
                )
            }
        } else {
            emptyList()
        }
        val albumJson = item.optJSONObject("al") ?: item.optJSONObject("album")
        return OnlineSong(
            id = songId,
            name = item.optString("name").ifBlank { "未命名" },
            artists = artists,
            album = albumJson?.let {
                OnlineAlbum(
                    id = it.optLong("id").takeIf { value -> value > 0 }?.toString(),
                    name = it.optString("name"),
                    coverUrl = it.optString("picUrl").replace("http://", "https://").ifBlank { null },
                )
            },
            durationMs = item.optLong("dt", item.optLong("duration", 0L)),
            sourceRef = PlaybackSourceRef.Online(providerId = this@NeteaseProvider.id, mediaId = songId),
        )
    }

    /** 歌词还没做（不撒谎：能力开关也不开）。 */
    override val lyrics: dev.folia.domain.repository.OnlineLyricsProvider? = null

    override val search: OnlineSearchProvider = object : OnlineSearchProvider {
        override suspend fun searchSongs(query: String, limit: Int, offset: Int): OnlinePage<OnlineSong> {
            if (query.isBlank()) return OnlinePage(emptyList(), 0, hasMore = false, nextOffset = offset)
            val encoded = java.net.URLEncoder.encode(query.trim(), "UTF-8")
            // /api/cloudsearch 已下线（直接 404），旧版 /api/search/get/web 仍然可用。
            val json = api("/api/search/get/web?csrf_token=&s=$encoded&type=1&offset=$offset&total=true&limit=$limit")
            val result = json.optJSONObject("result")
            val songs = result?.optJSONArray("songs")
            val items = if (songs != null) {
                (0 until songs.length()).mapNotNull { index ->
                    songs.optJSONObject(index)?.let { normalize(it) }
                }
            } else {
                emptyList()
            }
            val total = result?.optInt("songCount", -1)?.takeIf { it >= 0 }
            val nextOffset = offset + items.size
            return OnlinePage(
                items = items,
                total = total,
                hasMore = if (total != null) nextOffset < total else items.size == limit,
                nextOffset = nextOffset,
            )
        }
    }

    override val playback: OnlinePlaybackProvider = object : OnlinePlaybackProvider {
        override suspend fun getAudioSource(song: OnlineSong): OnlineAudioSource {
            val mediaId = song.sourceRef.mediaId
            val json = api("/api/song/enhance/player/url?ids=[$mediaId]&br=320000")
            val first = json.optJSONArray("data")?.optJSONObject(0)
            val url = first?.optString("url").orEmpty()
            if (url.isBlank()) {
                throw OnlineProviderError(
                    code = OnlineErrorCode.SUBSCRIPTION_REQUIRED,
                    message = "网易云没给播放地址（版权或会员限制）",
                    providerId = id,
                )
            }
            val expiresAt = first?.optLong("expi", 0)?.takeIf { it > 0 }?.let { it * 1000 }
            return OnlineAudioSource(
                url = url.replace("http://", "https://"),
                fetchedAt = System.currentTimeMillis(),
                expiresAt = expiresAt,
                quality = when (first?.optInt("br", 0) ?: 0) {
                    in 0..999_999 -> "standard"
                    in 1_000_000..2_000_000 -> "high"
                    else -> "lossless"
                },
            )
        }
    }

    private companion object {
        const val NETEASE_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    }
}