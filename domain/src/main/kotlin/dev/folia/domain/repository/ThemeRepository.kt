package dev.folia.domain.repository

import dev.folia.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow

/**
 * 主题偏好的只读契约。UI 只认这个接口，不关心持久化实现。
 * 与 PresetRepository 同构：换存储实现只改 DI 组装点。
 */
interface ThemeRepository {
    val mode: Flow<ThemeMode>
    suspend fun setMode(mode: ThemeMode)
}
