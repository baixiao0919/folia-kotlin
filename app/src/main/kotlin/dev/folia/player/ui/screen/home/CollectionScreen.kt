package dev.folia.player.ui.screen.home

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.model.Track
import dev.folia.player.state.home.HomeCard
import dev.folia.player.state.home.HomeCardType
import dev.folia.player.ui.feature.hexgrid.state.rememberHexGridCamera
import dev.folia.player.ui.feature.hexgrid.view.HexGridChrome
import dev.folia.player.ui.feature.hexgrid.view.HexGridItemUi
import dev.folia.player.ui.feature.hexgrid.view.HexGridView
import dev.folia.player.ui.feature.hexgrid.view.PolaroidLayout
import dev.folia.player.ui.feature.morph.LocalMorphFlight
import dev.folia.player.ui.kit.foliaClickable
import dev.folia.player.ui.settings.SettingsViewModel
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType
import dev.folia.player.ui.util.formatTime

/**
 * 集合页（契约 10 号 §9.1）：一张首页卡打开后的 **hex 六边形网格墙**（tracks 模式，
 * fullBleed 卡），替换原 LazyColumn 列表占位（§14）。
 *
 * - 相机 / 焦点由 [rememberHexGridCamera]（StateHolder）持有，按 card.id 恢复（§11）；
 * - 卡片点击路由（§7.5）：焦点卡点击 = 从该曲起播；非焦点卡点击 = 居中；
 * - Chrome：返回（左）· 标题/副标题（中）· 播放全部（右上，本地形态的同步胶囊槽位）；
 * - 文案沿用现有中文硬编码风格（§13.2 D6 i18n 提取为全局后续项）。
 */
@Composable
fun CollectionScreen(
    card: HomeCard,
    tracks: List<Track>,
    loadCover: suspend (Long, Int) -> Bitmap?,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    /** 正在播放的曲目 id：对应卡勾描边（契约 21 号 §4.3）。 */
    currentTrackId: String? = null,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.values.collectAsStateWithLifecycle()
    // 网格视觉参数（契约 21 号 §3 / 23 号主页组）：全出血封面、方形卡、最小缩放与透明度。
    val fullBleed = settings["grid_view_full_bleed_cover"] == "true"
    val squareCards = settings["grid_view_square_card"] == "true"
    val minCardScale = settings["grid_view_min_card_scale"]?.toFloatOrNull() ?: 0.45f
    val minCardOpacity = settings["grid_view_min_card_opacity"]?.toFloatOrNull() ?: 0.4f
    val layoutMode = if (fullBleed) PolaroidLayout.FULL_BLEED else PolaroidLayout.POLAROID
    val resolved = remember(card.trackIds, tracks) {
        card.trackIds.mapNotNull { id -> tracks.firstOrNull { it.id == id } }
    }
    // §5.6 / §11：相机与焦点状态放状态持有者，按集合键恢复，不放 rememberSaveable 散件。
    val camera = rememberHexGridCamera(card.id)

    BackHandler(onBack = onBack)

    Box(
        Modifier
            .fillMaxSize()
            .background(FoliaTheme.colors.background),
    ) {
        if (resolved.isEmpty()) {
            EmptyCollection()
        } else {
            // 曲目 → feature 自有 UI 模型（§13.2 D2：feature 不依赖 state 层类型）。
            val items = remember(resolved) {
                resolved.map { track ->
                    HexGridItemUi(
                        id = track.id,
                        name = track.title,
                        subtitle = track.displaySubtitle,
                        detail = track.album,
                        durationText = formatTime(track.durationMs),
                        coverAlbumId = track.albumId,
                        isTrack = true,
                    )
                }
            }
            // 移形换影的落点：把网格容器实测矩形交给飞行层（契约 18 号 §4.5 D9）。
            val morph = LocalMorphFlight.current
            Box(
                Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { morph?.land(it.boundsInRoot()) },
            ) {
                HexGridView(
                    items = items,
                    camera = camera,
                    loadCover = loadCover,
                    onSelect = { index -> onPlay(resolved, index) },
                    emptyMessage = "这个集合里还没有歌",
                    currentId = currentTrackId,
                    layoutMode = layoutMode,
                    minCardScale = minCardScale,
                    minCardOpacity = minCardOpacity,
                    squareCards = squareCards,
                )
            }
            HexGridChrome(
                title = card.name,
                subtitle = sectionLabel(card) +
                    (if (card.description.isNotEmpty() && card.description != card.name) " · ${card.description}" else ""),
                onBack = onBack,
                trailing = if (resolved.isNotEmpty()) {
                    { PlayAllPill(onPlayAll = { onPlay(resolved, 0) }) }
                } else {
                    null
                },
            )
        }
    }
}

/** 右上「播放全部」胶囊（本地集合形态，占 §9.1 的同步/重试槽位）。 */
@Composable
private fun PlayAllPill(onPlayAll: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(FoliaTheme.colors.primary.copy(alpha = 0.1f))
            .foliaClickable(onClick = onPlayAll)
            .padding(horizontal = FoliaSpacing.lg, vertical = FoliaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FoliaSpacing.xs),
    ) {
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = FoliaTheme.colors.primary,
        )
        Text(
            text = "播放全部",
            color = FoliaTheme.colors.primary,
            fontSize = FoliaType.row,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** 空集合（原列表版的空态延续）。 */
@Composable
private fun EmptyCollection() {
    Box(
        Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "这个集合里还没有歌",
            color = FoliaTheme.colors.primary.copy(alpha = 0.4f),
            fontSize = FoliaType.row,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun sectionLabel(card: HomeCard): String = when (card.type) {
    HomeCardType.ALL_SONGS -> "全部歌曲"
    HomeCardType.FOLDER -> "文件夹"
    HomeCardType.ALBUM -> "专辑"
    HomeCardType.ARTIST -> "歌手"
    HomeCardType.PLAYLIST -> "歌单"
}
