package dev.folia.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.folia.domain.model.RepeatMode
import dev.folia.domain.repository.PlaybackRestoreStore
import dev.folia.domain.repository.RestoreState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.restoreDataStore: DataStore<Preferences> by preferencesDataStore("restore")

/**
 * 播放位置/队列恢复（G8）：一行编码 `index \t positionMs \t repeatMode \t id1,id2,...`。
 * 曲目本体不落盘，启动时用 ID 从曲库重建。
 */
class DataStorePlaybackRestoreStore(private val context: Context) : PlaybackRestoreStore {
    private object Keys {
        val STATE = stringPreferencesKey("restore_state")
    }

    override val restore: Flow<RestoreState?> = context.restoreDataStore.data.map { prefs ->
        decode(prefs[Keys.STATE].orEmpty())
    }

    override suspend fun save(state: RestoreState?) {
        context.restoreDataStore.edit { prefs ->
            if (state == null) {
                prefs.remove(Keys.STATE)
            } else {
                prefs[Keys.STATE] = encode(state)
            }
        }
    }

    private fun encode(state: RestoreState): String =
        listOf(
            state.index.toString(),
            state.positionMs.toString(),
            state.repeatMode.name,
            state.trackIds.joinToString(","),
        ).joinToString("\t")

    private fun decode(encoded: String): RestoreState? {
        if (encoded.isBlank()) return null
        val parts = encoded.split('\t')
        if (parts.size != 4) return null
        val index = parts[0].toIntOrNull() ?: return null
        val position = parts[1].toLongOrNull() ?: return null
        val repeat = RepeatMode.entries.firstOrNull { it.name == parts[2] } ?: RepeatMode.OFF
        val ids = parts[3].split(',').filter { it.isNotBlank() }
        if (ids.isEmpty()) return null
        return RestoreState(trackIds = ids, index = index, positionMs = position, repeatMode = repeat)
    }
}
