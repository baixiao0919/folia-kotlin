package dev.folia.player.ui.feature.playerpanel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.folia.domain.playerpanel.PanelGeometry
import dev.folia.player.ui.kit.foliaClickable
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType

/**
 * 页签行（契约 20 号 §2.3）。
 *
 * 三条规则：
 * 1. 行高 36dp、名字 13sp、图标 16dp（竖轨 18dp）；
 * 2. **测量**决定名字是否全显示：放不下只显示当前页签的名字，其余仅图标（1px 容差）；
 * 3. 矮而宽走竖轨：只图标，名字进无障碍描述。
 */
@Composable
fun PanelTabDock(
    tabs: List<PanelTab>,
    selected: PanelTab,
    onSelect: (PanelTab) -> Unit,
    rail: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = FoliaTheme.colors

    if (rail) {
        Column(
            modifier = modifier
                .width(PanelMetrics.RailWidth)
                .heightIn(min = PanelMetrics.RailMinHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(FoliaSpacing.xs),
        ) {
            tabs.forEach { tab ->
                RailCell(tab, tab == selected) { onSelect(tab) }
            }
        }
        return
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(PanelMetrics.DockHeight),
    ) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val style = TextStyle(fontSize = FoliaType.panelTab, fontWeight = FontWeight.Medium)

        val iconPx = with(density) { 16.dp.toPx() }
        val gapPx = with(density) { 6.dp.toPx() }
        val padPx = with(density) { 12.dp.toPx() }
        val availablePx = with(density) { maxWidth.toPx() }

        // 1px 容差：浮点测量抖动不应触发降级。
        val neededPx = tabs.sumOf { tab ->
            (measurer.measure(tab.label, style).size.width + iconPx + gapPx + padPx).toDouble()
        }
        val namesFit = neededPx <= availablePx.toDouble() + 1.0

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                val active = tab == selected
                val showName = namesFit || active
                Row(
                    modifier = Modifier
                        .weight(if (showName) 1f else 0.55f)
                        .clip(RoundedCornerShape(FoliaRadius.md))
                        .foliaClickable { onSelect(tab) }
                        .background(
                            if (active) colors.fill else androidx.compose.ui.graphics.Color.Transparent,
                        )
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (active) colors.accent else colors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                    if (showName) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            color = if (active) colors.accent else colors.textSecondary,
                            fontSize = FoliaType.panelTab,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RailCell(tab: PanelTab, active: Boolean, onClick: () -> Unit) {
    val colors = FoliaTheme.colors
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(FoliaRadius.md))
            .foliaClickable(onClick = onClick)
            .background(if (active) colors.fill else androidx.compose.ui.graphics.Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = tab.label,
            tint = if (active) colors.accent else colors.textSecondary,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** 页签内容上方的发丝线（契约 §二 `BODY_TOP_PX` 的 line 段）。 */
@Composable
fun PanelBodyDivider(modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(PanelGeometry.BODY_LINE.dp)
            .background(FoliaTheme.colors.line),
    )
}
