package dev.folia.domain.tone

import dev.folia.domain.model.Prescription
import dev.folia.domain.model.ToneEdit
import kotlinx.coroutines.flow.StateFlow

/**
 * 调音唯一入口。UI 只依赖这个契约，不依赖 [ToneSession] 具体实现；
 * 将来换存储（DataStore → proto 文件）或换引擎插件，界面一行不改。
 */
interface ToneController {
    val state: StateFlow<Prescription>
    fun dispatch(edit: ToneEdit)
    fun reset()

    /**
     * 进程启动时调用：实现应在此把已保存的配方下发给引擎。
     * 默认空实现——测试假件/未来插件可以不关心初始化时机。
     */
    fun warmUp() {}
}
