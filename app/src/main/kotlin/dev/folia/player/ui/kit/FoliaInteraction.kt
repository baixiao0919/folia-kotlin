package dev.folia.player.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import dev.folia.player.ui.theme.FoliaEase
import dev.folia.player.ui.theme.FoliaMotion

/**
 * 统一按压反馈（原版无 ripple，是瞬时缩放的「按钮应答」）：
 * 按下缩到 0.92，松手回弹，120ms、ease-out。禁用时不响应也不缩放。
 * 供所有可点控件复用，避免每处手写 interactionSource。
 */
@Composable
fun Modifier.foliaClickable(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = tween(FoliaMotion.fastMs, easing = FoliaEase.out),
        label = "pressScale",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

/**
 * 无按压缩放的点击：给整块容器用（面板卡片、遮罩、整张海报）。
 * 大块内容跟着缩 0.92 会像整页被按下去，这里只取点击语义。
 */
@Composable
fun Modifier.foliaTap(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        onClick = onClick,
    )
}
