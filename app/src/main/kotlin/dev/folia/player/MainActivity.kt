package dev.folia.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.folia.domain.model.PlaybackStatus
import dev.folia.domain.model.Track
import dev.folia.player.service.PlaybackService
import dev.folia.player.ui.PlayerViewModel
import dev.folia.player.ui.library.LibraryScreen
import dev.folia.player.ui.player.PlayerScreen
import dev.folia.player.ui.search.SearchScreen
import dev.folia.player.ui.settings.SettingsScreen
import dev.folia.player.ui.settings.ThemeViewModel
import dev.folia.player.ui.theme.FoliaThemeRoot
import dev.folia.player.ui.tone.ToneScreen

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

            // 前台服务只为"后台继续响"而存在：第一次真正播放时才拉起来。
            LaunchedEffect(snapshot.status) {
                if (snapshot.status == PlaybackStatus.PLAYING) PlaybackService.start(this@MainActivity)
            }

            FoliaThemeRoot(mode = themeMode) {
                AppNav(
                    viewModel = viewModel,
                    themeViewModel = themeViewModel,
                    tracks = tracks,
                )
            }
        }
    }
}

/** 顶层目的地：页面之间只通过回调通信，互不持有对方；返回键按栈逐层退出。 */
private enum class Screen { Library, Search, Player, Tone, Settings }

@Composable
private fun AppNav(
    viewModel: PlayerViewModel,
    themeViewModel: ThemeViewModel,
    tracks: List<Track>,
) {
    var backStack by rememberSaveable { mutableStateOf(intArrayOf(Screen.Library.ordinal)) }
    val current = Screen.entries[backStack.last()]

    fun navigate(screen: Screen) {
        backStack = backStack + screen.ordinal
    }

    fun back() {
        if (backStack.size > 1) backStack = backStack.copyOf(backStack.size - 1)
    }

    BackHandler(enabled = backStack.size > 1) { back() }

    when (current) {
        Screen.Library -> LibraryScreen(
            onOpenSettings = { navigate(Screen.Settings) },
            onOpenSearch = { navigate(Screen.Search) },
            onOpenPlayer = { navigate(Screen.Player) },
        )

        Screen.Search -> SearchScreen(
            tracks = tracks,
            onBack = ::back,
            onPick = { track ->
                // 搜索结果真实播放：以当前曲库为队列、命中曲为起点
                val index = tracks.indexOf(track)
                if (index >= 0) viewModel.playAt(index)
                navigate(Screen.Player)
            },
        )

        Screen.Player -> PlayerScreen(
            onOpenTone = { navigate(Screen.Tone) },
            onBack = ::back,
        )

        Screen.Tone -> ToneScreen(onBack = ::back)

        Screen.Settings -> SettingsScreen(
            viewModel = themeViewModel,
            onBack = ::back,
        )
    }
}
