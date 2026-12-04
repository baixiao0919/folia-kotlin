package dev.folia.player.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.folia.player.ui.theme.FoliaControl
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType

/**
 * 图片式选项（对应 sonnet settings kit 的 `PictureChoice`）：色样 + 文字，选中描边。
 *
 * 用于「信息条实色预设」「卡片样式」这类**看效果比看名字快**的选项。
 * [preview] 由调用方决定画什么（色块 / 点阵 / 格纹），本组件只负责排布与选中态。
 */
@Composable
fun <T> FoliaPictureChoice(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    columns: Int = 4,
    enabled: Boolean = true,
    preview: @Composable (T) -> Unit,
) {
    val colors = FoliaTheme.colors
    Column(
        modifier = modifier.alpha(if (enabled) 1f else 0.38f),
        verticalArrangement = Arrangement.spacedBy(FoliaSpacing.sm),
    ) {
        options.chunked(columns).forEach { rowOptions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FoliaSpacing.sm),
            ) {
                rowOptions.forEach { option ->
                    PictureCell(
                        selected = option == selected,
                        label = label(option),
                        enabled = enabled,
                        onClick = { onSelect(option) },
                        modifier = Modifier.weight(1f),
                        preview = { preview(option) },
                    )
                }
                // 补齐最后一行的空位，避免剩下的格子被拉宽（等宽网格的视觉基线要稳）。
                repeat(columns - rowOptions.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PictureCell(
    selected: Boolean,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable () -> Unit,
) {
    val colors = FoliaTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(FoliaRadius.lg))
            .foliaClickable(enabled = enabled, onClick = onClick)
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(FoliaControl.picturePreviewHeight)
                .clip(RoundedCornerShape(FoliaRadius.md))
                .background(colors.fill2)
                .border(
                    width = if (selected) FoliaControl.selectionBorder else 1.dp,
                    color = if (selected) colors.accent else colors.line2,
                    shape = RoundedCornerShape(FoliaRadius.md),
                ),
        ) {
            Box(Modifier.fillMaxSize()) { preview() }
        }
        Text(
            text = label,
            color = if (selected) colors.primary else colors.textSecondary,
            fontSize = FoliaType.tag,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = FoliaSpacing.xs),
        )
    }
}
