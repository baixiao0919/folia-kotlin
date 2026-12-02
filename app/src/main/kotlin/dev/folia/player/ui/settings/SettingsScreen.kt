package dev.folia.player.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.model.ThemeMode

/**
 * 设置页（复刻 sonnet SettingsModal 的分组外壳）：左侧分组列表 + 右侧内容。
 * 手机窄屏改为顶部横向分组 + 下方内容。外观组内的主题切换接 ThemeViewModel。
 */
@Composable
fun SettingsScreen(
    viewModel: ThemeViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sections = listOf(
        Section("外观", Icons.Default.Star),
        Section("常规", Icons.Default.List),
        Section("播放", Icons.Default.PlayArrow),
        Section("存储", Icons.Default.Info),
    )
    var selected by remember { mutableIntStateOf(0) }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = MaterialTheme.colorScheme.onBackground)
            }
            Spacer(Modifier.width(8.dp))
            Text("设置", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
        }
        Spacer(Modifier.height(12.dp))

        // 分组胶囊（横向）
        Row(modifier = Modifier.fillMaxWidth()) {
            sections.forEachIndexed { i, s ->
                val active = i == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (active) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                        .clickable { selected = i }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        s.title,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        color = if (active) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            when (selected) {
                0 -> AppearanceSection(viewModel)
                1 -> PlaceholderSection("常规设置", "语言、主题跟随系统、启动行为等将在此配置。")
                2 -> PlaceholderSection("播放设置", "淡入淡出、音量归一化、后台播放等将在此配置。")
                3 -> PlaceholderSection("存储设置", "曲库扫描、缓存清理、方案库导入导出等将在此配置。")
            }
        }
    }
}

@Composable
private fun AppearanceSection(viewModel: ThemeViewModel) {
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    Text("主题模式", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(10.dp))
    val options = listOf(
        ThemeMode.SYSTEM to "跟随系统",
        ThemeMode.DARK to "午夜墨染（深色）",
        ThemeMode.LIGHT to "日光素白（浅色）",
    )
    options.forEach { (m, label) ->
        val active = m == mode
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14))
                .background(if (active) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                .clickable { viewModel.setMode(m) }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
            )
            Spacer(Modifier.width(12.dp))
            Text(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PlaceholderSection(title: String, desc: String) {
    Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(10.dp))
    Text(desc, fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f))
}

private data class Section(val title: String, val icon: ImageVector)
