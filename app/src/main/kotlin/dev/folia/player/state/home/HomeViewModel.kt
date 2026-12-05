package dev.folia.player.state.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.folia.domain.model.Playlist
import dev.folia.domain.model.Track
import dev.folia.player.integration.CoverLoader
import dev.folia.player.integration.LibraryCatalog
import dev.folia.domain.repository.PlaylistRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 首页状态持有者：曲库快照 + 歌单 → 卡片分组。
 * 只发派生状态；播放动作仍走 [dev.folia.player.ui.PlayerViewModel]（共享一个 PlayerController）。
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val catalog: LibraryCatalog,
    playlistRepository: PlaylistRepository,
    private val coverLoader: CoverLoader,
    private val onlineClients: dev.folia.data.online.login.OnlinePlaylistClients,
) : ViewModel() {

    val tracks: StateFlow<List<Track>> = catalog.tracks
    val scanning: StateFlow<Boolean> = catalog.scanning

    private val playlists: StateFlow<List<Playlist>> = playlistRepository.playlists.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList(),
    )

    /** 线上歌单：登录了哪个平台就取哪家（没登录的客户端回 null，跳过）。 */
    private val online = kotlinx.coroutines.flow.MutableStateFlow<List<dev.folia.data.online.login.ProviderPlaylist>>(emptyList())

    init {
        viewModelScope.launch {
            online.value = loadOnlinePlaylists()
        }
    }

    private suspend fun loadOnlinePlaylists(): List<dev.folia.data.online.login.ProviderPlaylist> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val collected = mutableListOf<dev.folia.data.online.login.ProviderPlaylist>()
            onlineClients.all().forEach { client ->
                runCatching { client.playlists() }.getOrNull()?.let { collected += it }
            }
            collected
        }

    val content: StateFlow<HomeContent> =
        combine(catalog.tracks, playlists, online) { tracks, lists, onlineLists ->
            buildHomeContent(tracks, lists, onlineLists)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeContent.Loading)

    /** 重扫曲库，顺手把线上歌单也重新问一遍。 */
    fun refreshLibrary() {
        catalog.refresh()
        viewModelScope.launch { online.value = loadOnlinePlaylists() }
    }

    /** 封面加载：UI 通过 produceState 调用（G4）。 */
    suspend fun loadCover(albumId: Long, sizePx: Int): android.graphics.Bitmap? =
        coverLoader.load(albumId, sizePx)
}
