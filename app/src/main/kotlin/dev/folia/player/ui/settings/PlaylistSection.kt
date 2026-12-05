package dev.folia.player.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.folia.domain.model.Playlist
import dev.folia.domain.repository.PlaylistRepository
import dev.folia.player.ui.kit.FoliaSettingRow
import dev.folia.player.ui.kit.FoliaSettingsGroup
import dev.folia.player.ui.kit.FoliaTextButton
import dev.folia.player.ui.theme.FoliaTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** 歌单管理的状态持有者：只做增删改，曲目本体仍由曲库解析（与 [Playlist] 契约一致）。 */
@HiltViewModel
class PlaylistSectionViewModel @Inject constructor(
    private val repository: PlaylistRepository,
    private val onlinePlaylists: dev.folia.data.online.login.OnlinePlaylistClients,
) : ViewModel() {

    /** 线上歌单：登录了哪个平台就问哪家（现在接的是飞牛，其余平台按同一接口补）。 */
    val online = androidx.compose.runtime.mutableStateOf<List<dev.folia.data.online.login.ProviderPlaylist>>(emptyList())
    val onlineLoading = androidx.compose.runtime.mutableStateOf(false)
    val onlineTracks = androidx.compose.runtime.mutableStateOf<Pair<String, List<dev.folia.data.online.login.ProviderPlaylistTrack>>?>(null)

    init {
        viewModelScope.launch {
            onlineLoading.value = true
            val collected = mutableListOf<dev.folia.data.online.login.ProviderPlaylist>()
            onlinePlaylists.all().forEach { client ->
                runCatching { client.playlists() }.getOrNull()?.let { collected += it }
            }
            online.value = collected
            onlineLoading.value = false
        }
    }

    fun openOnline(playlist: dev.folia.data.online.login.ProviderPlaylist) {
        viewModelScope.launch {
            val client = onlinePlaylists.of(playlist.providerId) ?: return@launch
            val tracks = runCatching { client.tracks(playlist.id) }.getOrDefault(emptyList())
            onlineTracks.value = playlist.name to tracks
        }
    }

    fun closeOnline() { onlineTracks.value = null }

    val playlists: StateFlow<List<Playlist>> = repository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun create(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            repository.save(
                Playlist(
                    id = "pl-" + UUID.randomUUID().toString().take(8),
                    name = trimmed,
                    trackIds = emptyList(),
                ),
            )
        }
    }

    fun rename(playlist: Playlist, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed == playlist.name) return
        viewModelScope.launch { repository.save(playlist.copy(name = trimmed)) }
    }

    fun delete(id: String) {
        viewModelScope.launch { repository.delete(id) }
    }
}

/**
 * 设置 → 主页与歌单 →「歌单」：本地歌单的增删改。
 *
 * sonnet 的歌单管理在集合页里（长按 / 更多菜单），安卓这边集合页是六边形墙，
 * 先把「管得住」的能力放在设置里：新建、改名、删除都能落地，不至于只能看不能改。
 */
@Composable
fun PlaylistSection(
    modifier: Modifier = Modifier,
    viewModel: PlaylistSectionViewModel = hiltViewModel(),
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val colors = FoliaTheme.colors

    val online by viewModel.online
    val onlineLoading by viewModel.onlineLoading
    val onlineTracks by viewModel.onlineTracks

    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Playlist?>(null) }
    var deleting by remember { mutableStateOf<Playlist?>(null) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        FoliaSettingsGroup(bare = true, first = false) {
            FoliaSettingRow(
                title = "新建歌单",
                subtitle = "建好之后可以在歌单页往里加歌",
                first = true,
                trailing = {
                    FoliaTextButton(text = "新建", onClick = { creating = true })
                },
            )
            if (playlists.isEmpty()) {
                FoliaSettingRow(
                    title = "还没有歌单",
                    subtitle = "点右上角「新建」建一个",
                )
            } else {
                playlists.forEachIndexed { index, playlist ->
                    FoliaSettingRow(
                        title = playlist.name,
                        subtitle = "${playlist.trackIds.size} 首",
                        first = index == 0,
                        trailing = {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                FoliaTextButton(text = "改名", onClick = { renaming = playlist })
                                FoliaTextButton(
                                    text = "删除",
                                    color = colors.warn,
                                    onClick = { deleting = playlist },
                                )
                            }
                        },
                    )
                }
            }
        }

        if (creating) {
            NameDialog(
                title = "新建歌单",
                initial = "",
                confirmLabel = "建好",
                onDismiss = { creating = false },
                onConfirm = { name ->
                    viewModel.create(name)
                    creating = false
                },
            )
        }

        renaming?.let { target ->
            NameDialog(
                title = "歌单改名",
                initial = target.name,
                confirmLabel = "保存",
                onDismiss = { renaming = null },
                onConfirm = { name ->
                    viewModel.rename(target, name)
                    renaming = null
                },
            )
        }

        onlineTracks?.let { (name, tracks) ->
            AlertDialog(
                onDismissRequest = { viewModel.closeOnline() },
                title = { Text(name) },
                text = {
                    if (tracks.isEmpty()) {
                        Text("这个歌单里还没有歌，或者读不到内容。")
                    } else {
                        androidx.compose.foundation.lazy.LazyColumn(
                            modifier = Modifier.heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(tracks.size) { index ->
                                val track = tracks[index]
                                Text(
                                    "${index + 1}. ${track.title}" +
                                        if (track.artist.isNotBlank()) "  ·  ${track.artist}" else "",
                                    color = FoliaTheme.colors.onSurface,
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.closeOnline() }) { Text("关闭") }
                },
            )
        }

        deleting?.let { target ->
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text("删除歌单") },
                text = { Text("「${target.name}」会从列表里消失，里面的歌不受影响。") },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.delete(target.id)
                        deleting = null
                    }) { Text("删除", color = colors.warn) }
                },
                dismissButton = {
                    TextButton(onClick = { deleting = null }) { Text("算了") }
                },
            )
        }
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                label = { Text("名字") },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        },
        confirmButton = {
            TextButton(
                enabled = value.isNotBlank(),
                onClick = { onConfirm(value) },
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}