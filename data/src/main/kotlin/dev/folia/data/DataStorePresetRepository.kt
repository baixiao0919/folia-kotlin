package dev.folia.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.folia.domain.model.FilterType
import dev.folia.domain.model.PeqBand
import dev.folia.domain.model.Prescription
import dev.folia.domain.repository.PresetRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.presetDataStore: DataStore<Preferences> by preferencesDataStore("prescription")

/**
 * 阶段 0 的配方存储。
 *
 * 刻意不用注解注入：data 模块不知道 Hilt 存在，装配权留给 app。
 * 存储格式（紧凑字符串）与过桥的 protobuf 线格式解耦：前者只管本机重启恢复，
 * 后者是 C++ 的唯一契约；将来要做跨设备配方导入再换成 proto 字节即可，上层不改。
 */
class DataStorePresetRepository(private val context: Context) : PresetRepository {

    override val prescription: Flow<Prescription> =
        context.presetDataStore.data.map { preferences -> preferences.toPrescription() }

    override suspend fun save(prescription: Prescription) {
        context.presetDataStore.edit { preferences ->
            preferences[Keys.passthrough] = prescription.passthrough
            preferences[Keys.replayGainDb] = prescription.replayGainDb
            preferences[Keys.preampDb] = prescription.preampDb
            preferences[Keys.width] = prescription.width
            preferences[Keys.bassDb] = prescription.bassDb
            preferences[Keys.trebleDb] = prescription.trebleDb
            preferences[Keys.crossfeed] = prescription.crossfeed
            preferences[Keys.peq] = encodeBands(prescription.peq)
        }
    }

    private fun Preferences.toPrescription(): Prescription = Prescription(
        passthrough = this[Keys.passthrough] ?: true,
        replayGainDb = this[Keys.replayGainDb] ?: 0f,
        preampDb = this[Keys.preampDb] ?: 0f,
        width = this[Keys.width] ?: 1f,
        bassDb = this[Keys.bassDb] ?: 0f,
        trebleDb = this[Keys.trebleDb] ?: 0f,
        crossfeed = this[Keys.crossfeed] ?: 0f,
        peq = decodeBands(this[Keys.peq].orEmpty()),
    )

    private object Keys {
        val passthrough = booleanPreferencesKey("passthrough")
        val replayGainDb = floatPreferencesKey("replay_gain_db")
        val preampDb = floatPreferencesKey("preamp_db")
        val width = floatPreferencesKey("width")
        val bassDb = floatPreferencesKey("bass_db")
        val trebleDb = floatPreferencesKey("treble_db")
        val crossfeed = floatPreferencesKey("crossfeed")
        val peq = stringPreferencesKey("peq")
    }

    private companion object {
        // type;enabled;freq;gain;q|type;enabled;freq;gain;q
        fun encodeBands(bands: List<PeqBand>): String = bands.joinToString("|") { band ->
            listOf(band.type.ordinal, if (band.enabled) 1 else 0, band.freqHz, band.gainDb, band.q)
                .joinToString(";")
        }

        fun decodeBands(encoded: String): List<PeqBand> {
            if (encoded.isBlank()) return emptyList()
            return encoded.split('|').mapNotNull { entry ->
                val parts = entry.split(';')
                if (parts.size != 5) return@mapNotNull null
                val type = FilterType.entries.getOrNull(parts[0].toIntOrNull() ?: -1)
                    ?: return@mapNotNull null
                PeqBand(
                    type = type,
                    enabled = parts[1] == "1",
                    freqHz = parts[2].toFloatOrNull() ?: return@mapNotNull null,
                    gainDb = parts[3].toFloatOrNull() ?: return@mapNotNull null,
                    q = parts[4].toFloatOrNull() ?: return@mapNotNull null,
                )
            }
        }
    }
}
