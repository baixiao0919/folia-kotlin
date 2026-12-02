package dev.folia.domain.tone

import dev.folia.domain.model.Prescription
import dev.folia.domain.model.ToneEdit
import dev.folia.domain.repository.PlayerController
import dev.folia.domain.repository.PresetRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 调音会话：整个 App 只有这一份"当前配方"状态，简单层与高级层都观察它。
 *
 * 职责边界：
 *  - 状态：内存里的 [StateFlow] 是编辑期的唯一真源，UI 立即看到反馈；
 *  - 引擎：每次有效编辑立刻 `player.apply`，不重启引擎、不打断音频；
 *  - 持久化：合并高频拖动，静默 [persistDelayMs] 后只落盘最后一次（避免滑杆每帧写 DataStore）。
 *
 * 刻意放在 domain：只依赖 domain 的两个契约接口与协程，可用纯 JVM 单测覆盖。
 */
class ToneSession(
    private val player: PlayerController,
    private val presets: PresetRepository,
    private val scope: CoroutineScope,
    private val persistDelayMs: Long = 400,
) : ToneController {
    private val _state = MutableStateFlow(Prescription())
    override val state: StateFlow<Prescription> = _state.asStateFlow()

    /** 用户是否已经动过参数；用于避免"启动加载"覆盖用户刚做的编辑。 */
    @Volatile
    private var touched = false

    private var persistJob: Job? = null

    /**
     * 由 Application 在进程启动时调用，确保已保存的配方在开播前就下发给引擎，
     * 而不是等用户第一次打开调音页。
     */
    override fun warmUp() {
        // 构造时已启动加载；这里只作为显式入口，避免调用方依赖"注入即初始化"的隐式约定。
    }

    init {
        scope.launch {
            // 存储损坏不应阻断播放：读失败就保持默认配方（直通），不把异常抛到主线程。
            val stored = runCatching { presets.prescription.first() }.getOrNull() ?: return@launch
            if (!touched) {
                _state.value = stored
                player.apply(stored)
            }
        }
    }

    /** UI 唯一入口：表达意图，其余交给 reducer。 */
    override fun dispatch(edit: ToneEdit) {
        val current = _state.value
        val next = ToneReducer.reduce(current, edit)
        if (next == current) return

        touched = true
        _state.value = next
        player.apply(next)
        schedulePersist(next)
    }

    override fun reset() = dispatch(ToneEdit.Reset)

    private fun schedulePersist(value: Prescription) {
        persistJob?.cancel()
        persistJob = scope.launch {
            delay(persistDelayMs)
            presets.save(value)
        }
    }
}
