package dev.folia.player.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.model.ThemeMode
import dev.folia.player.ui.kit.FoliaChipRow
import dev.folia.player.ui.kit.FoliaIconButton
import dev.folia.player.ui.kit.FoliaSegmented
import dev.folia.player.ui.kit.FoliaSettingBlock
import dev.folia.player.ui.kit.FoliaSettingsGroup
import dev.folia.player.ui.screen.settings.HomeAndPlaylistPage
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType

/**
 * 设置页（复刻 sonnet SettingsModal 的分组外壳）：顶部横向分组 + 下方内容。
 *
 * 契约 11 号 §5 / B4：分组切换与主题选择全部走 kit（[FoliaChipRow] / [FoliaSegmented]），
 * 不再手写「Row + clickable + 圆点」。页面顺序里「主页与歌单」承载资料库界面切换。
 */
@Composable
fun SettingsScreen(
    viewModel: ThemeViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sections = listOf("外观", "主页与歌单", "播放", "存储")
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = FoliaSpacing.lg),
    ) {
        Spacer(Modifier.height(FoliaSpacing.lg))
        Row(verticalAlignment = Alignment.CenterVertically) {
            FoliaIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
            )
            Spacer(Modifier.width(FoliaSpacing.sm))
            Text(
                text = "设置",
                fontSize = FoliaType.headline,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = FoliaTheme.colors.primary,
            )
        }
        Spacer(Modifier.height(FoliaSpacing.md))

        FoliaChipRow(
            options = sections,
            selected = sections[selectedIndex],
            onSelect = { section -> selectedIndex = sections.indexOf(section) },
            label = { it },
        )
        Spacer(Modifier.height(FoliaSpacing.lg))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            when (selectedIndex) {
                0 -> AppearanceSection(viewModel)
                1 -> HomeAndPlaylistPage()
                2 -> PlaceholderSection("播放设置", "淡入淡出、音量归一化、后台播放等将在此配置。")
                3 -> PlaceholderSection("存储设置", "曲库扫描、缓存清理、方案库导入导出等将在此配置。")
            }
        }
    }
}

/**
 * 颜色主题（第 3 层，与资料库界面正交）：换 ThemeMode 不影响 suite，换 suite 不影响 ThemeMode。
 * 选项用分段控件，三项在手机宽度下仍可完整显示。
 */
@Composable
private fun AppearanceSection(viewModel: ThemeViewModel) {
    val mode by viewModel.mode.collectAsStateWithLifecycle()

    FoliaSettingsGroup(title = "颜色主题") {
        FoliaSettingBlock(
            title = "主题模式",
            subtitle = "只改颜色与明暗，不改资料库界面的画法",
        ) {
            FoliaSegmented(
                options = ThemeMode.entries,
                selected = mode,
                onSelect = viewModel::setMode,
                label = { themeModeLabel(it) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(
            text = "当前：${themeModeLabel(mode)}。资料库界面在「主页与歌单」里单独切换。",
            color = FoliaTheme.colors.textTertiary,
            fontSize = FoliaType.hint,
            modifier = Modifier
                .fillMaxWidth()
                .background(FoliaTheme.colors.fill, RoundedCornerShape(FoliaRadius.lg))
                .padding(FoliaSpacing.md),
        )
    }
}

@Composable
private fun PlaceholderSection(title: String, desc: String) {
    FoliaSettingsGroup(title = title) {
        Text(
            text = desc,
            fontSize = FoliaType.hint,
            color = FoliaTheme.colors.textTertiary,
        )
    }
}

private fun themeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "跟随系统"
    ThemeMode.DARK -> "午夜墨染"
    ThemeMode.LIGHT -> "日光素白"
}
