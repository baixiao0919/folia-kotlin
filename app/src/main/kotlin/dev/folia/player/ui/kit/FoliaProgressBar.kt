package dev.folia.player.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaTheme

/**
 * 通用进度条（无业务语义）：2dp 轨道 + 强调色填充 + 4dp 圆点，可点可拖。
 * 用 Box 布局表达，不用 Canvas 手绘。回调只给 [0,1] 分数，时长换算由调用方负责。
 */
@Composable
fun FoliaProgressBar(
    progress: Float,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = FoliaTheme.colors
    val fraction = progress.coerceIn(0f, 1f)
    val alpha = if (enabled) 1f else 0.38f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(HIT_HEIGHT)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { offset ->
                        onSeekFraction((offset.x / size.width).coerceIn(0f, 1f))
                    },
                    onDrag = { change, _ ->
                        onSeekFraction((change.position.x / size.width).coerceIn(0f, 1f))
                        change.consume()
                    },
                )
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    onSeekFraction((offset.x / size.width).coerceIn(0f, 1f))
                }
            },
    ) {
        // 轨道
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .height(TRACK_HEIGHT)
                .clip(FoliaRadius.pill)
                .background(colors.track.copy(alpha = alpha)),
        )
        // 填充 + 圆点：圆点对齐填充右端（即 progress 位置）
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(fraction)
                .height(HIT_HEIGHT),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth()
                    .height(TRACK_HEIGHT)
                    .clip(FoliaRadius.pill)
                    .background(colors.accent.copy(alpha = alpha)),
            )
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .size(THUMB_DIAMETER)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = alpha)),
            )
        }
    }
}

private val TRACK_HEIGHT = 2.dp
private val HIT_HEIGHT = 28.dp
private val THUMB_DIAMETER = 8.dp
