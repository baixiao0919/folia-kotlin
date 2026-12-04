package dev.folia.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.folia.domain.model.ScratchpadText
import dev.folia.domain.repository.ScratchpadRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.scratchpadDataStore: DataStore<Preferences> by preferencesDataStore("scratchpad")

/**
 * 便签存储：DataStore preferences，一键一条（`note_<trackId>`）。
 *
 * 为什么不用 JSON 文件：便签是「高频小改、单条独立」，一条一键可以在保存一首时不重写其他首；
 * 也天然按曲目 id 定位，不需要索引。
 */
class DataStoreScratchpadRepository(private val context: Context) : ScratchpadRepository {

    private object Keys {
        const val PREFIX = "note_"
        fun of(trackId: String) = stringPreferencesKey(PREFIX + trackId)
    }

    override val notes: Flow<Map<String, String>> = context.scratchpadDataStore.data.map { prefs ->
        prefs.asMap().entries
            .filter { (key, _) -> key.name.startsWith(Keys.PREFIX) }
            .mapNotNull { (key, value) -> (value as? String)?.let { key.name.removePrefix(Keys.PREFIX) to it } }
            .filter { (_, text) -> text.isNotEmpty() }
            .toMap()
    }

    override fun note(trackId: String): Flow<String> = context.scratchpadDataStore.data.map { prefs ->
        prefs[Keys.of(trackId)] ?: ""
    }

    override suspend fun save(trackId: String, text: String) {
        val normalized = ScratchpadText.normalize(text)
        context.scratchpadDataStore.edit { prefs ->
            if (normalized.isEmpty()) {
                prefs.remove(Keys.of(trackId))
            } else {
                prefs[Keys.of(trackId)] = normalized
            }
        }
    }
}
