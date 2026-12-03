package dev.folia.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.folia.domain.repository.FavoritesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.favoritesDataStore: DataStore<Preferences> by preferencesDataStore("favorites")

/**
 * 收藏存储（G6）：DataStore 字符串集合，进程重启后仍在。
 * 存的是 trackId，不存曲目对象——曲目本体随时从曲库解析。
 */
class DataStoreFavoritesRepository(private val context: Context) : FavoritesRepository {
    private object Keys {
        val IDS = stringSetPreferencesKey("favorite_ids")
    }

    override val favoriteIds: Flow<Set<String>> = context.favoritesDataStore.data.map { prefs ->
        prefs[Keys.IDS] ?: emptySet()
    }

    override suspend fun toggleFavorite(trackId: String) {
        context.favoritesDataStore.edit { prefs ->
            val current = prefs[Keys.IDS] ?: emptySet()
            prefs[Keys.IDS] = if (trackId in current) current - trackId else current + trackId
        }
    }
}
