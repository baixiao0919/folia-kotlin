package dev.folia.player.integration

import dev.folia.domain.model.Track
import dev.folia.domain.repository.MusicLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 曲库快照的单一持有者（Application 级）。
 *
 * 首页、搜索、播放恢复读同一份投影，避免多个 ViewModel 各自扫描一遍 MediaStore；
 * 刷新入口只有 [refresh]，重复调用会被进行中的扫描吞掉。
 */
@Singleton
class LibraryCatalog @Inject constructor(private val library: MusicLibrary) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    /** 读媒体库。权限缺失时由 MediaStore 返回空列表，不崩溃。 */
    fun refresh() {
        if (_scanning.value) return
        scope.launch {
            _scanning.value = true
            _tracks.value = runCatching { library.loadTracks() }.getOrDefault(emptyList())
            _scanning.value = false
        }
    }
}
