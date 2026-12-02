package dev.folia.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.folia.domain.model.PlaybackStatus
import dev.folia.player.service.PlaybackService
import dev.folia.player.ui.PlayerScreen
import dev.folia.player.ui.PlayerViewModel
import dev.folia.player.ui.search.SearchScreen
import dev.folia.player.ui.settings.SettingsScreen
import dev.folia.player.ui.settings.ThemeViewModel
import dev.folia.player.ui.theme.FoliaThemeRoot
import dev.folia.player.ui.theme.resolveTheme
import dev.folia.player.ui.tone.ToneScreen
import dev.folia.player.ui.wall.LibraryScreen

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels()
    private val themeViewModel: ThemeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
            val tracks by viewModel.tracks.collectAsStateWithLifecycle()
            val themeMode by themeViewModel.mode.collectAsStateWithLifecycle()

            // 首次进入拉一次曲库（权限缺失时 ViewModel 内部吞掉异常）
            LaunchedEffect(Unit) { viewModel.refreshLibrary() }

            // 前台服务只为"后台继续响"而存在：第一次真正播放时才拉起来。
            LaunchedEffect(snapshot.status) {
                if (snapshot.status == PlaybackStatus.PLAYING) PlaybackService.start(this@MainActivity)
            }

            FoliaThemeRoot(mode = themeMode) {
                AppNav(
                    viewModel = viewModel,
                    themeViewModel = themeViewModel,
                    tracks = tracks,
                    accent = Color(resolveTheme(themeMode).accent),
                    isDark = resolveTheme(themeMode).isDark,
                )
            }
        }
    }
}

/** 顶层目的地：页面之间只通过回调通信，互不持有对方。 */
private enum class Screen { Library, Search, Player, Tone, Settings }

@Composable
private fun AppNav(
    viewModel: PlayerViewModel,
    themeViewModel: ThemeViewModel,
    tracks: List<dev.folia.domain.model.Track>,
    accent: Color,
    isDark: Boolean,
) {
    var screen by rememberSaveable { mutableStateOf(Screen.Library) }
    var searchSeed by rememberSaveable { mutableStateOf("") }
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()

    when (screen) {
        Screen.Library -> LibraryScreen(
            tracks = tracks,
            snapshot = snapshot,
            accent = accent,
            isDark = isDark,
            onOpenSettings = { screen = Screen.Settings },
            onOpenSearch = { searchSeed = ""; screen = Screen.Search },
            onOpenTone = { screen = Screen.Tone },
            onOpenPlayer = { screen = Screen.Player },
            onTogglePlayback = { viewModel.togglePlayback() },
            onSeek = { viewModel.seekTo(it) },
            onPickTrack = { track ->
                val index = tracks.indexOf(track)
                if (index >= 0) viewModel.playAt(index)
                screen = Screen.Player
            },
        )

        Screen.Search -> SearchScreen(
            tracks = tracks,
            initialQuery = searchSeed,
            onBack = { screen = Screen.Library },
            onPick = { _ -> screen = Screen.Player },
        )

        Screen.Player -> PlayerScreen(
            viewModel = viewModel,
            onOpenTone = { screen = Screen.Tone },
            onBack = { screen = Screen.Library },
        )

        Screen.Tone -> ToneScreen(onBack = { screen = Screen.Player })

        Screen.Settings -> SettingsScreen(
            viewModel = themeViewModel,
            onBack = { screen = Screen.Library },
        )
    }
}
