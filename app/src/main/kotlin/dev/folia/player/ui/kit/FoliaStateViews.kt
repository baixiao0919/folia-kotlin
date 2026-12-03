package dev.folia.player.ui.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.folia.player.ui.theme.FoliaTheme

/**
 * 空态（无业务语义）：图标（可选）+ 说明 + 动作按钮。用于无数据 / 无权限 / 无结果。
 */
@Composable
fun FoliaEmptyState(
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            androidx.compose.material3.Icon(
                imageVector = icon,
                contentDescription = null,
                tint = FoliaTheme.colors.textTertiary,
            )
            Spacer(Modifier.height(12.dp))
        }
        Text(
            text = message,
            color = FoliaTheme.colors.textSecondary,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(12.dp))
            FoliaTextButton(text = actionLabel, onClick = onAction)
        }
    }
}

/**
 * 加载态（无业务语义）：居中进度 + 可选文案。
 */
@Composable
fun FoliaLoadingState(
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(
            color = FoliaTheme.colors.accent,
            strokeWidth = 2.dp,
        )
        if (label != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = label,
                color = FoliaTheme.colors.textSecondary,
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            )
        }
    }
}
