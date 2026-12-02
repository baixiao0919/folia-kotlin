package dev.folia.player.ui.wall

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 一级页签。short 是纵向放不下全名时的单字短形（上游 abbreviateSeamTabLabels 的规则）。 */
internal data class SeamTab(val label: String, val short: String)

/**
 * 缝里的那一列。
 *
 * 尺寸与顺序照上游首页窄缝：
 * 返回 / 音效 → 竖排页签 → 账户位（未登录是"连接在线平台"的蓝色圆键）→ 工具格。
 * 手机上是书脊态（宽 64dp、工具格单列 36dp）；展开后是窄缝 120dp / 完整 300dp。
 */
@Composable
internal fun SeamRail(
    widthDp: Float,
    tabs: List<SeamTab>,
    activeTab: Int,
    onSelectTab: (Int) -> Unit,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onGrid: () -> Unit,
    onMore: () -> Unit,
    onExpand: () -> Unit,
    accountName: String?,
    accent: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val compact = widthDp < 100f
    val ink = if (isDark) Color(0xFFF7F4EE.toInt()) else Color(0xFF1A1A1C.toInt())
    val paper = if (isDark) Color(0xFF141416.toInt()) else Color(0xFFEDEAE3.toInt())
    val padX = if (compact) 8.dp else 10.dp
    val tabSize = if (compact) 12.sp else 14.sp
    val iconBox = if (compact) 36.dp else 40.dp

    Column(
        modifier = modifier
            .width(widthDp.dp)
            .fillMaxHeight()
            .background(paper)
            .statusBarsPadding()
            .padding(horizontal = padX, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 返回 + 音效
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RailIcon(Icons.Filled.KeyboardArrowLeft, "返回", ink, 36.dp, onBack)
            RailIcon(Icons.Filled.GraphicEq, "音效", ink, 30.dp) { }
        }

        Spacer(Modifier.height(14.dp))

        // 竖排页签：一个页签一列，选中项套一层 14% 的圆角底。
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
        ) {
            tabs.forEachIndexed { index, tab ->
                val active = index == activeTab
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) ink.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelectTab(index) }
                        .padding(horizontal = if (compact) 3.dp else 4.dp, vertical = if (compact) 6.dp else 9.dp),
                ) {
                    Text(
                        text = if (compact) tab.short else tab.label,
                        color = if (active) ink else ink.copy(alpha = 0.62f),
                        fontSize = tabSize,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        lineHeight = tabSize * 1.05f,
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // 账户位：未登录是蓝色圆形"连接在线平台"键（视频里那块蓝色）。
        Box(
            Modifier
                .clip(RoundedCornerShape(20.dp))
                .size(if (compact) 36.dp else 40.dp)
                .background(if (accountName == null) accent.copy(alpha = 0.92f) else ink.copy(alpha = 0.10f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onLogin() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Link,
                contentDescription = if (accountName == null) "连接在线平台" else accountName,
                tint = if (accountName == null) Color.White else ink.copy(alpha = 0.75f),
                modifier = Modifier.size(18.dp),
            )
        }

        Spacer(Modifier.height(if (compact) 6.dp else 8.dp))

        // 工具格：书脊上一列，窄缝里 2x2。
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
        ) {
            RailIcon(Icons.Filled.Search, "搜索", ink, iconBox, onSearch)
            RailIcon(Icons.Filled.Settings, "设置", ink, iconBox, onSettings)
            if (compact) {
                RailIcon(Icons.Filled.GridView, "网格", ink, iconBox, onGrid)
                RailIcon(Icons.Filled.MoreHoriz, "更多", ink, iconBox, onMore)
                RailIcon(Icons.Filled.OpenInFull, "展开", ink, iconBox, onExpand)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RailIcon(Icons.Filled.GridView, "网格", ink, iconBox, onGrid)
                    RailIcon(Icons.Filled.MoreHoriz, "更多", ink, iconBox, onMore)
                }
                RailIcon(Icons.Filled.OpenInFull, "收起", ink, iconBox, onExpand)
            }
        }
    }
}

@Composable
private fun RailIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    ink: Color,
    box: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(box)
            .clip(RoundedCornerShape(12.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = ink.copy(alpha = 0.78f),
            modifier = Modifier.size(18.dp),
        )
    }
}
