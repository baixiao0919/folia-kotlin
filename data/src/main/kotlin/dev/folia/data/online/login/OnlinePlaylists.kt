package dev.folia.data.online.login

import org.json.JSONObject

/** 线上的一个歌单（各平台统一形状）。 */
data class ProviderPlaylist(
    val providerId: String,
    val id: String,
    val name: String,
    val trackCount: Int,
    val coverUrl: String? = null,
    /** 这一类是哪一种：`playlist` 自建歌单、`album` 专辑、`liked` 我喜欢的、`all` 全部歌曲。 */
    val kind: String = "playlist",
)

/** 线上歌单里的一首歌（先只取展示需要的字段）。 */
data class ProviderPlaylistTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    /** 曲目封面地址（没有就是 null，界面画占位）。 */
    val coverUrl: String? = null,
)

/**
 * 「我的歌单」按平台对接：登录了哪个平台，就由那个平台的客户端取它的歌单。
 *
 * sonnet 里这是 `provider.library.getUserPlaylists / getPlaylistTracks`（每个 provider
 * 各实现一份）；安卓这边先定义一个窄接口，平台的协议细节留在各自的实现里。
 */
interface OnlinePlaylistClient {
    val providerId: String

    /** 这个平台当前登录的账号能不能取歌单（没登录返回 null）。 */
    suspend fun playlists(): List<ProviderPlaylist>?

    suspend fun tracks(playlistId: String): List<ProviderPlaylistTrack>

    /**
     * 取一张封面图（歌单/专辑封面）。平台的图大多要带登录凭据，所以由客户端自己去取，
     * 界面只认 URL 当键。默认不去取（没有实现的平台返回 null，界面显示占位）。
     */
    suspend fun cover(url: String): ByteArray? = null
}

/**
 * 飞牛 fnMusic 的歌单（对照 `src/services/onlineMusic/fnmusic/fnmusicProvider.ts`）：
 * - 列表 `GET /music/api/v1/playlist/list?page=&size=`；
 * - 曲目 `GET /music/api/v1/track/playlist-detail/list?playlistGUID=&page=&size=`。
 * 认证就是登录拿到的 `music-token` cookie。
 */
class FeiniuPlaylistClient(
    private val login: FeiniuLoginClient,
) : OnlinePlaylistClient {

    override val providerId = "feiniu"

    /** 「我喜欢的音乐」与「全部歌曲」在 sonnet 里是固定 id 的伪歌单（feiniuCatalog.ts）。 */
    private companion object {
        const val FAVORITE_ID = "favorite"
        const val ALL_TRACKS_ID = "all-tracks"
        const val API = "/music/api/v1"
    }

    override suspend fun playlists(): List<ProviderPlaylist>? {
        val (base, token, _) = login.session() ?: return null
        val pinned = mutableListOf(
            ProviderPlaylist(providerId, ALL_TRACKS_ID, "全部歌曲", trackCount(base, token, API), null, "all"),
            ProviderPlaylist(providerId, FAVORITE_ID, "我喜欢的音乐", 0, null, "liked"),
        )
        pinned += fetchCollections(base, token, "$API/playlist/list", "playlist")
        // 专辑跟歌单并列出现在 sonnet 的「我的音乐」里，这里也一样挂上去。
        pinned += fetchCollections(base, token, "$API/album/list", "album")
        return pinned
    }

    private suspend fun fetchCollections(
        base: String,
        token: String,
        path: String,
        kind: String,
    ): List<ProviderPlaylist> = try {
        val reply = LoginHttp.get(
            "$base$path?page=1&size=200",
            headers = mapOf("Accept" to "application/json"),
            cookie = "music-token=${token.urlEncode()}",
            insecureTls = base.isPrivateBase(),
        )
        val json = JSONObject(reply.body)
        val data = json.optJSONObject("data") ?: JSONObject()
        val list = data.optJSONArray("list") ?: data.optJSONArray("items") ?: org.json.JSONArray()
        (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("guid").ifBlank { item.optString("id") }
            if (id.isBlank()) return@mapNotNull null
            ProviderPlaylist(
                providerId = providerId,
                id = id,
                name = item.optString("name").ifBlank { "未命名" },
                trackCount = item.optInt("trackCount", 0),
                // 封面就是这一个字段拼出来的地址（feiniuTransport.ts:289 feiniuCoverUrl）。
                coverUrl = item.optString("coverId").takeIf { it.isNotBlank() }?.let { coverId ->
                    "$base$API/static/cover?coverId=${coverId.urlEncode()}&size=480"
                },
                kind = kind,
            )
        }
    } catch (_: Throwable) {
        emptyList()
    }

    private suspend fun trackCount(base: String, token: String, api: String): Int = runCatching {
        val reply = LoginHttp.get(
            "$base$api/track/list?page=1&size=1",
            headers = mapOf("Accept" to "application/json"),
            cookie = "music-token=${token.urlEncode()}",
            insecureTls = base.isPrivateBase(),
        )
        val data = JSONObject(reply.body).optJSONObject("data") ?: return@runCatching 0
        data.optInt("total", 0)
    }.getOrDefault(0)

    override suspend fun tracks(playlistId: String): List<ProviderPlaylistTrack> {
        val (base, token, _) = login.session() ?: return emptyList()
        val path = when (playlistId) {
            FAVORITE_ID -> "$API/favorite-track/list"
            ALL_TRACKS_ID -> "$API/track/list"
            else -> "$API/track/playlist-detail/list?playlistGUID=${playlistId.urlEncode()}&"
        }
        val url = if (path.endsWith("&")) "$base$path" + "page=1&size=500"
        else "$base$path" + "?page=1&size=500"
        val reply = runCatching {
            LoginHttp.get(
                url,
                headers = mapOf("Accept" to "application/json"),
                cookie = "music-token=${token.urlEncode()}",
                insecureTls = base.isPrivateBase(),
            )
        }.getOrNull() ?: return emptyList()
        val json = runCatching { JSONObject(reply.body) }.getOrNull() ?: return emptyList()
        val data = json.optJSONObject("data") ?: return emptyList()
        val list = data.optJSONArray("list") ?: data.optJSONArray("items") ?: return emptyList()
        return (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val artistsJson = item.optJSONArray("artists")
            val artistNames = if (artistsJson != null) {
                (0 until artistsJson.length()).mapNotNull { i ->
                    val entry = artistsJson.optJSONObject(i)
                    entry?.optString("name")?.takeIf { it.isNotBlank() }
                        ?: artistsJson.optString(i).takeIf { it.isNotBlank() }
                }.joinToString("/")
            } else {
                item.optString("artistName")
            }
            ProviderPlaylistTrack(
                id = item.optString("guid").ifBlank { item.optString("id") },
                title = item.optString("title").ifBlank { item.optString("name") }.ifBlank { "未命名" },
                artist = artistNames,
                album = item.optString("albumName"),
                coverUrl = item.optString("coverId").takeIf { it.isNotBlank() }?.let { coverId ->
                    "$base$API/static/cover?coverId=${coverId.urlEncode()}&size=240"
                },
            )
        }
    }

    override suspend fun cover(url: String): ByteArray? {
        val (_, token, _) = login.session() ?: return null
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return null
        return runCatching {
            LoginHttp.getBytes(
                url,
                cookie = "music-token=${token.urlEncode()}",
                insecureTls = url.lowercase().startsWith("http://") || isPrivateHostName(host),
            )
        }.getOrNull()
    }

    private fun isPrivateHostName(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() != null }) {
            val a = parts[0].toInt(); val b = parts[1].toInt()
            return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31)
        }
        return host == "localhost"
    }

    private fun String.isPrivateBase(): Boolean {
        val raw = lowercase()
        return raw.startsWith("http://") || raw.contains("://192.168.") || raw.contains("://10.")
    }
}

/**
 * 网易云「我的歌单」：`GET /api/user/playlist`（sonnet `netease.ts:900` 就是这一条，
 * 参数 uid / limit / offset）。uid 不在登录凭据里，先用 cookie 问 `/api/nuser/account/get` 拿。
 */
class NeteasePlaylistClient(
    private val store: LoginSessionStore,
) : OnlinePlaylistClient {

    override val providerId = "netease"
    private val base = "https://music.163.com"

    private fun cookie(): String = store.credentials(providerId)["cookie"].orEmpty()

    private suspend fun uid(): String? {
        val raw = store.read(providerId)?.first?.id.orEmpty()
        if (raw.isNotBlank() && raw.all { it.isDigit() }) return raw
        val reply = runCatching {
            LoginHttp.get(
                "$base/api/nuser/account/get",
                headers = mapOf("Referer" to "$base/", "Cookie" to cookie()),
            )
        }.getOrNull() ?: return null
        val json = runCatching { JSONObject(reply.body) }.getOrNull() ?: return null
        val profile = json.optJSONObject("profile") ?: json.optJSONObject("account") ?: return null
        val id = profile.optLong("userId").takeIf { it > 0 } ?: profile.optLong("id").takeIf { it > 0 }
        return id?.toString()
    }

    override suspend fun playlists(): List<ProviderPlaylist>? {
        val cookie = cookie()
        if (cookie.isBlank()) return null
        val uid = uid() ?: return null
        val reply = runCatching {
            LoginHttp.get(
                "$base/api/user/playlist?uid=$uid&limit=500&offset=0",
                headers = mapOf("Referer" to "$base/", "Cookie" to cookie),
            )
        }.getOrNull() ?: return null
        val json = runCatching { JSONObject(reply.body) }.getOrNull() ?: return null
        val list = json.optJSONArray("playlist") ?: return null
        return (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optLong("id").toString()
            if (id == "0") return@mapNotNull null
            ProviderPlaylist(
                providerId = providerId,
                id = id,
                name = item.optString("name").ifBlank { "未命名歌单" },
                trackCount = item.optInt("trackCount", 0),
                coverUrl = item.optString("coverImgUrl").replace("http://", "https://").ifBlank { null },
            )
        }
    }

    override suspend fun tracks(playlistId: String): List<ProviderPlaylistTrack> {
        val cookie = cookie()
        if (cookie.isBlank()) return emptyList()
        val reply = runCatching {
            LoginHttp.get(
                "$base/api/playlist/track/all?id=$playlistId&limit=500&offset=0",
                headers = mapOf("Referer" to "$base/", "Cookie" to cookie),
            )
        }.getOrNull() ?: return emptyList()
        val json = runCatching { JSONObject(reply.body) }.getOrNull() ?: return emptyList()
        val songs = json.optJSONArray("songs") ?: return emptyList()
        return (0 until songs.length()).mapNotNull { index ->
            val song = songs.optJSONObject(index) ?: return@mapNotNull null
            val artists = song.optJSONArray("ar")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name") }
                    .filter { it.isNotBlank() }.joinToString("/")
            }.orEmpty().ifBlank { song.optJSONObject("al")?.optString("name").orEmpty() }
            ProviderPlaylistTrack(
                id = song.optLong("id").toString(),
                title = song.optString("name").ifBlank { "未命名" },
                artist = artists,
                album = song.optJSONObject("al")?.optString("name").orEmpty(),
            )
        }
    }
}

/**
 * 波点「我的歌单」：sonnet `bodian.js` 的 `user_playlists` 一次问三条 ——
 * `service/playlist/userCreate`（自建）、`service/playlist/fond`（喜欢）、
 * `service/collect/4/list`（收藏）。签名和请求头与登录一致，直接复用同一个客户端。
 */
class BodianPlaylistClient(
    private val login: BodianLoginClient,
) : OnlinePlaylistClient {

    override val providerId = "bodian"

    override suspend fun playlists(): List<ProviderPlaylist>? {
        val out = mutableListOf<ProviderPlaylist>()
        runCatching { login.api("service/playlist/userCreate") }.getOrNull()?.let { out += rows(it) }
        runCatching { login.api("service/playlist/fond") }.getOrNull()?.let { out += rows(it) }
        runCatching { login.api("service/collect/4/list", mapOf("page" to "1", "size" to "200")) }
            .getOrNull()?.let { out += rows(it) }
        return out.distinctBy { it.id }.ifEmpty { null }
    }

    private fun rows(json: JSONObject): List<ProviderPlaylist> {
        val data = json.optJSONObject("data") ?: json
        val list = data.optJSONArray("playLists")
            ?: data.optJSONArray("list")
            ?: data.optJSONArray("data")
            ?: return emptyList()
        return (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id").ifBlank { item.optString("playListId") }
            if (id.isBlank()) return@mapNotNull null
            ProviderPlaylist(
                providerId = providerId,
                id = id,
                name = item.optString("name").ifBlank { item.optString("title") }.ifBlank { "未命名歌单" },
                trackCount = item.optInt("songNum", item.optInt("count", 0)),
                coverUrl = item.optString("cover").ifBlank { item.optString("pic") }.ifBlank { null },
            )
        }
    }

    override suspend fun tracks(playlistId: String): List<ProviderPlaylistTrack> {
        val json = runCatching {
            login.api("service/playlist/song", mapOf("playListId" to playlistId, "page" to "1", "size" to "500"))
        }.getOrNull() ?: return emptyList()
        val data = json.optJSONObject("data") ?: json
        val list = data.optJSONArray("list") ?: data.optJSONArray("songs") ?: return emptyList()
        return (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            ProviderPlaylistTrack(
                id = item.optString("rid").ifBlank { item.optString("id") },
                title = item.optString("name").ifBlank { item.optString("songName") }.ifBlank { "未命名" },
                artist = item.optString("artist").ifBlank { item.optString("singer") },
                album = item.optString("album"),
            )
        }
    }
}

/** 所有平台歌单客户端的集合：界面按「登录了哪个平台」去问对应那家。 */
class OnlinePlaylistClients(
    private val clients: List<OnlinePlaylistClient>,
) {
    fun of(providerId: String): OnlinePlaylistClient? = clients.firstOrNull { it.providerId == providerId }

    fun all(): List<OnlinePlaylistClient> = clients
}
