package dev.folia.player.ui

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.folia.domain.model.PlaybackSnapshot
import dev.folia.domain.model.PlaybackStatus
import dev.folia.domain.model.Playlist
import dev.folia.domain.model.RepeatMode
import dev.folia.domain.model.Track
import dev.folia.domain.repository.FavoritesRepository
import dev.folia.domain.repository.MusicLibrary
import dev.folia.domain.repository.PlaybackRestoreStore
import dev.folia.domain.repository.PlayerController
import dev.folia.domain.repository.PlaylistRepository
import dev.folia.domain.repository.QueueController
import dev.folia.domain.repository.RestoreState
import dev.folia.player.integration.CoverLoader
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 播放页 / 曲库的共享状态持有者：单向数据流，UI 只发意图、只读状态。
 * 这里只认 domain 契约（PlayerController/QueueController/MusicLibrary/…），
 * 不 import 引擎实现，也不持有任何 Android 视图类型。
 *
 * 新增能力（阶段二，接口缺口 G1–G10）：
 *  - 队列增删改（插队/移尾/删除/清空/重排/打乱）
 *  - 循环模式三态
 *  - 收藏 / 本地歌单
 *  - 播放位置与队列恢复（进程重启后回到上次位置）
 */
@OptIn(FlowPreview::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val player: PlayerController,
    private val queueController: QueueController,
    private val library: MusicLibrary,
    private val favorites: FavoritesRepository,
    private val playlistRepository: PlaylistRepository,
    private val restore: PlaybackRestoreStore,
    private val coverLoader: CoverLoader,
) : ViewModel() {

    val snapshot: StateFlow<PlaybackSnapshot> = player.snapshot

    /** 只读队列镜像（来自 QueueController）。 */
    val queue: StateFlow<List<Track>> = queueController.queue

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    /** 音量是"设备当前值"，不进配方：配方描述音色，不描述听音环境。 */
    private val _volume = MutableStateFlow(1.0f)
    val volume: StateFlow<Float> = _volume.asStateFlow()

    private var restoredOnce = false

    val favoriteIds: StateFlow<Set<String>> = favorites.favoriteIds.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet(),
    )

    val playlists: StateFlow<List<Playlist>> = playlistRepository.playlists.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList(),
    )

    init {
        // 进程重启后回到上次位置：监听状态与队列，节流落盘（G8）。
        viewModelScope.launch {
            combine(player.snapshot, queueController.queue) { s, q -> s to q }
                .debounce(RESTORE_PERSIST_DEBOUNCE_MS)
                .collect { (s, q) ->
                    when (s.status) {
                        PlaybackStatus.PLAYING, PlaybackStatus.PAUSED -> {
                            if (q.isEmpty()) restore.clear()
                            else restore.save(
                                RestoreState(
                                    trackIds = q.map { it.id },
                                    index = s.queueIndex.coerceIn(0, q.size - 1),
                                    positionMs = s.positionMs,
                                    repeatMode = s.repeatMode,
                                ),
                            )
                        }
                        else -> Unit
                    }
                }
        }
    }

    /** 读媒体库；成功后首次恢复上次播放位置。权限缺失时保持空列表，不崩溃。 */
    fun refreshLibrary() {
        if (_scanning.value) return
        viewModelScope.launch {
            _scanning.value = true
            _tracks.value = runCatching { library.loadTracks() }.getOrDefault(emptyList())
            _scanning.value = false
            if (!restoredOnce) {
                restoredOnce = true
                restoreIfNeeded()
            }
        }
    }

    fun playAt(index: Int) {
        val list = _tracks.value
        if (index !in list.indices) return
        player.setQueue(list, index)
    }

    /** 播放指定队列（歌单 / 搜索结果等），从 [startIndex] 起。 */
    fun playQueue(tracks: List<Track>, startIndex: Int = 0) {
        if (tracks.isEmpty() || startIndex !in tracks.indices) return
        player.setQueue(tracks, startIndex)
    }

    fun togglePlayback() = player.toggle()
    fun next() = player.next()
    fun previous() = player.previous()
    fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    fun setVolume(value: Float) {
        _volume.value = value.coerceIn(0f, 1f)
        player.setVolume(_volume.value)
    }

    // ---- 循环 / 队列（G1/G2/G3）----

    fun cycleRepeatMode() {
        val next = when (snapshot.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        player.setRepeatMode(next)
    }

    fun setRepeatMode(mode: RepeatMode) = player.setRepeatMode(mode)
    fun insertNext(track: Track) = queueController.insertNext(track)
    fun moveToEnd(index: Int) = queueController.moveToEnd(index)
    fun moveToNext(index: Int) = queueController.moveToNext(index)
    fun removeAt(index: Int) = queueController.removeAt(index)
    fun clearQueue() = queueController.clear()
    fun reorder(from: Int, to: Int) = queueController.reorder(from, to)
    fun shuffle() = queueController.shuffle()

    // ---- 收藏 / 歌单（G6/G7）----

    fun toggleFavorite(trackId: String) = viewModelScope.launch { favorites.toggleFavorite(trackId) }

    fun savePlaylist(playlist: Playlist) = viewModelScope.launch { playlistRepository.save(playlist) }

    fun deletePlaylist(id: String) = viewModelScope.launch { playlistRepository.delete(id) }

    /** 封面加载（G4）：由 UI 通过 remember + produceState 调用。 */
    suspend fun loadCover(albumId: Long, sizePx: Int): Bitmap? = coverLoader.load(albumId, sizePx)

    /**
     * 诊断：先给一行"当前状态"，再附上引擎最近日志，用户可直接复制，不必连 adb。
     */
    fun diagnostics(): String {
        val state = snapshot.value
        return buildString {
            appendLine("status=${state.status} pos=${state.positionMs}/${state.durationMs}ms")
            appendLine("xruns=${state.xruns} latency=${state.latencyMs}ms msg=${state.message}")
            appendLine("track=${state.currentTrack?.title ?: "-"} queue=${state.queueIndex + 1}/${state.queueSize} repeat=${state.repeatMode}")
            appendLine("---- engine log ----")
            append(player.dumpDiagnostics())
        }
    }

    private suspend fun restoreIfNeeded() {
        val tracks = _tracks.value
        if (tracks.isEmpty()) return
        val state = restore.restore.first() ?: return
        val byId = tracks.associateBy { it.id }
        val restored = state.trackIds.mapNotNull { byId[it] }
        if (restored.isEmpty()) {
            restore.clear()
            return
        }
        // 恢复不自动出声（G8 重载 autoPlay=false），除非后续补「启动自动播放」设置项。
        player.setQueue(restored, state.index.coerceIn(0, restored.size - 1), autoPlay = false)
        player.setRepeatMode(state.repeatMode)
        if (state.positionMs > 0) player.seekTo(state.positionMs)
        // 不在这里 clear：恢复后的位置由 init 的节流收集持续落盘，作为下次启动的起点。
    }

    override fun onCleared() {
        super.onCleared()
        // 不释放 player：它是 Application 级单例，界面销毁不代表播放结束。
    }

    private companion object {
        const val RESTORE_PERSIST_DEBOUNCE_MS = 2000L
    }
}
