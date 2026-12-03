package dev.folia.domain.repository

import dev.folia.domain.model.Playlist
import kotlinx.coroutines.flow.Flow

/** 本地歌单持久化契约（G7）。整库读写，数量小、改动低频，整写避免半状态。 */
interface PlaylistRepository {
    val playlists: Flow<List<Playlist>>

    suspend fun save(playlist: Playlist)

    suspend fun delete(id: String)
}
