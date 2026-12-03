package dev.folia.player.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSize
import dev.folia.player.ui.theme.FoliaTheme

/**
 * 通用图标按钮（无业务语义）：圆角方形 / 圆形两种形态，图标 + 内容描述 + 可选底色。
 * 按下态由 [foliaClickable] 统一提供；禁用态降透明度。
 */
@Composable
fun FoliaIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = FoliaSize.iconButton,
    iconSize: Dp = FoliaSize.iconButton / 2,
    tint: Color? = null,
    container: Color = Color.Transparent,
    circular: Boolean = false,
) {
    val alpha = if (enabled) 1f else 0.38f
    val resolvedTint = tint ?: FoliaTheme.colors.primary
    Box(
        modifier = modifier
            .size(size)
            .clip(if (circular) CircleShape else FoliaRadius.pill)
            .background(container)
            .foliaClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = resolvedTint.copy(alpha = alpha),
            modifier = Modifier.size(iconSize),
        )
    }
}
