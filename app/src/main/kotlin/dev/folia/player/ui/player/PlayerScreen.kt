package dev.folia.player.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.model.PlaybackStatus
import dev.folia.domain.model.RepeatMode
import dev.folia.player.ui.PlayerViewModel
import dev.folia.player.ui.kit.FoliaCover
import dev.folia.player.ui.kit.FoliaIconButton
import dev.folia.player.ui.kit.FoliaProgressBar
import dev.folia.player.ui.kit.FoliaTextButton
import dev.folia.player.ui.kit.sampleCoverFor
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSize
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType
import dev.folia.player.ui.util.formatClock

/**
 * 全屏播放页（页面层，阶段二验证页）：
 * 只负责组合业务组件，不直接操作播放器实现。
 * 封面 / 控制 / 循环 / 随机 / 进度 / 音量 / 队列全部真实接通（视觉层与歌词本轮暂缓）。
 */
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel = hiltViewModel(),
    onOpenTone: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val volume by viewModel.volume.collectAsStateWithLifecycle()

    Surface(modifier = Modifier.fillMaxSize(), color = FoliaTheme.colors.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            PlayerHeader(onBack = onBack, onOpenTone = onOpenTone)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                NowPlayingCard(
                    snapshot = snapshot,
                    loadCover = viewModel::loadCover,
                    onSeek = viewModel::seekTo,
                )

                Spacer(Modifier.height(FoliaSpacing.lg))

                PlaybackControls(
                    snapshot = snapshot,
                    onToggle = viewModel::togglePlayback,
                    onNext = viewModel::next,
                    onPrevious = viewModel::previous,
                    onCycleRepeat = viewModel::cycleRepeatMode,
                    onShuffle = viewModel::shuffle,
                )

                Spacer(Modifier.height(FoliaSpacing.md))

                VolumeRow(
                    volume = volume,
                    onVolume = viewModel::setVolume,
                )

                Spacer(Modifier.height(FoliaSpacing.lg))

                QueuePanel(
                    queue = queue,
                    currentIndex = snapshot.queueIndex,
                    loadCover = viewModel::loadCover,
                    onPlayAt = { index ->
                        // 队列播放：以当前队列为播放源
                        viewModel.playQueue(queue, index)
                    },
                    onMoveToNext = viewModel::moveToNext,
                    onMoveToEnd = viewModel::moveToEnd,
                    onRemoveAt = viewModel::removeAt,
                    onShuffle = viewModel::shuffle,
                    onClear = viewModel::clearQueue,
                    modifier = Modifier.height(360.dp),
                )
            }

            FloatingPlayerControls(
                track = snapshot.currentTrack,
                snapshot = snapshot,
                loadCover = viewModel::loadCover,
                onToggle = viewModel::togglePlayback,
                onNext = viewModel::next,
                onPrevious = viewModel::previous,
                onSeek = viewModel::seekTo,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onShuffle = viewModel::shuffle,
                onOpenPlayer = {},
                modifier = Modifier.navigationBarsPadding().padding(FoliaSpacing.sm),
            )
        }
    }
}

@Composable
private fun PlayerHeader(onBack: () -> Unit, onOpenTone: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = FoliaSpacing.sm, vertical = FoliaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FoliaIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "返回",
            onClick = onBack,
        )
        Text(
            text = "正在播放",
            color = FoliaTheme.colors.primary,
            fontSize = FoliaType.headline,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = FoliaSpacing.sm),
        )
        FoliaIconButton(
            icon = Icons.Filled.Tune,
            contentDescription = "调音",
            onClick = onOpenTone,
        )
    }
}

@Composable
private fun NowPlayingCard(
    snapshot: dev.folia.domain.model.PlaybackSnapshot,
    loadCover: suspend (Long, Int) -> android.graphics.Bitmap?,
    onSeek: (Long) -> Unit,
) {
    val track = snapshot.currentTrack
    val colors = FoliaTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = FoliaSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FoliaCover(
            key = track?.albumId,
            load = { if (track != null) loadCover(track.albumId, 360) else null },
            modifier = Modifier
                .size(280.dp)
                .clip(RoundedCornerShape(FoliaRadius.xl)),
            contentDescription = track?.title,
            placeholder = sampleCoverFor(track?.albumId),
        )
        Spacer(Modifier.height(FoliaSpacing.lg))
        Text(
            text = track?.title ?: "未在播放",
            color = colors.primary,
            fontSize = FoliaType.headline,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(FoliaSpacing.xs))
        Text(
            text = when {
                snapshot.message.isNotEmpty() -> snapshot.message
                track != null -> track.displaySubtitle
                else -> "从曲库选择一首开始播放"
            },
            color = if (snapshot.message.isNotEmpty()) colors.error else colors.textSecondary,
            fontSize = FoliaType.row,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(FoliaSpacing.lg))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatClock(snapshot.positionMs),
                color = colors.textSecondary,
                fontSize = FoliaType.tag,
            )
            FoliaProgressBar(
                progress = snapshot.progress,
                onSeekFraction = { fraction ->
                    if (snapshot.durationMs > 0) onSeek((fraction * snapshot.durationMs).toLong())
                },
                enabled = snapshot.durationMs > 0,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = FoliaSpacing.sm),
            )
            Text(
                text = formatClock(snapshot.durationMs),
                color = colors.textSecondary,
                fontSize = FoliaType.tag,
            )
        }
    }
}

@Composable
private fun PlaybackControls(
    snapshot: dev.folia.domain.model.PlaybackSnapshot,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCycleRepeat: () -> Unit,
    onShuffle: () -> Unit,
) {
    val colors = FoliaTheme.colors
    val playing = snapshot.status == PlaybackStatus.PLAYING
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FoliaIconButton(
            icon = repeatIcon(snapshot.repeatMode),
            contentDescription = "循环模式：${snapshot.repeatMode}",
            onClick = onCycleRepeat,
            size = FoliaSize.iconButton,
            iconSize = 20.dp,
            tint = if (snapshot.repeatMode != RepeatMode.OFF) colors.accent else colors.textSecondary,
        )
        Spacer(Modifier.width(FoliaSpacing.md))
        FoliaIconButton(
            icon = Icons.Filled.Shuffle,
            contentDescription = "打乱队列",
            onClick = onShuffle,
            size = FoliaSize.iconButton,
            iconSize = 20.dp,
            tint = colors.textSecondary,
        )
        Spacer(Modifier.width(FoliaSpacing.md))
        FoliaIconButton(
            icon = Icons.Filled.SkipPrevious,
            contentDescription = "上一首",
            onClick = onPrevious,
            enabled = snapshot.hasPrevious,
            size = FoliaSize.iconButton,
            iconSize = 26.dp,
        )
        Spacer(Modifier.width(FoliaSpacing.md))
        FoliaIconButton(
            icon = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (playing) "暂停" else "播放",
            onClick = onToggle,
            enabled = snapshot.currentTrack != null,
            size = FoliaSize.playButton + 8.dp,
            iconSize = 30.dp,
            circular = true,
            tint = colors.onAccent,
            container = colors.accent,
        )
        Spacer(Modifier.width(FoliaSpacing.md))
        FoliaIconButton(
            icon = Icons.Filled.SkipNext,
            contentDescription = "下一首",
            onClick = onNext,
            enabled = snapshot.hasNext,
            size = FoliaSize.iconButton,
            iconSize = 26.dp,
        )
    }
}

@Composable
private fun VolumeRow(volume: Float, onVolume: (Float) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = FoliaSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "音量",
            color = FoliaTheme.colors.textSecondary,
            fontSize = FoliaType.tag,
        )
        Spacer(Modifier.width(FoliaSpacing.md))
        Slider(
            value = volume,
            onValueChange = onVolume,
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun repeatIcon(mode: RepeatMode): ImageVector = when (mode) {
    RepeatMode.ONE -> Icons.Filled.RepeatOne
    else -> Icons.Filled.Repeat
}
