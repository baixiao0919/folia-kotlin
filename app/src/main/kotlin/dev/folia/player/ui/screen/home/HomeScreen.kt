package dev.folia.player.ui.screen.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.player.state.home.HomeCard
import dev.folia.player.state.home.HomeContent
import dev.folia.player.state.home.HomeTab
import dev.folia.player.state.home.HomeViewModel
import dev.folia.player.state.home.LocalSection
import dev.folia.player.ui.PlayerViewModel
import dev.folia.player.ui.feature.home.GridSlider
import dev.folia.player.ui.feature.home.HomeHeader
import dev.folia.player.ui.feature.home.LocalSectionTabs
import dev.folia.player.ui.kit.foliaClickable
import dev.folia.player.ui.player.FloatingPlayerControls
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType

/**
 * 首页（PC Grid3D 的本地库形态）：页头 + 本地 section 页签 + 网格滑轨 + 悬浮播放条。
 * Folia 组（歌单）与本地三 section 真实数据驱动；点击卡片进集合页（真实曲目与播放）。
 * 在线音源 / Navidrome / 舞台 / 队列拼贴入口判定不适用（差异表 D1/D5）。
 */
@Composable
fun HomeScreen(
    homeViewModel: HomeViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = hiltViewModel(),
    onOpenSettings: () -> Unit,
    onOpenSearch: (String) -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenCollection: (HomeCard) -> Unit,
) {
    val content by homeViewModel.content.collectAsStateWithLifecycle()
    val scanning by homeViewModel.scanning.collectAsStateWithLifecycle()
    val snapshot by playerViewModel.snapshot.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val permission = rememberAudioPermission()
    var granted by rememberSaveable { mutableStateOf(hasPermission(context, permission)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (ok) homeViewModel.refreshLibrary()
    }
    LaunchedEffect(granted) {
        if (granted) homeViewModel.refreshLibrary() else launcher.launch(permission)
    }

    var activeTab by rememberSaveable { mutableStateOf(HomeTab.LOCAL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    Surface(modifier = Modifier.fillMaxSize(), color = FoliaTheme.colors.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            HomeHeader(
                activeTab = activeTab,
                onTabSelected = { activeTab = it },
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                // PC runSearch：提交后把首页让给搜索结果页；词随行走。
                onSearchSubmit = { onOpenSearch(searchQuery.trim()) },
                onOpenSettings = onOpenSettings,
            )

            Box(Modifier.fillMaxWidth().weight(1f)) {
                when (val state = content) {
                    HomeContent.Loading -> Unit
                    HomeContent.Empty -> EmptyLibrary(scanning = scanning, onRetry = homeViewModel::refreshLibrary)
                    is HomeContent.Ready -> HomeBody(
                        activeTab = activeTab,
                        ready = state,
                        loadCover = homeViewModel::loadCover,
                        onOpenCollection = onOpenCollection,
                    )
                }
            }

            FloatingPlayerControls(
                track = snapshot.currentTrack,
                snapshot = snapshot,
                loadCover = playerViewModel::loadCover,
                onToggle = playerViewModel::togglePlayback,
                onNext = playerViewModel::next,
                onPrevious = playerViewModel::previous,
                onSeek = playerViewModel::seekTo,
                onCycleRepeat = playerViewModel::cycleRepeatMode,
                onShuffle = playerViewModel::shuffle,
                onOpenPlayer = onOpenPlayer,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(FoliaSpacing.sm),
            )
        }
    }
}

/** 首页主体：本地 section 页签 + 对应卡片滑轨；section 与焦点分别记忆（PC localMusicState）。 */
private data class LocalSectionState(
    val section: LocalSection = LocalSection.FOLDERS,
    val folderIndex: Int = 0,
    val albumIndex: Int = 0,
    val artistIndex: Int = 0,
) {
    val focusedIndex: Int
        get() = when (section) {
            LocalSection.FOLDERS -> folderIndex
            LocalSection.ALBUMS -> albumIndex
            LocalSection.ARTISTS -> artistIndex
        }

    fun withFocused(index: Int): LocalSectionState = when (section) {
        LocalSection.FOLDERS -> copy(folderIndex = index)
        LocalSection.ALBUMS -> copy(albumIndex = index)
        LocalSection.ARTISTS -> copy(artistIndex = index)
    }

    fun withSection(next: LocalSection): LocalSectionState = copy(section = next)
}

/** Bundle 可保存投影（普通 data class 不能直接进 rememberSaveable，会抛 IllegalArgumentException）。 */
private val LocalSectionStateSaver = Saver<LocalSectionState, List<Int>>(
    save = { listOf(it.section.ordinal, it.folderIndex, it.albumIndex, it.artistIndex) },
    restore = { saved ->
        LocalSectionState(
            section = LocalSection.entries[saved[0]],
            folderIndex = saved[1],
            albumIndex = saved[2],
            artistIndex = saved[3],
        )
    },
)

@Composable
private fun HomeBody(
    activeTab: HomeTab,
    ready: HomeContent.Ready,
    loadCover: suspend (Long, Int) -> Bitmap?,
    onOpenCollection: (HomeCard) -> Unit,
) {
    var sectionState by rememberSaveable(stateSaver = LocalSectionStateSaver) { mutableStateOf(LocalSectionState()) }

    Column(Modifier.fillMaxSize()) {
        // 二级 section 页签：仅本地页签（PC GridViewTabs；GridMap「全部专辑」入口本轮不做，差异表 H2）。
        if (activeTab == HomeTab.LOCAL) {
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                LocalSectionTabs(
                    active = sectionState.section,
                    onSelect = { sectionState = sectionState.withSection(it) },
                )
            }
        }

        val cards: List<HomeCard> = when (activeTab) {
            HomeTab.FOLIA -> ready.foliaCards
            HomeTab.LOCAL -> when (sectionState.section) {
                LocalSection.FOLDERS -> ready.folders
                LocalSection.ALBUMS -> ready.albums
                LocalSection.ARTISTS -> ready.artists
            }
        }
        val emptyMessage = when (activeTab) {
            HomeTab.FOLIA -> "还没有歌单"
            HomeTab.LOCAL -> sectionState.section.emptyMessage
        }

        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
            GridSlider(
                cards = cards,
                focusedIndex = sectionState.focusedIndex,
                onFocusedIndexChange = { sectionState = sectionState.withFocused(it) },
                onSelect = { card, _ -> onOpenCollection(card) },
                loadCover = loadCover,
                emptyMessage = emptyMessage,
            )
        }
    }
}

/** 空曲库（PC LocalGrid3DView isEmptyLibrary：图标 + 文案；导入动作移动端不适用，提供重扫）。 */
@Composable
private fun EmptyLibrary(
    scanning: Boolean,
    onRetry: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(FoliaSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FoliaSpacing.lg, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = Icons.Filled.LibraryMusic,
            contentDescription = null,
            tint = FoliaTheme.colors.primary.copy(alpha = 0.6f),
            modifier = Modifier.size(64.dp),
        )
        Text(
            text = if (scanning) "正在扫描媒体库…" else "媒体库里没有找到音乐",
            color = FoliaTheme.colors.primary.copy(alpha = 0.6f),
            fontSize = FoliaType.rowEmphasis,
            fontWeight = FontWeight.Medium,
        )
        if (!scanning) {
            Text(
                text = "重新扫描",
                color = FoliaTheme.colors.primary,
                fontSize = FoliaType.row,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .background(FoliaTheme.colors.primary.copy(alpha = 0.1f), RoundedCornerShape(percent = 50))
                    .foliaClickable(onClick = onRetry)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun rememberAudioPermission(): String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    Manifest.permission.READ_MEDIA_AUDIO
} else {
    Manifest.permission.READ_EXTERNAL_STORAGE
}

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
