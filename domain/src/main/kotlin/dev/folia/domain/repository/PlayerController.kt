package dev.folia.domain.repository

import dev.folia.domain.model.PlaybackSnapshot
import dev.folia.domain.model.Prescription
import dev.folia.domain.model.RepeatMode
import dev.folia.domain.model.Track
import kotlinx.coroutines.flow.StateFlow

/**
 * 播放控制契约。UI 与引擎之间只存在这一个接口：
 * 实现可以是 JNI 引擎、将来的 USB 插件，甚至测试假件。
 *
 * 队列属于播放语义，不属于界面：所以"下一首"在契约里，
 * "列表怎么滚"在 UI 里。这样换 UI 不会影响播放行为。
 */
interface PlayerController {
    val snapshot: StateFlow<PlaybackSnapshot>

    /** 换队列并从 [startIndex] 开始播；[startIndex] 越界则只更新队列。 */
    fun setQueue(tracks: List<Track>, startIndex: Int = 0, autoPlay: Boolean = true)

    fun play()
    fun pause()
    fun toggle()

    fun next()
    fun previous()

    fun seekTo(positionMs: Long)

    /** 循环模式（G2）。引擎在曲末/越界处据此决定去向。 */
    fun setRepeatMode(mode: RepeatMode)

    /** 0..1；1 为逐位直通（引擎不做乘法）。 */
    fun setVolume(volume: Float)

    /** 整份配方原子生效，不重启引擎、不打断回调。 */
    fun apply(prescription: Prescription)

    /**
     * 诊断：导出引擎最近一段运行日志。
     * 默认空串——假件/插件不必实现；真引擎用它回答"到底卡在哪一环"。
     */
    fun dumpDiagnostics(): String = ""

    fun release()
}
