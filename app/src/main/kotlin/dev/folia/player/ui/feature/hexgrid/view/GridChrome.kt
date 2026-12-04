package dev.folia.player.ui.feature.hexgrid.view

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import dev.folia.player.ui.kit.foliaClickable
import dev.folia.player.ui.theme.FoliaHexGrid
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme

/**
 * 网格墙顶部 Chrome（契约 10 号 §9.1/§9.2）：
 * 返回键（左，40px 圆钮）· 中间标题（z-70）· 右上胶囊槽位（本地形态放「播放全部」）。
 * 绝对定位语义由 Box + align 表达；背景按亮暗分支（isDaylight ? 黑 5% : 白 8%）。
 */
@Composable
fun HexGridChrome(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = FoliaTheme.colors
    // §9.2：返回键底 isDaylight ? rgba(0,0,0,0.05) : rgba(255,255,255,0.08)。
    val buttonBackground = if (colors.isDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        Color.Black.copy(alpha = 0.05f)
    }
    // 标题/胶囊底：color-mix(in srgb, var(--bg-color) 65%, transparent)。
    val pillBackground = colors.background.copy(alpha = FoliaHexGrid.chromeSurfaceAlpha)
    val pillShape = RoundedCornerShape(percent = 50)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = FoliaHexGrid.chromeInsetX, vertical = FoliaHexGrid.chromeInsetY),
    ) {
        // 返回键：left-6 top-5，w-10 h-10 圆。
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(FoliaHexGrid.chromeButton)
                .clip(CircleShape)
                .background(buttonBackground)
                .foliaClickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.ArrowBack,
                contentDescription = "返回",
                tint = colors.primary,
                modifier = Modifier.size(FoliaSpacing.lg),
            )
        }

        // 中间标题：left-1/2 top-5 -translate-x-1/2（标题 20% 胶囊底 → 用 bg 65% 一致处理）。
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                color = colors.primary,
                fontSize = FoliaHexGrid.chromeTitleSize,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(pillShape)
                    .background(pillBackground)
                    .padding(horizontal = FoliaSpacing.md, vertical = FoliaSpacing.xs),
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    color = colors.primary.copy(alpha = FoliaHexGrid.chromeSubtitleAlpha),
                    fontSize = FoliaHexGrid.chromeSubtitleSize,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = FoliaSpacing.xs)
                        .clip(pillShape)
                        .background(pillBackground)
                        .padding(horizontal = FoliaSpacing.md, vertical = FoliaSpacing.xs),
                )
            }
        }

        // 右上胶囊槽位：right-6 top-5。
        Box(
            modifier = Modifier.align(Alignment.CenterEnd),
            contentAlignment = Alignment.Center,
        ) {
            trailing?.invoke()
        }
    }
}
