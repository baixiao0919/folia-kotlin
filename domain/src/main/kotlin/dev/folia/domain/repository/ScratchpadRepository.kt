package dev.folia.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * 便签存储契约（契约 01 号 scratchpad）：按曲目 id 存一段文本。
 *
 * 读是 Flow：便签可能被别的入口改（未来的桌面同步 / 导入），UI 不应只信任自己写入的那一份。
 */
interface ScratchpadRepository {
    /** 全部便签（trackId → 文本），用于列表打「有便签」标记。 */
    val notes: Flow<Map<String, String>>

    /** 某一首的便签；没有时发空串。 */
    fun note(trackId: String): Flow<String>

    /** 保存；文本规范化后为空 = 删除。 */
    suspend fun save(trackId: String, text: String)
}
