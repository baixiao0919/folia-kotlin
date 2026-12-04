package dev.folia.player.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.folia.player.ui.theme.FoliaControl
import dev.folia.player.ui.theme.FoliaMotion
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType

/**
 * 通用分段控件（对应 sonnet settings kit 的 `Segmented`）。
 *
 * 用途：资料库界面切换、透光档位、每块窗数、信息条方向。**不要再手写「Row + clickable + 圆点」**
 * 冒充单选（契约 11 号 B4）——那既不自绘得好看，也没有选中态的动效。
 *
 * 选项等宽排布；选中项用主文字色做底、页面底色做字，未选中项只有文字。
 * 选项超过 4 个时建议改用 [FoliaPictureChoice] 或缩短标签。
 */
@Composable
fun <T> FoliaSegmented(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = FoliaTheme.colors
    Row(
        modifier = modifier
            .height(FoliaControl.segmentHeight)
            .clip(FoliaRadius.pill)
            .background(colors.fill)
            .alpha(if (enabled) 1f else 0.38f)
            .padding(FoliaControl.segmentInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val active = option == selected
            val background by animateColorAsState(
                targetValue = if (active) colors.primary else Color.Transparent,
                animationSpec = tween(FoliaMotion.fastMs),
                label = "segmentBackground",
            )
            val foreground by animateColorAsState(
                targetValue = if (active) colors.background else colors.textSecondary,
                animationSpec = tween(FoliaMotion.fastMs),
                label = "segmentForeground",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(FoliaRadius.pill)
                    .background(background)
                    .foliaClickable(enabled = enabled) { onSelect(option) }
                    .padding(horizontal = FoliaControl.segmentItemPaddingH),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label(option),
                    color = foreground,
                    fontSize = FoliaType.row,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
