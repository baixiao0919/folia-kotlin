package dev.folia.player.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaTheme

/**
 * 通用文字按钮（无业务语义）：文字 + 可选底色，按下态由 [foliaClickable] 统一提供。
 */
@Composable
fun FoliaTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color? = null,
    container: Color = Color.Transparent,
    corner: Dp = FoliaRadius.lg,
    horizontalPadding: Dp = 12.dp,
    verticalPadding: Dp = 8.dp,
    fontWeight: FontWeight = FontWeight.Medium,
) {
    val alpha = if (enabled) 1f else 0.38f
    val resolvedColor = color ?: FoliaTheme.colors.primary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(container)
            .foliaClickable(enabled = enabled, onClick = onClick)
            .padding(PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = resolvedColor.copy(alpha = alpha),
            fontWeight = fontWeight,
        )
    }
}
