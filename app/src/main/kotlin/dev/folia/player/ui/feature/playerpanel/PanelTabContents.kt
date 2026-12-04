package dev.folia.player.ui.feature.playerpanel

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.folia.domain.model.PlaybackSnapshot
import dev.folia.domain.model.RepeatMode
import dev.folia.domain.model.Track
import dev.folia.player.ui.kit.FoliaCover
import dev.folia.player.ui.kit.FoliaIconButton
import dev.folia.player.ui.kit.FoliaSegmented
import dev.folia.player.ui.kit.FoliaSlider
import dev.folia.player.ui.kit.FoliaTextButton
import dev.folia.player.ui.kit.foliaClickable
import dev.folia.player.ui.kit.sampleCoverFor
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSize
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType
import dev.folia.player.ui.util.formatClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 封面页签：大封面 + 歌曲信息 + 主题来源（契约 17 号 §2 cover）。 */
@Composable
fun PanelCoverTab(
    track: Track?,
    loadCover: suspend (Long, Int) -> Bitmap?,
    modifier: Modifier = Modifier,
) {
    val colors = FoliaTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FoliaCover(
            key = track?.albumId,
            load = { if (track != null) loadCover(track.albumId, 480) else null },
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(FoliaRadius.xl)),
            contentDescription = track?.title,
            placeholder = sampleCoverFor(track?.albumId),
        )
        Spacer(Modifier.height(FoliaSpacing.md))
        Text(
            text = track?.title ?: "未在播放",
            color = colors.primary,
            fontSize = FoliaType.title,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = track?.displaySubtitle ?: "从曲库选择一首开始播放",
            color = colors.textSecondary,
            fontSize = FoliaType.hint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(FoliaSpacing.md))
        PanelMetaRow("主题来源", "跟随当前主题")
        PanelMetaRow("专辑", track?.album ?: "—")
    }
}

@Composable
private fun PanelMetaRow(label: String, value: String) {
    val colors = FoliaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = colors.textTertiary, fontSize = FoliaType.tag)
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            color = colors.textSecondary,
            fontSize = FoliaType.tag,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 控制页签：音量 / 循环 / 随机 / 外观入口（契约 17 号 §2 controls）。 */
@Composable
fun PanelControlsTab(
    volume: Float,
    onVolume: (Float) -> Unit,
    repeatMode: RepeatMode,
    onRepeatMode: (RepeatMode) -> Unit,
    onShuffle: () -> Unit,
    onOpenAppearance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FoliaTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        PanelSectionLabel("音量")
        Row(verticalAlignment = Alignment.CenterVertically) {
            FoliaSlider(
                value = volume,
                onValueChange = onVolume,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(FoliaSpacing.sm))
            Text(
                text = "${(volume * 100).toInt()}%",
                color = colors.textSecondary,
                fontSize = FoliaType.tag,
                fontWeight = FontWeight.Medium,
            )
        }

        Spacer(Modifier.height(FoliaSpacing.md))
        PanelSectionLabel("循环")
        FoliaSegmented(
            options = listOf(RepeatMode.OFF, RepeatMode.ALL, RepeatMode.ONE),
            selected = repeatMode,
            onSelect = onRepeatMode,
            label = { mode ->
                when (mode) {
                    RepeatMode.OFF -> "关闭"
                    RepeatMode.ALL -> "列表"
                    RepeatMode.ONE -> "单曲"
                }
            },
        )

        Spacer(Modifier.height(FoliaSpacing.md))
        PanelSectionLabel("队列")
        Row(horizontalArrangement = Arrangement.spacedBy(FoliaSpacing.sm)) {
            FoliaTextButton(text = "打乱队列", onClick = onShuffle)
            FoliaTextButton(text = "外观与动画", onClick = onOpenAppearance)
        }
    }
}

/** 播放列表页签：行高 40dp，操作常显（契约 17 号 §2 / D8，不做假 hover）。 */
@Composable
fun PanelQueueTab(
    queue: List<Track>,
    currentIndex: Int,
    loadCover: suspend (Long, Int) -> Bitmap?,
    /** 写过便签的曲目 id：行尾点一枚小标记，提醒"这首有草稿"。 */
    noteIds: Set<String> = emptySet(),
    onPlayAt: (Int) -> Unit,
    onMoveToNext: (Int) -> Unit,
    onMoveToEnd: (Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
    onShuffle: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FoliaTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PanelSectionLabel("${queue.size} 首")
            Spacer(Modifier.weight(1f))
            FoliaIconButton(
                icon = Icons.Filled.Shuffle,
                contentDescription = "打乱队列",
                onClick = onShuffle,
                enabled = queue.size > 2,
                size = FoliaSizeSmall,
                iconSize = 16.dp,
                tint = colors.textSecondary,
            )
            FoliaIconButton(
                icon = Icons.Filled.Close,
                contentDescription = "清空队列",
                onClick = onClear,
                enabled = queue.isNotEmpty(),
                size = FoliaSizeSmall,
                iconSize = 16.dp,
                tint = colors.textSecondary,
            )
        }

        if (queue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "队列为空", color = colors.textTertiary, fontSize = FoliaType.hint)
            }
            return@Column
        }

        queue.forEachIndexed { index, track ->
            PanelQueueRow(
                track = track,
                isCurrent = index == currentIndex,
                hasNote = track.id in noteIds,
                loadCover = loadCover,
                onPlay = { onPlayAt(index) },
                onMoveToNext = { onMoveToNext(index) },
                onMoveToEnd = { onMoveToEnd(index) },
                onRemove = { onRemoveAt(index) },
            )
        }
    }
}

@Composable
private fun PanelQueueRow(
    track: Track,
    isCurrent: Boolean,
    hasNote: Boolean,
    loadCover: suspend (Long, Int) -> Bitmap?,
    onPlay: () -> Unit,
    onMoveToNext: () -> Unit,
    onMoveToEnd: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = FoliaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(FoliaSize.queueRow)
            .clip(RoundedCornerShape(FoliaRadius.sm))
            .background(if (isCurrent) colors.fill else Color.Transparent)
            .foliaClickable(onClick = onPlay)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FoliaCover(
            key = track.albumId,
            load = { loadCover(track.albumId, 36) },
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(FoliaRadius.sm)),
            contentDescription = track.title,
            placeholder = sampleCoverFor(track.albumId),
        )
        Spacer(Modifier.width(FoliaSpacing.sm))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isCurrent) colors.accent else colors.primary,
                fontSize = FoliaType.queueTitle,
                lineHeight = FoliaType.queueTitleLineHeight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.displaySubtitle,
                color = colors.textSecondary,
                fontSize = FoliaType.queueSubtitle,
                lineHeight = FoliaType.queueSubtitleLineHeight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (hasNote) {
            Icon(
                imageVector = Icons.Filled.EditNote,
                contentDescription = "有便签",
                tint = colors.accent.copy(alpha = 0.66f),
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(2.dp))
        }
        FoliaIconButton(
            icon = Icons.Filled.SkipNext,
            contentDescription = "下一首播放",
            onClick = onMoveToNext,
            size = FoliaSizeSmall,
            iconSize = 14.dp,
            tint = colors.textSecondary,
        )
        FoliaIconButton(
            icon = Icons.Filled.ArrowDownward,
            contentDescription = "移到队尾",
            onClick = onMoveToEnd,
            size = FoliaSizeSmall,
            iconSize = 14.dp,
            tint = colors.textSecondary,
        )
        FoliaIconButton(
            icon = Icons.Filled.Close,
            contentDescription = "移除",
            onClick = onRemove,
            size = FoliaSizeSmall,
            iconSize = 14.dp,
            tint = colors.textSecondary,
        )
    }
}

/** 音质页签（本地形态，契约 17 号 §2 account）。 */
@Composable
fun PanelAccountTab(snapshot: PlaybackSnapshot, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        PanelMetaRow("音源", "本地曲库")
        PanelMetaRow("输出路由", snapshot.outputRoute.name)
        PanelMetaRow("采样延迟", "${snapshot.latencyMs} ms")
        PanelMetaRow("欠载次数", snapshot.xruns.toString())
    }
}

/** 文件夹页签（本地曲库信息，契约 17 号 §2 local）。 */
@Composable
fun PanelLocalTab(
    trackCount: Int,
    scanning: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FoliaTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        PanelMetaRow("本地曲目", "$trackCount 首")
        PanelMetaRow("扫描状态", if (scanning) "扫描中…" else "已就绪")
        Spacer(Modifier.height(FoliaSpacing.sm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            FoliaIconButton(
                icon = Icons.Filled.Refresh,
                contentDescription = "重新扫描",
                onClick = onRefresh,
                size = FoliaSizeSmall,
                iconSize = 16.dp,
                tint = colors.textSecondary,
            )
            Spacer(Modifier.width(FoliaSpacing.sm))
            Text(text = "重新扫描曲库", color = colors.textSecondary, fontSize = FoliaType.tag)
        }
    }
}

/**
 * 来源页签：这一版只有本地媒体库，就如实写「本地」，并把能核对的信息列出来。
 *
 * 不写「多音源接口缺失」之类的文案——在线音源已整块回退，页面上不该留一个
 * 指向不存在的功能的说明。等恢复在线音源时，这里再按 [Track] 的来源字段分支。
 */
@Composable
fun PanelSourceTab(
    track: Track?,
    modifier: Modifier = Modifier,
) {
    val colors = FoliaTheme.colors
    if (track == null) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(140.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "未在播放", color = colors.textSecondary, fontSize = FoliaType.row)
        }
        return
    }
    val added = remember(track.dateAddedSeconds) {
        if (track.dateAddedSeconds <= 0) {
            "未知"
        } else {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(track.dateAddedSeconds * 1000))
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        PanelMetaRow("音源", "本地媒体库")
        PanelMetaRow("位置", track.folderPath.ifBlank { "—" })
        PanelMetaRow("专辑", track.album.ifBlank { "—" })
        PanelMetaRow("艺术家", track.artist.ifBlank { "—" })
        PanelMetaRow("时长", formatClock(track.durationMs))
        PanelMetaRow("加入", added)
        Spacer(Modifier.height(FoliaSpacing.sm))
        Text(
            text = "文件来自本机媒体库，不经过网络。",
            color = colors.textTertiary,
            fontSize = FoliaType.tag,
        )
    }
}

/**
 * 占位页签：在线歌词 / AI 导演。
 *
 * 契约 20 号 §4.3 允许「能力不在本期则降级为占位并登记接口缺口」，
 * 所以这里如实说明缺哪条接口，不假装实现。
 */
@Composable
fun PanelPlaceholderTab(
    title: String,
    gap: String,
    modifier: Modifier = Modifier,
) {
    val colors = FoliaTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = title, color = colors.textSecondary, fontSize = FoliaType.row)
            Spacer(Modifier.height(4.dp))
            Text(
                text = gap,
                color = colors.textTertiary,
                fontSize = FoliaType.tag,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

private val FoliaSizeSmall = 28.dp
