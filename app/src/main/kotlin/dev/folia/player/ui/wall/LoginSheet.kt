package dev.folia.player.ui.wall

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class Platform(val name: String, val color: Color)

private val PLATFORMS = listOf(
    Platform("网易", Color(0xFFE8453C.toInt())),
    Platform("Spotify", Color(0xFF1ED760.toInt())),
    Platform("汽水", Color(0xFF3AD6C8.toInt())),
    Platform("B站", Color(0xFFFB7299.toInt())),
    Platform("GitHub", Color(0xFF8B949E.toInt())),
)

/**
 * 登录面板（纯 UI，不接任何平台接口）。
 *
 * 结构照上游 signIn 原型与演示视频：上方是平台标签行，中间是账号卡（头像 + 昵称 + ID），
 * 底部「同步数据 / 退出登录」。点遮罩或右上角关闭。
 */
@Composable
internal fun LoginSheet(
    accent: Color,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selected by remember { mutableIntStateOf(0) }
    val platform = PLATFORMS[selected]

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.52f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF1C1C20.toInt()))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 标题行
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Link, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "登录到 ${platform.name}",
                    color = Color(0xFFF7F4EE.toInt()),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭", tint = Color(0xFF9A9AA2.toInt()), modifier = Modifier.size(17.dp))
                }
            }

            // 平台标签行
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PLATFORMS.forEachIndexed { index, p ->
                    val active = index == selected
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.05f))
                            .border(
                                width = 1.dp,
                                color = if (active) Color.White.copy(alpha = 0.22f) else Color.Transparent,
                                shape = RoundedCornerShape(999.dp),
                            )
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { selected = index }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(p.color))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            p.name,
                            color = if (active) Color(0xFFF7F4EE.toInt()) else Color(0xFFB9B9C0.toInt()),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // 账号卡
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp)) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF2A2A30.toInt())),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Person,
                            contentDescription = null,
                            tint = Color(0xFF6E6E78.toInt()),
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    // 右下角连接小标
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(20.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accent)
                            .border(2.dp, Color(0xFF1C1C20.toInt()), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Link, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("123", color = Color(0xFFF7F4EE.toInt()), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${platform.name} · ID: 2038046501",
                        color = Color(0xFF9A9AA2.toInt()),
                        fontSize = 11.sp,
                    )
                }
            }

            Spacer(Modifier.height(2.dp))

            // 底部两个按钮
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SheetButton("同步数据", Modifier.weight(1f), primary = true, accent = accent) { onDismiss() }
                SheetButton("退出登录", Modifier.weight(1f), primary = false, accent = accent) { onDismiss() }
            }
        }
    }
}

@Composable
private fun SheetButton(
    label: String,
    modifier: Modifier,
    primary: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (primary) accent else Color.White.copy(alpha = 0.09f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (primary) Color.White else Color(0xFFD8D8DE.toInt()),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
