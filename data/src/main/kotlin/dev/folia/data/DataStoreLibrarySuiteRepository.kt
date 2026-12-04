package dev.folia.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.folia.domain.model.LIBRARY_SUITE_INITIAL_CHOICE
import dev.folia.domain.model.LibrarySuiteId
import dev.folia.domain.repository.LibrarySuiteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.librarySuiteDataStore: DataStore<Preferences> by preferencesDataStore("library_suite")

/**
 * 资料库界面选择存储（键 `library_suite`，与 sonnet 同名）。
 *
 * 缺省写「初始选择」而不是「默认 suite」：初始选择决定首次观感（bravais），
 * 默认 suite 只在解析时兜底（见 [dev.folia.domain.model.LibrarySuiteIndex]）。
 * 读到本构建不认识的值同样回初始选择，再由 `resolveId` 兜到 grid。
 */
class DataStoreLibrarySuiteRepository(private val context: Context) : LibrarySuiteRepository {

    private object Keys {
        val SUITE = stringPreferencesKey("library_suite")
    }

    override val selection: Flow<LibrarySuiteId> = context.librarySuiteDataStore.data.map { prefs ->
        parseSuite(prefs[Keys.SUITE])
    }

    override suspend fun select(id: LibrarySuiteId) {
        context.librarySuiteDataStore.edit { prefs -> prefs[Keys.SUITE] = id.name }
    }

    private fun parseSuite(raw: String?): LibrarySuiteId {
        if (raw == null) return LIBRARY_SUITE_INITIAL_CHOICE
        return LibrarySuiteId.entries.firstOrNull { it.name == raw } ?: LIBRARY_SUITE_INITIAL_CHOICE
    }
}
