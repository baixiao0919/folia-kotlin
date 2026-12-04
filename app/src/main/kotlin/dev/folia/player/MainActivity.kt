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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.folia.domain.model.PlaybackStatus
import dev.folia.domain.model.Track
import dev.folia.domain.model.isBravaisActive
import dev.folia.player.service.PlaybackService
import dev.folia.player.state.home.HomeCard
import dev.folia.player.state.home.HomeCardType
import dev.folia.player.ui.PlayerViewModel
import dev.folia.player.ui.player.PlayerScreen
import dev.folia.player.ui.screen.home.BravaisCollectionScreen
import dev.folia.player.ui.screen.home.CollectionScreen
import dev.folia.player.ui.screen.home.HomeScreen
import dev.folia.player.ui.search.SearchScreen
import dev.folia.player.ui.settings.SettingsScreen
import dev.folia.player.ui.settings.ThemeViewModel
import dev.folia.player.ui.state.suite.LibrarySuiteViewModel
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
private enum class Screen { Home, Search, Collection, Player, Tone, Settings }

/** 集合页参数（首页卡）跨进程重建保存：曲库内容驱动，不含可失效句柄；null 表示未打开集合页。 */
private val CollectionSaver = Saver<HomeCard?, Map<String, Any>>(
    save = { card ->
        card?.let {
            mapOf(
                "id" to it.id,
                "name" to it.name,
                "type" to it.type.name,
                "description" to it.description,
                "coverAlbumId" to it.coverAlbumId,
                "isVirtual" to it.isVirtual,
                "trackIds" to ArrayList(it.trackIds),
            )
        }
    },
    restore = { saved ->
        @Suppress("UNCHECKED_CAST")
        HomeCard(
            id = saved["id"] as String,
            name = saved["name"] as String,
            type = HomeCardType.valueOf(saved["type"] as String),
            trackIds = saved["trackIds"] as List<String>,
            trackCount = (saved["trackIds"] as List<String>).size,
            description = saved["description"] as String,
            coverAlbumId = saved["coverAlbumId"] as Long,
            isVirtual = saved["isVirtual"] as Boolean,
        )
    },
)

@Composable
private fun AppNav(
    viewModel: PlayerViewModel,
    themeViewModel: ThemeViewModel,
    tracks: List<Track>,
    suiteViewModel: LibrarySuiteViewModel = hiltViewModel(),
) {
    var backStack by rememberSaveable { mutableStateOf(intArrayOf(Screen.Home.ordinal)) }
    // 当前打开的集合（首页卡）：栈顶是 Collection 时必有值。
    var collection by rememberSaveable(stateSaver = CollectionSaver) { mutableStateOf<HomeCard?>(null) }
    // 首页搜索框提交的词：搜索页以它起步（PC runSearch → SearchWorkspace）。
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val current = Screen.entries[backStack.last()]
    // 生效 suite：导航只读它决定「这一屏由谁画」，永不写它（契约 13 号 B11）。
    val activeSuite by suiteViewModel.active.collectAsStateWithLifecycle()

    fun navigate(screen: Screen) {
        backStack = backStack + screen.ordinal
    }

    fun back() {
        if (backStack.size > 1) backStack = backStack.copyOf(backStack.size - 1)
    }

    BackHandler(enabled = backStack.size > 1) { back() }

    when (current) {
        Screen.Home -> HomeScreen(
            onOpenSettings = { navigate(Screen.Settings) },
            onOpenSearch = { query ->
                searchQuery = query
                navigate(Screen.Search)
            },
            onOpenPlayer = { navigate(Screen.Player) },
            onOpenCollection = { card ->
                collection = card
                navigate(Screen.Collection)
            },
        )

        Screen.Collection -> {
            val card = collection
            if (card == null) {
                back()
            } else if (isBravaisActive(activeSuite)) {
                // 点歌单 = 在 bravais 这一套主题里翻到 collection 层（仍铺墙，−4°），不切 suite。
                BravaisCollectionScreen(
                    card = card,
                    tracks = tracks,
                    loadCover = viewModel::loadCover,
                    onBack = ::back,
                    onPlay = { list, startIndex -> viewModel.playQueue(list, startIndex) },
                    onOpenPlayer = { navigate(Screen.Player) },
                )
            } else {
                CollectionScreen(
                    card = card,
                    tracks = tracks,
                    loadCover = viewModel::loadCover,
                    onBack = ::back,
                    onPlay = { list, startIndex ->
                        viewModel.playQueue(list, startIndex)
                    },
                )
            }
        }

        Screen.Search -> SearchScreen(
            tracks = tracks,
            initialQuery = searchQuery,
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
