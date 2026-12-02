package dev.folia.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.folia.domain.model.ThemeMode
import dev.folia.domain.repository.ThemeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.themeDataStore: DataStore<Preferences> by preferencesDataStore("theme")

/**
 * 主题偏好存储：独立 DataStore，不与调音方案库混在一起。
 * 缺省 SYSTEM——首次安装跟随系统，不擅自决定深/浅。
 */
class DataStoreThemeRepository(private val context: Context) : ThemeRepository {
    private object Keys {
        val MODE = stringPreferencesKey("theme_mode")
    }

    override val mode: Flow<ThemeMode> = context.themeDataStore.data.map { prefs ->
        ThemeMode.fromId(prefs[Keys.MODE] ?: ThemeMode.SYSTEM.name)
    }

    override suspend fun setMode(mode: ThemeMode) {
        context.themeDataStore.edit { it[Keys.MODE] = mode.name }
    }
}
