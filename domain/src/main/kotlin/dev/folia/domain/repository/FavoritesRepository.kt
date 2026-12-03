package dev.folia.domain.repository

import dev.folia.domain.model.Track
import kotlinx.coroutines.flow.Flow

/**
 * 收藏契约（G6）。本地库只需要一份「收藏曲目 ID 集合」，在线收藏随 D1 后置。
 */
interface FavoritesRepository {
    val favoriteIds: Flow<Set<String>>

    suspend fun toggleFavorite(trackId: String)
}
