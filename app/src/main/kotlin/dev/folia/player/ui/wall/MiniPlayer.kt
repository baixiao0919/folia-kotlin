package dev.folia.player.ui.wall

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 底部迷你播放条。
 *
 * 顺序照上游 LatticePlaybackControls：时间 → 进度 → 时间 → 播放键 → 均衡器。
 * 底是磨砂玻璃（半透明 + 细边），进度条轨高 2dp、可点可拖。
 */
@Composable
internal fun MiniPlayer(
    title: String?,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    accent: Color,
    isDark: Boolean,
    onToggle: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenTone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = if (isDark) Color(0xFF1B1B1F.toInt()).copy(alpha = 0.78f) else Color.White.copy(alpha = 0.82f)
    val ink = if (isDark) Color.White else Color(0xFF1A1A1C.toInt())
    val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(glass)
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            formatTime(positionMs),
            color = ink.copy(alpha = 0.72f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )

        Box(
            Modifier
                .weight(1f)
                .height(28.dp)
                .pointerInput(durationMs) {
                    if (durationMs <= 0) return@pointerInput
                    detectTapGestures { pos ->
                        onSeek((pos.x / size.width * durationMs).toLong().coerceIn(0L, durationMs))
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(Modifier.fillMaxWidth().height(28.dp)) {
                val cy = size.height / 2f
                drawLine(
                    color = ink.copy(alpha = 0.18f),
                    start = Offset(0f, cy),
                    end = Offset(size.width, cy),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                if (progress > 0f) {
                    drawLine(
                        color = if (isDark) Color(0xFFEDEDED.toInt()) else Color(0xFF232326.toInt()),
                        start = Offset(0f, cy),
                        end = Offset(size.width * progress, cy),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = if (isDark) Color(0xFFEDEDED.toInt()) else Color(0xFF232326.toInt()),
                        radius = 4.dp.toPx(),
                        center = Offset(size.width * progress, cy),
                    )
                }
            }
        }

        Text(
            formatTime(durationMs),
            color = ink.copy(alpha = 0.72f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )

        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(19.dp))
                .background(if (isDark) Color(0xFFF2F2F2.toInt()) else Color(0xFF17171A.toInt()))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying) "暂停" else "播放",
                tint = if (isDark) Color(0xFF0C0C10.toInt()) else Color.White,
                modifier = Modifier.size(20.dp),
            )
        }

        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(17.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpenTone),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Tune,
                contentDescription = "调音",
                tint = ink.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

internal fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "%02d:%02d".format(m, s)
}
