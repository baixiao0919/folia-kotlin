package dev.folia.domain.repository

import dev.folia.domain.model.RepeatMode
import kotlinx.coroutines.flow.Flow

/**
 * 播放位置 / 队列恢复契约（G8）。进程被杀后靠它回到上次的位置。
 * 只存「曲目 ID 列表 + 位置 + 模式」，曲目本体在启动时重新从曲库解析。
 */
data class RestoreState(
    val trackIds: List<String>,
    val index: Int,
    val positionMs: Long,
    val repeatMode: RepeatMode,
)

interface PlaybackRestoreStore {
    val restore: Flow<RestoreState?>

    suspend fun save(state: RestoreState?)

    suspend fun clear() = save(null)
}
