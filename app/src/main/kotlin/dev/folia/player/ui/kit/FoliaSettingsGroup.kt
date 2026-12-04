package dev.folia.player.ui.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.folia.player.ui.theme.FoliaControl
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType

/**
 * 设置分组外壳（对应 sonnet settings kit 的 `Group`）。
 *
 * 统一「分组标题 + 行间距 + 组间留白」三件事，避免每个页面各写一套 margin。
 * [bare] = true 时不画标题（「资料库界面」是页面第一组，原版无标题装饰）。
 */
@Composable
fun FoliaSettingsGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    bare: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FoliaTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        if (!bare && title != null) {
            Text(
                text = title,
                color = colors.primary.copy(alpha = 0.9f),
                fontSize = FoliaType.rowEmphasis,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = FoliaSpacing.sm),
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(FoliaControl.groupGap),
            content = content,
        )
        Spacer(Modifier.height(FoliaSpacing.xxl))
    }
}

/**
 * 设置行（对应 sonnet settings kit 的 `Row`）：标题 + 可选说明 + 尾随控件。
 * [onClick] 非空时整行可点（例如打开二级页）；控件型设置不要传 onClick，交给尾随控件。
 */
@Composable
fun FoliaSettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val colors = FoliaTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(FoliaRadius.lg))
                        .foliaClickable(enabled = enabled, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.primary.copy(alpha = if (enabled) 0.92f else 0.38f),
                fontSize = FoliaType.rowEmphasis,
                fontWeight = FontWeight.Medium,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = colors.textTertiary,
                    fontSize = FoliaType.hint,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        trailing()
    }
}

/**
 * 「标签在上、控件在下」的设置块：分段控件、滑杆、图片选项都用它包。
 * 标题与 [FoliaSettingRow] 一致，保证同一页里的文字基线统一。
 */
@Composable
fun FoliaSettingBlock(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable () -> Unit,
) {
    val colors = FoliaTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = colors.primary.copy(alpha = 0.92f),
            fontSize = FoliaType.rowEmphasis,
            fontWeight = FontWeight.Medium,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                color = colors.textTertiary,
                fontSize = FoliaType.hint,
                modifier = Modifier.padding(top = 2.dp, bottom = FoliaSpacing.sm),
            )
        } else {
            Spacer(Modifier.height(FoliaSpacing.sm))
        }
        content()
    }
}
