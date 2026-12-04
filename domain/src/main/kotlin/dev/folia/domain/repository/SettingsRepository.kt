package dev.folia.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * 通用设置存储契约（契约 19/23 号）：**一项设置 = 一个稳定字符串键**。
 *
 * 键名原样沿用 sonnet 的 `localStorage` 键（契约 23 号 §一），值统一按字符串存：
 * 布尔 "true"/"false"、枚举 name、滑条数值字符串。读取方按各自类型解析。
 *
 * 这样新增设置项不需要改接口，也不需要为每一项加一个 DataStore 键类型。
 */
interface SettingsRepository {
    /** 当前全部设置（key → value）。 */
    val values: Flow<Map<String, String>>

    /** 写一项；值为 null 时删除该键（回到默认）。 */
    suspend fun set(key: String, value: String?)

    /** 批量写。 */
    suspend fun setAll(entries: Map<String, String>)
}
