package dev.folia.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.folia.domain.model.Playlist
import dev.folia.domain.repository.PlaylistRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.net.URLDecoder
import java.net.URLEncoder

private val Context.playlistDataStore: DataStore<Preferences> by preferencesDataStore("playlists")

/**
 * 本地歌单存储（G7）：DataStore + 紧凑文本编码，零新依赖。
 * 每行一个歌单：`id \t URLEncode(name) \t trackId1,trackId2,...`；行间换行。
 * 数量小、改动低频，整库写入避免半状态。
 */
class DataStorePlaylistRepository(private val context: Context) : PlaylistRepository {
    private object Keys {
        val LIBRARY = stringPreferencesKey("playlist_library")
    }

    override val playlists: Flow<List<Playlist>> = context.playlistDataStore.data.map { prefs ->
        decodeLibrary(prefs[Keys.LIBRARY].orEmpty())
    }

    override suspend fun save(playlist: Playlist) {
        context.playlistDataStore.edit { prefs ->
            val current = decodeLibrary(prefs[Keys.LIBRARY].orEmpty()).toMutableList()
            val idx = current.indexOfFirst { it.id == playlist.id }
            if (idx >= 0) current[idx] = playlist else current.add(playlist)
            prefs[Keys.LIBRARY] = encodeLibrary(current)
        }
    }

    override suspend fun delete(id: String) {
        context.playlistDataStore.edit { prefs ->
            val current = decodeLibrary(prefs[Keys.LIBRARY].orEmpty()).filterNot { it.id == id }
            prefs[Keys.LIBRARY] = encodeLibrary(current)
        }
    }

    private fun encodeLibrary(playlists: List<Playlist>): String =
        playlists.joinToString("\n") { p ->
            listOf(p.id, URLEncoder.encode(p.name, "UTF-8"), p.trackIds.joinToString(","))
                .joinToString("\t")
        }

    private fun decodeLibrary(encoded: String): List<Playlist> =
        encoded.lineSequence().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size != 3 || parts[0].isBlank()) return@mapNotNull null
            val name = runCatching { URLDecoder.decode(parts[1], "UTF-8") }.getOrDefault(parts[1])
            Playlist(
                id = parts[0],
                name = name,
                trackIds = parts[2].split(',').filter { it.isNotBlank() },
            )
        }.toList()
}
