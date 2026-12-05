package dev.folia.player.state.home

import dev.folia.domain.model.Playlist
import dev.folia.domain.model.Track
import java.text.Collator
import java.util.Locale

/**
 * 本地曲库 → 首页卡片的纯函数投影。
 *
 * 逐条对齐 PC `library/core/home/localHomeModel.ts`：
 *  - 文件夹按父目录分组，最前面是虚拟「全部歌曲」卡（LOCAL_ALL_SONGS_ID）；
 *  - 专辑按 albumId（无 id 按专辑名）分组，描述取组内第一首的歌手；
 *  - 歌手按 artist 分组（「未知歌手」兜底）；
 *  - 组封面 = 组内「最近加入、带封面的那首」（getLocalCoverUrl：按 dateAdded 倒序找第一个有封面的）；
 *  - 组列表按名称排序（localeCompare → Collator）。
 *
 * 上下文无关、无 Android 依赖：可单测，任何 suite 复用。
 */

/** PC LOCAL_ALL_SONGS_ID：文件夹页签最前面那张虚拟「全部歌曲」卡。 */
const val LOCAL_ALL_SONGS_ID = "folder-__all-songs__"

/** 组封面：最近加入且带封面的那首歌的专辑（对齐 getLocalCoverUrl 的挑选规则）。 */
internal fun coverAlbumIdOf(songs: List<Track>): Long = songs
    .asSequence()
    .filter { it.albumId >= 0 }
    .maxByOrNull { it.dateAddedSeconds }
    ?.albumId
    ?: -1L

/** 名称排序：PC sortByName 用 localeCompare，安卓等价是系统 Collator。 */
private fun <T> sortedByName(items: Collection<T>, nameOf: (T) -> String): List<T> {
    val collator = Collator.getInstance(Locale.getDefault())
    return items.sortedWith(compareBy(collator) { nameOf(it) })
}

fun buildFolderCards(tracks: List<Track>): List<HomeCard> {
    if (tracks.isEmpty()) return emptyList()
    val byFolder = LinkedHashMap<String, MutableList<Track>>()
    tracks.forEach { track ->
        // PC：folderName 为空的歌不进文件夹组（但仍计入「全部歌曲」）。
        val path = track.folderPath
        if (path.isNotEmpty()) {
            byFolder.getOrPut(path) { mutableListOf() }.add(track)
        }
    }
    val folderCards = sortedByName(byFolder.entries, { it.key }).map { (path, songs) ->
        HomeCard(
            id = "folder-${path.hashCode()}",
            name = path,
            type = HomeCardType.FOLDER,
            trackIds = songs.map { it.id },
            trackCount = songs.size,
            description = path,
            coverAlbumId = coverAlbumIdOf(songs),
        )
    }
    // 虚拟「全部歌曲」卡置顶（对齐 localHomeModel 的 folderList.unshift）。
    return listOf(
        HomeCard(
            id = LOCAL_ALL_SONGS_ID,
            name = "全部歌曲",
            type = HomeCardType.ALL_SONGS,
            trackIds = tracks.map { it.id },
            trackCount = tracks.size,
            description = "全部歌曲",
            coverAlbumId = coverAlbumIdOf(tracks),
            isVirtual = true,
        ),
    ) + folderCards
}

fun buildAlbumCards(tracks: List<Track>): List<HomeCard> {
    if (tracks.isEmpty()) return emptyList()
    val byAlbum = LinkedHashMap<String, MutableList<Track>>()
    tracks.forEach { track ->
        val key = if (track.albumId >= 0) "id-${track.albumId}" else "name-${track.album}"
        byAlbum.getOrPut(key) { mutableListOf() }.add(track)
    }
    return sortedByName(byAlbum.values, { group ->
        group.firstOrNull()?.album.orEmpty().ifEmpty { "未知专辑" }
    }).map { songs ->
        val first = songs.first()
        HomeCard(
            id = "album-${if (first.albumId >= 0) first.albumId else first.album.hashCode()}",
            name = first.album.ifEmpty { "未知专辑" },
            type = HomeCardType.ALBUM,
            trackIds = songs.map { it.id },
            trackCount = songs.size,
            description = first.artist.ifEmpty { "未知歌手" },
            coverAlbumId = coverAlbumIdOf(songs),
        )
    }
}

fun buildArtistCards(tracks: List<Track>): List<HomeCard> {
    if (tracks.isEmpty()) return emptyList()
    val byArtist = LinkedHashMap<String, MutableList<Track>>()
    tracks.forEach { track ->
        byArtist.getOrPut(track.artist.ifEmpty { "未知歌手" }) { mutableListOf() }.add(track)
    }
    return sortedByName(byArtist.entries, { it.key }).map { (artist, songs) ->
        HomeCard(
            id = "artist-${artist.hashCode()}",
            name = artist,
            type = HomeCardType.ARTIST,
            trackIds = songs.map { it.id },
            trackCount = songs.size,
            coverAlbumId = coverAlbumIdOf(songs),
        )
    }
}

/**
 * Folia 组（聚合歌单，PC foliaHomeModel）：歌单卡。
 * 封面取歌单内第一首带封面的歌（安卓歌单无独立封面存储，见差异登记表 H1）。
 */
fun buildPlaylistCards(playlists: List<Playlist>, tracksById: Map<String, Track>): List<HomeCard> =
    playlists.map { playlist ->
        val songs = playlist.trackIds.mapNotNull(tracksById::get)
        HomeCard(
            id = "playlist-${playlist.id}",
            name = playlist.name,
            type = HomeCardType.PLAYLIST,
            trackIds = playlist.trackIds,
            trackCount = playlist.trackIds.size,
            coverAlbumId = songs.firstOrNull { it.albumId >= 0 }?.albumId ?: -1L,
        )
    }

/**
 * 线上歌单卡（对照 sonnet `homeCards.ts`）：登录了哪个平台，就把那家「我的歌单」挂到 Folia 这一组，
 * 排在本地歌单前面；卡上记着平台与歌单 id，点开再去平台读曲目。
 */
fun buildOnlinePlaylistCards(
    online: List<dev.folia.data.online.login.ProviderPlaylist>,
    album: Boolean = false,
): List<HomeCard> =
    online.map { playlist ->
        HomeCard(
            id = "online-${playlist.providerId}-${playlist.id}",
            name = playlist.name,
            type = if (album) HomeCardType.ALBUM else HomeCardType.PLAYLIST,
            trackIds = emptyList(),
            trackCount = playlist.trackCount,
            description = onlineProviderLabel(playlist.providerId),
            onlineProvider = playlist.providerId,
            onlinePlaylistId = playlist.id,
            coverUrl = playlist.coverUrl,
        )
    }

/** 平台在卡片第二行显示的名字（对照 sonnet `readOnlineProviderLabel`）。 */
fun onlineProviderLabel(providerId: String): String = when (providerId) {
    "kugou" -> "酷狗概念版"
    "netease" -> "网易云音乐"
    "qq" -> "QQ 音乐"
    "bodian" -> "波点音乐"
    "feiniu" -> "飞牛"
    "lxmusic", "lx" -> "洛雪音乐"
    else -> providerId
}

/** 首页内容投影入口：曲库 + 歌单 + 线上歌单 → 四组卡片。 */
fun buildHomeContent(
    tracks: List<Track>,
    playlists: List<Playlist>,
    online: List<dev.folia.data.online.login.ProviderPlaylist> = emptyList(),
): HomeContent {
    if (tracks.isEmpty() && playlists.isEmpty() && online.isEmpty()) return HomeContent.Empty
    val tracksById = tracks.associateBy { it.id }
    val onlinePlaylists = online.filter { it.kind != "album" }
    val onlineAlbums = online.filter { it.kind == "album" }
    return HomeContent.Ready(
        foliaCards = buildOnlinePlaylistCards(onlinePlaylists) + buildPlaylistCards(playlists, tracksById),
        folders = buildFolderCards(tracks),
        albums = buildOnlinePlaylistCards(onlineAlbums, album = true) + buildAlbumCards(tracks),
        artists = buildArtistCards(tracks),
    )
}
