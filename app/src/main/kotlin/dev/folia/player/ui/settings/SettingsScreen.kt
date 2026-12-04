package dev.folia.player.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.device.AndroidLayout
import dev.folia.domain.device.DeviceType
import dev.folia.domain.device.Orientation
import dev.folia.domain.model.ThemeMode
import dev.folia.player.ui.insets.safePadding
import dev.folia.player.ui.kit.FoliaChipRow
import dev.folia.player.ui.kit.FoliaIconButton
import dev.folia.player.ui.kit.FoliaPictureChoice
import dev.folia.player.ui.kit.FoliaSegmented
import dev.folia.player.ui.kit.FoliaSettingBlock
import dev.folia.player.ui.kit.FoliaSettingRow
import dev.folia.player.ui.kit.FoliaSettingsGroup
import dev.folia.player.ui.kit.FoliaTextButton
import dev.folia.player.ui.kit.FoliaSlider
import dev.folia.player.ui.kit.FoliaToggle
import dev.folia.player.integration.CrashLog
import dev.folia.player.ui.screen.settings.HomeAndPlaylistPage
import dev.folia.player.ui.state.device.DeviceProfileViewModel
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType
import androidx.compose.foundation.shape.RoundedCornerShape

/**
 * 设置页（复刻 sonnet `SettingsModal`）：4 组 / 多页导航 + 逐项真实设置。
 *
 * 契约 19 号管「框架与控件」，23 号管「每页每项是什么、默认值、存储键」。
 * 页内所有项都来自 [SettingsSchema]，值落在 DataStore（[SettingsViewModel]），无占位、无假控件。
 * 桌面专属页（桌面 / 远程 / AI）按 D10 从导航移除；歌词样式 / 背景视觉按任务要求排除。
 */
@Composable
fun SettingsScreen(
    viewModel: ThemeViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    deviceViewModel: DeviceProfileViewModel = hiltViewModel(),
) {
    val values by settingsViewModel.values.collectAsStateWithLifecycle()
    var groupIndex by rememberSaveable { mutableIntStateOf(0) }
    var pageId by rememberSaveable { mutableStateOf(SettingsSchema.pagesOf(SettingsSchema.groups[0]).first().id) }

    val groups = SettingsSchema.groups
    val group = groups[groupIndex.coerceIn(groups.indices)]
    val pages = SettingsSchema.pagesOf(group)
    val page = pages.firstOrNull { it.id == pageId } ?: pages.first()

    Column(
        modifier = modifier
            .fillMaxSize()
            .safePadding(top = true, left = true, right = true)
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
                fontWeight = FontWeight.Bold,
                color = FoliaTheme.colors.primary,
            )
        }
        Spacer(Modifier.height(FoliaSpacing.md))

        // 一级：4 组
        FoliaChipRow(
            options = groups,
            selected = group,
            onSelect = { picked ->
                groupIndex = groups.indexOf(picked)
                pageId = SettingsSchema.pagesOf(picked).first().id
            },
            label = { it },
        )
        Spacer(Modifier.height(FoliaSpacing.sm))
        // 二级：组内页
        FoliaChipRow(
            options = pages,
            selected = page,
            onSelect = { pageId = it.id },
            label = { it.title },
        )
        Spacer(Modifier.height(FoliaSpacing.lg))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            when (page.id) {
                "appearance" -> {
                    AppearancePage(viewModel = viewModel, deviceViewModel = deviceViewModel)
                    SpecList(page.specs, values, settingsViewModel::set)
                }

                "home" -> {
                    HomeAndPlaylistPage()
                    SpecList(page.specs, values, settingsViewModel::set)
                }

                "developer" -> {
                    SpecList(page.specs, values, settingsViewModel::set)
                    CrashLogSection()
                }

                else -> SpecList(page.specs, values, settingsViewModel::set)
            }
        }
    }
}

/** 外观页：主题模式（沿用 ThemeViewModel）+ 安卓设备画像（契约 22 号）+ 通用外观项。 */
@Composable
private fun AppearancePage(
    viewModel: ThemeViewModel,
    deviceViewModel: DeviceProfileViewModel,
) {
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val profile by deviceViewModel.profile.collectAsStateWithLifecycle()
    val config = LocalConfiguration.current
    val shortSideDp = minOf(config.screenWidthDp, config.screenHeightDp).toFloat()
    val resolvedType = profile.resolvedType(shortSideDp)
    val resolvedScale = profile.resolvedUiScale(resolvedType)

    FoliaSettingsGroup(title = "颜色主题") {
        FoliaSettingBlock(title = "主题模式", subtitle = "只改颜色与明暗，不改资料库界面的画法") {
            FoliaSegmented(
                options = ThemeMode.entries,
                selected = mode,
                onSelect = viewModel::setMode,
                label = { themeModeLabel(it) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    FoliaSettingsGroup(title = "设备与方向") {
        FoliaSettingBlock(
            title = "设备类型",
            subtitle = "自动：短边 ≤ ${AndroidLayout.SHORT_SIDE_PHONE_MAX_DP.toInt()}dp 判为手机",
        ) {
            FoliaSegmented(
                options = listOf<DeviceType?>(null, DeviceType.PHONE, DeviceType.TABLET),
                selected = profile.deviceType,
                onSelect = deviceViewModel::setDeviceType,
                label = { type ->
                    when (type) {
                        null -> "自动"
                        DeviceType.PHONE -> "手机"
                        DeviceType.TABLET -> "平板"
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        FoliaSettingBlock(
            title = "界面缩放",
            subtitle = "当前生效 $resolvedScale%（横屏手机自动收 ${AndroidLayout.UI_SCALE_COMPACT_OFFSET}%）",
        ) {
            FoliaSlider(
                value = resolvedScale.toFloat(),
                onValueChange = { deviceViewModel.setUiScale(it.toInt()) },
                valueRange = AndroidLayout.UI_SCALE_MIN.toFloat()..AndroidLayout.UI_SCALE_MAX.toFloat(),
                steps = (AndroidLayout.UI_SCALE_MAX - AndroidLayout.UI_SCALE_MIN) / AndroidLayout.UI_SCALE_STEP - 1,
            )
        }
        FoliaSettingBlock(title = "方向", subtitle = "默认竖屏；横屏手机进入紧凑档") {
            FoliaSegmented(
                options = Orientation.entries,
                selected = profile.orientation,
                onSelect = deviceViewModel::setOrientation,
                label = { if (it == Orientation.PORTRAIT) "竖屏" else "横屏" },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 通用渲染：按注册表把每一项画成对应控件，值直连 DataStore。 */
@Composable
private fun SpecList(
    specs: List<SettingSpec>,
    values: Map<String, String>,
    onChange: (String, String) -> Unit,
) {
    FoliaSettingsGroup(bare = true) {
        specs.filter { it.visible(values) }.forEach { spec ->
            when (spec.kind) {
                SettingKind.TOGGLE -> ToggleItem(spec, values, onChange)
                SettingKind.SEGMENTED -> SegmentedItem(spec, values, onChange)
                SettingKind.SLIDER -> SliderItem(spec, values, onChange)
                SettingKind.SELECT -> SelectItem(spec, values, onChange)
                SettingKind.PICTURE -> PictureItem(spec, values, onChange)
            }
        }
    }
}

private fun valueOf(spec: SettingSpec, values: Map<String, String>): String =
    values[spec.id] ?: spec.default

@Composable
private fun ToggleItem(spec: SettingSpec, values: Map<String, String>, onChange: (String, String) -> Unit) {
    val checked = valueOf(spec, values).toBoolean()
    FoliaSettingRow(title = spec.title, subtitle = spec.subtitle) {
        FoliaToggle(checked = checked, onCheckedChange = { onChange(spec.id, it.toString()) })
    }
}

@Composable
private fun SegmentedItem(spec: SettingSpec, values: Map<String, String>, onChange: (String, String) -> Unit) {
    val current = valueOf(spec, values)
    FoliaSettingBlock(title = spec.title, subtitle = spec.subtitle) {
        FoliaSegmented(
            options = spec.options,
            selected = spec.options.firstOrNull { it.value == current } ?: spec.options.first(),
            onSelect = { onChange(spec.id, it.value) },
            label = { it.label },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SliderItem(spec: SettingSpec, values: Map<String, String>, onChange: (String, String) -> Unit) {
    val current = valueOf(spec, values).toFloatOrNull() ?: spec.min
    val shown = if (spec.step >= 1f) current.toInt().toString() else "%.2f".format(current)
    FoliaSettingBlock(title = spec.title, subtitle = spec.subtitle) {
        Text(
            text = "$shown${spec.unit}",
            color = FoliaTheme.colors.textSecondary,
            fontSize = FoliaType.hint,
        )
        FoliaSlider(
            value = current,
            onValueChange = { onChange(spec.id, it.toString()) },
            valueRange = spec.min..spec.max,
            steps = if (spec.step > 0f) (((spec.max - spec.min) / spec.step).toInt() - 1).coerceAtLeast(0) else 0,
        )
    }
}

@Composable
private fun SelectItem(spec: SettingSpec, values: Map<String, String>, onChange: (String, String) -> Unit) {
    val current = valueOf(spec, values)
    FoliaSettingBlock(title = spec.title, subtitle = spec.subtitle) {
        FoliaChipRow(
            options = spec.options,
            selected = spec.options.firstOrNull { it.value == current } ?: spec.options.first(),
            onSelect = { onChange(spec.id, it.value) },
            label = { it.label },
        )
    }
}

@Composable
private fun PictureItem(spec: SettingSpec, values: Map<String, String>, onChange: (String, String) -> Unit) {
    val current = valueOf(spec, values)
    FoliaSettingBlock(title = spec.title, subtitle = spec.subtitle) {
        FoliaPictureChoice(
            options = spec.options,
            selected = spec.options.firstOrNull { it.value == current } ?: spec.options.first(),
            onSelect = { onChange(spec.id, it.value) },
            label = { it.label },
            columns = 4,
            modifier = Modifier.fillMaxWidth(),
            preview = { option ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(FoliaSpacing.xs)
                        .background(
                            color = swatchFor(option.value),
                            shape = RoundedCornerShape(FoliaRadius.sm),
                        ),
                )
            },
        )
    }
}

private fun swatchFor(value: String): Color = when (value) {
    "image", "card", "player", "lattice", "poster", "radio" -> Color(0xFF3F3F46)
    else -> Color(0xFF52525B)
}

private fun themeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "跟随系统"
    ThemeMode.DARK -> "午夜墨染"
    ThemeMode.LIGHT -> "日光素白"
}

/**
 * 上次崩溃（诊断）。
 *
 * 只做展示与清除：堆栈由 [CrashLog] 在进程崩溃时写好，用户截图即可。
 * 不在这里做"一键上报"——没有服务器，也不该擅自外传。
 */
@Composable
private fun CrashLogSection() {
    val context = LocalContext.current
    var text by remember { mutableStateOf(CrashLog.read(context)) }
    val colors = FoliaTheme.colors

    FoliaSettingsGroup(title = "诊断") {
        FoliaSettingBlock(
            title = "上次崩溃",
            subtitle = "记录最近一次未捕获异常的堆栈；遇到闪退请把这里的内容截图。",
        ) {
            val current = text
            if (current == null) {
                Text(
                    text = "没有崩溃记录。",
                    color = colors.textTertiary,
                    fontSize = FoliaType.hint,
                )
            } else {
                Text(
                    text = current.take(1800),
                    color = colors.textSecondary,
                    fontSize = FoliaType.tag,
                    lineHeight = FoliaType.tagLineHeight,
                )
                Spacer(Modifier.height(FoliaSpacing.xs))
                FoliaTextButton(
                    text = "清除记录",
                    onClick = {
                        CrashLog.clear(context)
                        text = null
                    },
                    color = colors.textSecondary,
                )
            }
        }
    }
}
