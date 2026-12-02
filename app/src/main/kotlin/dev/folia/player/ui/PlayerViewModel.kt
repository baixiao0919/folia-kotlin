package dev.folia.player.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.folia.domain.model.PlaybackSnapshot
import dev.folia.domain.model.Track
import dev.folia.domain.repository.MusicLibrary
import dev.folia.domain.repository.PlayerController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 单向数据流：UI 发意图 → ViewModel 改存储/引擎 → 新状态回流。
 * 这里没有任何 Android 视图类型，也没有任何引擎类型——两端都只认 domain 契约。
 *
 * 调音不在这里：它由独立的 ToneSession/ToneViewModel 拥有。
 * 一个 ViewModel 只管一件事，界面才不会长成"什么都往这里塞"的泥球。
 */
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val player: PlayerController,
    private val library: MusicLibrary,
) : ViewModel() {

    val snapshot: StateFlow<PlaybackSnapshot> = player.snapshot

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    /** 音量是"设备当前值"，不进配方：配方描述音色，不描述听音环境。 */
    private val _volume = MutableStateFlow(1.0f)
    val volume: StateFlow<Float> = _volume.asStateFlow()

    /** 读媒体库。没有权限时 query 会抛 SecurityException，这里吞掉并保持空列表。 */
    fun refreshLibrary() {
        if (_scanning.value) return
        viewModelScope.launch {
            _scanning.value = true
            _tracks.value = runCatching { library.loadTracks() }.getOrDefault(emptyList())
            _scanning.value = false
        }
    }

    fun playAt(index: Int) {
        val list = _tracks.value
        if (index !in list.indices) return
        player.setQueue(list, index)
    }

    fun togglePlayback() = player.toggle()

    fun next() = player.next()

    fun previous() = player.previous()

    fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    fun setVolume(value: Float) {
        _volume.value = value.coerceIn(0f, 1f)
        player.setVolume(_volume.value)
    }

    /**
     * 诊断：先给一行"当前状态"（比日志更直观），再附上引擎最近日志。
     * 用户可以直接复制粘贴，不必连 adb。
     */
    fun diagnostics(): String {
        val state = snapshot.value
        return buildString {
            appendLine("status=${state.status} pos=${state.positionMs}/${state.durationMs}ms")
            appendLine("xruns=${state.xruns} latency=${state.latencyMs}ms msg=${state.message}")
            appendLine("track=${state.currentTrack?.title ?: "-"}")
            appendLine("---- engine log ----")
            append(player.dumpDiagnostics())
        }
    }

    /**
     * 不在这里释放 [player]：它是 Application 级单例，播放服务也持有同一实例。
     * ViewModel 只是"某个界面的观察者"，界面销毁不代表播放结束——退到后台、
     * 旋转屏幕、从最近任务返回都必须继续能响。引擎生命周期跟进程走。
     */
    override fun onCleared() {
        super.onCleared()
    }
}
