package dev.folia.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.folia.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore("settings")

/**
 * 通用设置存储（契约 19/23 号）。独立 DataStore 文件 `settings`，
 * 每个设置项一个字符串键，键名直接沿用 sonnet 的存储键。
 *
 * 不用集中式 schema：新增选项只在上层声明 id 与默认值，存储层无需改动。
 */
class DataStoreSettingsRepository(private val context: Context) : SettingsRepository {

    override val values: Flow<Map<String, String>> = context.settingsDataStore.data.map { prefs ->
        prefs.asMap().entries
            .mapNotNull { (key, value) -> (value as? String)?.let { key.name to it } }
            .toMap()
    }

    override suspend fun set(key: String, value: String?) {
        context.settingsDataStore.edit { prefs ->
            val prefKey = stringPreferencesKey(key)
            if (value == null) prefs.remove(prefKey) else prefs[prefKey] = value
        }
    }

    override suspend fun setAll(entries: Map<String, String>) {
        context.settingsDataStore.edit { prefs ->
            entries.forEach { (k, v) -> prefs[stringPreferencesKey(k)] = v }
        }
    }
}
