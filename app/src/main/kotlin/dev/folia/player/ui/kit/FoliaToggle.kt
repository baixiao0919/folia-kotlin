package dev.folia.player.ui.kit

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.folia.player.ui.theme.FoliaEase
import dev.folia.player.ui.theme.FoliaMotion
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSize
import dev.folia.player.ui.theme.FoliaTheme

/**
 * 通用开关（对应 kit/Toggle）：40×24，拇指 20dp，220ms ease-out 滑动。
 * 开启态轨道用强调色，关闭态用 [FoliaTheme.colors.track]（primary 17%）。
 */
@Composable
fun FoliaToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = FoliaTheme.colors
    val trackColor = if (checked) colors.accent else colors.track
    val alpha = if (enabled) 1f else 0.38f
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) TOGGLE_TRAVEL else 0.dp,
        animationSpec = tween(FoliaMotion.moveMs, easing = FoliaEase.out),
        label = "toggleThumb",
    )

    Box(
        modifier = modifier
            .size(width = FoliaSize.toggleWidth, height = FoliaSize.toggleHeight)
            .clip(FoliaRadius.pill)
            .background(trackColor.copy(alpha = alpha))
            .foliaClickable(enabled = enabled) { onCheckedChange(!checked) },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(horizontal = 2.dp)
                .offset(x = thumbOffset)
                .size(THUMB_DIAMETER)
                .clip(CircleShape)
                .background(colors.knob.copy(alpha = alpha)),
        )
    }
}

private val TOGGLE_TRAVEL = 16.dp
private val THUMB_DIAMETER = 20.dp
