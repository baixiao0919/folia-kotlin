package dev.folia.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.folia.domain.model.FilterType
import dev.folia.domain.model.MonoMode
import dev.folia.domain.model.PeqBand
import dev.folia.domain.model.Prescription
import dev.folia.domain.model.SchemeLibrary
import dev.folia.domain.model.ToneScheme
import dev.folia.domain.repository.PresetRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.net.URLDecoder
import java.net.URLEncoder

private val Context.presetDataStore: DataStore<Preferences> by preferencesDataStore("prescription")

/**
 * 调音方案库的本机存储。
 *
 * 设计要点：
 *  - **整库写入**：方案数量少、改动低频，一次写完整库比逐条增删更不容易留下半状态；
 *  - **紧凑编码**：每套方案一行（`id\ttab 转义后的名字\t配方`），行间换行；
 *    配方本身用 `~` 分段、`|`/`;` 描述 PEQ，不会与行/列分隔符冲突；
 *  - **旧数据迁移**：早期版本只有一组同名 key（passthrough/peq/...），
 *    读不到方案库时把它们收成一套"默认方案"，升级不丢配置；
 *  - **旧 key 继续写**：保留一份激活方案的镜像，方便降级或外部工具读取。
 *
 * 刻意不用注解注入：data 模块不知道 Hilt 存在，装配权留给 app。
 */
class DataStorePresetRepository(private val context: Context) : PresetRepository {

    override val schemes: Flow<SchemeLibrary> = context.presetDataStore.data.map { preferences ->
        preferences.toLibrary().normalized()
    }

    override suspend fun saveSchemes(library: SchemeLibrary) {
        val normalized = library.normalized()
        context.presetDataStore.edit { preferences ->
            preferences[Keys.schemes] = encodeLibrary(normalized)
            preferences[Keys.activeSchemeId] = normalized.activeId
            // 兼容旧读取路径：把激活方案镜像到单配方 key。
            writeLegacyKeys(preferences, normalized.active.prescription)
        }
    }

    private fun Preferences.toLibrary(): SchemeLibrary {
        val encoded = this[Keys.schemes]
        if (!encoded.isNullOrBlank()) {
            val activeId = this[Keys.activeSchemeId]
            decodeLibrary(encoded, activeId)?.let { return it }
        }
        // 没有方案库（首次安装的默认值，或旧版本数据）→ 用单配方收成一套默认方案。
        return SchemeLibrary.fallback(toLegacyPrescription())
    }

    private fun writeLegacyKeys(preferences: MutablePreferences, p: Prescription) {
        preferences[Keys.passthrough] = p.passthrough
        preferences[Keys.replayGainDb] = p.replayGainDb
        preferences[Keys.preampDb] = p.preampDb
        preferences[Keys.width] = p.width
        preferences[Keys.bassDb] = p.bassDb
        preferences[Keys.trebleDb] = p.trebleDb
        preferences[Keys.crossfeed] = p.crossfeed
        preferences[Keys.limiterEnabled] = p.limiterEnabled
        preferences[Keys.limiterThresholdDb] = p.limiterThresholdDb
        preferences[Keys.loudnessAmount] = p.loudnessAmount
        preferences[Keys.monoMode] = p.monoMode.ordinal
        preferences[Keys.balance] = p.balance
        preferences[Keys.ditherEnabled] = p.ditherEnabled
        preferences[Keys.peq] = encodeBands(p.peq)
    }

    private fun Preferences.toLegacyPrescription(): Prescription = Prescription(
        passthrough = this[Keys.passthrough] ?: true,
        replayGainDb = this[Keys.replayGainDb] ?: 0f,
        preampDb = this[Keys.preampDb] ?: 0f,
        width = this[Keys.width] ?: 1f,
        bassDb = this[Keys.bassDb] ?: 0f,
        trebleDb = this[Keys.trebleDb] ?: 0f,
        crossfeed = this[Keys.crossfeed] ?: 0f,
        limiterEnabled = this[Keys.limiterEnabled] ?: false,
        limiterThresholdDb = this[Keys.limiterThresholdDb] ?: -1f,
        loudnessAmount = this[Keys.loudnessAmount] ?: 0f,
        monoMode = this[Keys.monoMode]?.let { MonoMode.entries.getOrNull(it) } ?: MonoMode.STEREO,
        balance = this[Keys.balance] ?: 0f,
        ditherEnabled = this[Keys.ditherEnabled] ?: false,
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
        val limiterEnabled = booleanPreferencesKey("limiter_enabled")
        val limiterThresholdDb = floatPreferencesKey("limiter_threshold_db")
        val loudnessAmount = floatPreferencesKey("loudness_amount")
        val monoMode = intPreferencesKey("mono_mode")
        val balance = floatPreferencesKey("balance")
        val ditherEnabled = booleanPreferencesKey("dither_enabled")
        val peq = stringPreferencesKey("peq")

        val schemes = stringPreferencesKey("scheme_library")
        val activeSchemeId = stringPreferencesKey("active_scheme_id")
    }

    private companion object {
        // ---- 方案库编码：每行一套，列间 \t，行间 \n ----

        fun encodeLibrary(library: SchemeLibrary): String = library.schemes.joinToString("\n") { scheme ->
            listOf(
                scheme.id,
                URLEncoder.encode(scheme.name, "UTF-8"),
                encodePrescription(scheme.prescription),
            ).joinToString("\t")
        }

        fun decodeLibrary(encoded: String, activeId: String?): SchemeLibrary? {
            val schemes = encoded.split('\n').mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size != 3 || parts[0].isBlank()) return@mapNotNull null
                val body = decodePrescription(parts[2]) ?: return@mapNotNull null
                val name = runCatching { URLDecoder.decode(parts[1], "UTF-8") }.getOrDefault(parts[1])
                ToneScheme(id = parts[0], name = name, prescription = body)
            }
            if (schemes.isEmpty()) return null
            val active = activeId?.takeIf { id -> schemes.any { it.id == id } } ?: schemes.first().id
            return SchemeLibrary(schemes = schemes, activeId = active)
        }

        // ---- 单配方编码：~ 作顶层分隔（与 peq 内部的 | / ; 不冲突） ----
        // 第 1..8 段是原始格式；第 9..14 段是限幅/响度/矩阵/抖动（续写）。
        // 旧数据只有 8 段：新段缺失时取默认值，升级不丢配置。
        // passthrough~replayGain~preamp~width~bass~treble~crossfeed~peqBands
        //   ~limiterEnabled~limiterThreshold~loudness~monoMode~balance~ditherEnabled

        fun encodePrescription(p: Prescription): String = listOf(
            if (p.passthrough) 1 else 0,
            p.replayGainDb, p.preampDb, p.width, p.bassDb, p.trebleDb, p.crossfeed,
            encodeBands(p.peq),
            if (p.limiterEnabled) 1 else 0,
            p.limiterThresholdDb, p.loudnessAmount, p.monoMode.ordinal, p.balance,
            if (p.ditherEnabled) 1 else 0,
        ).joinToString("~")

        fun decodePrescription(encoded: String): Prescription? {
            val parts = encoded.split('~')
            if (parts.size < 8) return null  // 至少要有原始 8 段
            val f = parts.slice(1..6).map { it.toFloatOrNull() ?: return null }
            // 新段（9..14）缺省时回落到 Prescription 的中性默认值。
            val limiterEnabled = parts.getOrNull(8)?.let { it == "1" } ?: false
            val limiterThreshold = parts.getOrNull(9)?.toFloatOrNull()
                ?: Prescription().limiterThresholdDb
            val loudness = parts.getOrNull(10)?.toFloatOrNull() ?: 0f
            val monoMode = parts.getOrNull(11)?.toIntOrNull()
                ?.let { MonoMode.entries.getOrNull(it) } ?: MonoMode.STEREO
            val balance = parts.getOrNull(12)?.toFloatOrNull() ?: 0f
            val ditherEnabled = parts.getOrNull(13)?.let { it == "1" } ?: false
            return Prescription(
                passthrough = parts[0] == "1",
                replayGainDb = f[0], preampDb = f[1], width = f[2],
                bassDb = f[3], trebleDb = f[4], crossfeed = f[5],
                limiterEnabled = limiterEnabled,
                limiterThresholdDb = limiterThreshold,
                loudnessAmount = loudness,
                monoMode = monoMode,
                balance = balance,
                ditherEnabled = ditherEnabled,
                peq = decodeBands(parts[7]),
            )
        }

        // 保持与旧版本完全相同的 peq 格式：段间 |，字段间 ;，兼容老数据。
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
