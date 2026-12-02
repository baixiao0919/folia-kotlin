package dev.folia.domain.repository

import dev.folia.domain.model.Prescription
import kotlinx.coroutines.flow.Flow

/** 配方持久化契约。阶段 0 用 DataStore，之后换 proto 文件不影响调用方。 */
interface PresetRepository {
    val prescription: Flow<Prescription>
    suspend fun save(prescription: Prescription)
}
