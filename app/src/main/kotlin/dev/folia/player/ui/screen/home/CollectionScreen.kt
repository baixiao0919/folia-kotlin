package dev.folia.player.ui.screen.home

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.folia.domain.model.Track
import dev.folia.player.state.home.HomeCard
import dev.folia.player.state.home.HomeCardType
import dev.folia.player.ui.kit.FoliaCover
import dev.folia.player.ui.kit.foliaClickable
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType
import dev.folia.player.ui.util.formatTime

/**
 * 集合页（PC GridView 的本轮落地版）：一张首页卡打开后的曲目列表。
 * 真实数据（[HomeCard.trackIds] → 曲库曲目）、真实播放（以集合为队列，从点击行起播）。
 * PC 版的 hero 大图 / morph 转场 / 行内菜单（下一首播放·加入歌单等）后续补齐（差异表 H5）。
 */
@Composable
fun CollectionScreen(
    card: HomeCard,
    tracks: List<Track>,
    loadCover: suspend (Long, Int) -> Bitmap?,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
) {
    val resolved = card.trackIds.mapNotNull { id -> tracks.firstOrNull { it.id == id } }

    BackHandler(onBack = onBack)

    Surface(modifier = Modifier.fillMaxSize(), color = FoliaTheme.colors.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // 头部：返回 + 封面 + 名称 + 曲目数 + 播放全部
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = FoliaSpacing.lg, vertical = FoliaSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = FoliaTheme.colors.primary,
                    modifier = Modifier
                        .size(FoliaSize.iconButton)
                        .clip(FoliaRadius.pill)
                        .foliaClickable(onClick = onBack)
                        .padding(FoliaSpacing.sm),
                )
                FoliaCover(
                    key = card.coverAlbumId,
                    load = { loadCover(card.coverAlbumId, 96) },
                    modifier = Modifier
                        .padding(start = FoliaSpacing.md)
                        .size(56.dp)
                        .clip(RoundedCornerShape(FoliaRadius.md)),
                    contentDescription = card.name,
                )
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = FoliaSpacing.md),
                ) {
                    Text(
                        text = card.name,
                        color = FoliaTheme.colors.primary,
                        fontSize = FoliaType.headline,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = sectionLabel(card) + (if (card.description.isNotEmpty() && card.description != card.name) " · ${card.description}" else ""),
                        color = FoliaTheme.colors.textSecondary,
                        fontSize = FoliaType.hint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (resolved.isNotEmpty()) {
                    Row(
                        Modifier
                            .clip(FoliaRadius.pill)
                            .background(FoliaTheme.colors.primary.copy(alpha = 0.1f))
                            .foliaClickable(onClick = { onPlay(resolved, 0) })
                            .padding(horizontal = FoliaSpacing.lg, vertical = FoliaSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FoliaSpacing.xs),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = FoliaTheme.colors.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "播放全部",
                            color = FoliaTheme.colors.primary,
                            fontSize = FoliaType.row,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // 曲目列表：点击行即以集合为队列从该行播放
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
            ) {
                itemsIndexed(resolved, key = { _, track -> track.id }) { index, track ->
                    CollectionTrackRow(
                        index = index,
                        track = track,
                        loadCover = loadCover,
                        onClick = { onPlay(resolved, index) },
                    )
                }
            }
        }
    }
}

private object FoliaSize {
    val iconButton = 36.dp
}

private fun sectionLabel(card: HomeCard): String = when (card.type) {
    HomeCardType.ALL_SONGS -> "全部歌曲"
    HomeCardType.FOLDER -> "文件夹"
    HomeCardType.ALBUM -> "专辑"
    HomeCardType.ARTIST -> "歌手"
    HomeCardType.PLAYLIST -> "歌单"
}

@Composable
private fun CollectionTrackRow(
    index: Int,
    track: Track,
    loadCover: suspend (Long, Int) -> Bitmap?,
    onClick: () -> Unit,
) {
    val colors = FoliaTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = FoliaSpacing.lg, vertical = FoliaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${index + 1}",
            color = colors.textTertiary,
            fontSize = FoliaType.hint,
            modifier = Modifier.width(24.dp),
        )
        FoliaCover(
            key = track.albumId,
            load = { loadCover(track.albumId, 48) },
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(FoliaRadius.sm)),
            contentDescription = track.title,
        )
        Column(
            Modifier
                .weight(1f)
                .padding(start = FoliaSpacing.md),
        ) {
            Text(
                text = track.title,
                color = colors.primary,
                fontSize = FoliaType.rowEmphasis,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.displaySubtitle,
                color = colors.textSecondary,
                fontSize = FoliaType.hint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = formatTime(track.durationMs),
            color = colors.textTertiary,
            fontSize = FoliaType.tag,
        )
    }
}
