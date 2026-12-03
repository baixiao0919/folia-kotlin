package dev.folia.player.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import dev.folia.domain.model.FoliaTheme
import kotlin.math.pow

/**
 * 颜色 Token 单一真源（对应设计文档 06 号 §1–2）。
 *
 * 分两类：
 *  1. 主题色：随 [FoliaTheme]（用户可换）变化，来自 baseThemes.ts；
 *  2. 固定语义色：设置窗口表面与状态色，只随「深/浅」变化，来自 settings/kit/kitTheme.ts。
 *
 * 所有 `primary` 派生的淡色都按原版 `color-mix(in srgb, var(--text-primary) X%, transparent)`
 * 用 [Color.copy] 的 alpha 表达，不写死成固定灰——换主题时自动跟随。
 */
@Immutable
data class FoliaColors(
    // ---- 主题色 ----
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val primary: Color,
    val onSurface: Color,
    val accent: Color,
    val secondary: Color,
    val outline: Color,
    val onAccent: Color,

    // ---- 固定语义色（设置窗口表面，随深浅变化）----
    val window: Color,
    val side: Color,
    val card: Color,
    val menu: Color,
    val raise: Color,
    val knob: Color,
    val preview: Color,
    val ok: Color,
    val warn: Color,
    val error: Color,

    // ---- primary 派生层级（alpha 等价 color-mix）----
    val textSecondary: Color,
    val textTertiary: Color,
    val line: Color,
    val line2: Color,
    val fill: Color,
    val fill2: Color,
    val track: Color,

    // ---- 固定占位色（不随主题，PC 无 dark 分支的固定 zinc-800/20）----
    val coverPlaceholder: Color,

    /** 当前主题是否深色（PC isDark；页签胶囊等亮暗分支用）。 */
    val isDark: Boolean,
) {
    companion object {
        fun from(theme: FoliaTheme): FoliaColors {
            val primary = Color(theme.primary)
            val accent = Color(theme.accent)
            val settings = settingsSurfaces(theme.isDark)
            return FoliaColors(
                background = Color(theme.background),
                surface = Color(theme.surface),
                surfaceVariant = Color(theme.surfaceVariant),
                primary = primary,
                onSurface = Color(theme.onSurface),
                accent = accent,
                secondary = Color(theme.secondary),
                outline = Color(theme.outline),
                onAccent = onAccentColor(accent),
                window = settings.window,
                side = settings.side,
                card = settings.card,
                menu = settings.menu,
                raise = settings.raise,
                knob = settings.knob,
                preview = settings.preview,
                ok = settings.ok,
                warn = settings.warn,
                error = settings.error,
                textSecondary = primary.copy(alpha = 0.62f),
                textTertiary = primary.copy(alpha = 0.42f),
                line = primary.copy(alpha = 0.08f),
                line2 = primary.copy(alpha = 0.16f),
                fill = primary.copy(alpha = 0.07f),
                fill2 = primary.copy(alpha = 0.12f),
                track = primary.copy(alpha = 0.17f),
                // Grid3DSlider 无封面占位底 bg-zinc-800/20（#27272A，固定色，亮暗一致）
                coverPlaceholder = Color(0xFF27272A).copy(alpha = 0.2f),
                isDark = theme.isDark,
            )
        }

        /**
         * 强调色上该用深字还是白字：取对比度更高的一方。
         * 对应 kitTheme.ts 的 [onAccentColor] / getContrastRatio。
         */
        private fun onAccentColor(accent: Color): Color {
            val dark = Color(0xFF17171A)
            val light = Color(0xFFFFFFFF)
            return if (contrastRatio(dark, accent) >= contrastRatio(light, accent)) dark else light
        }

        private fun contrastRatio(a: Color, b: Color): Float {
            val la = relativeLuminance(a)
            val lb = relativeLuminance(b)
            val lighter = maxOf(la, lb)
            val darker = minOf(la, lb)
            return (lighter + 0.05f) / (darker + 0.05f)
        }

        private fun relativeLuminance(color: Color): Float {
            val linear = listOf(color.red, color.green, color.blue).map { channel ->
                if (channel <= 0.04045f) {
                    channel / 12.92f
                } else {
                    ((channel + 0.055f) / 1.055f).pow(2.4f)
                }
            }
            return 0.2126f * linear[0] + 0.7152f * linear[1] + 0.0722f * linear[2]
        }

        private data class SettingsSurfaces(
            val window: Color,
            val side: Color,
            val card: Color,
            val menu: Color,
            val raise: Color,
            val knob: Color,
            val preview: Color,
            val ok: Color,
            val warn: Color,
            val error: Color,
        )

        private fun settingsSurfaces(isDark: Boolean): SettingsSurfaces = if (isDark) {
            SettingsSurfaces(
                window = Color(0xFF1A1A1D),
                side = Color(0xFF141416),
                card = Color(0xFF232327),
                menu = Color(0xFF2B2B30),
                raise = Color(0xFF45454C),
                knob = Color(0xFFECECEE),
                preview = Color(0xFF151517),
                ok = Color(0xFF56C98D),
                warn = Color(0xFFE3A949),
                error = Color(0xFFEF6F6F),
            )
        } else {
            SettingsSurfaces(
                window = Color(0xFFF3F3F4),
                side = Color(0xFFE9E9EB),
                card = Color(0xFFFFFFFF),
                menu = Color(0xFFFFFFFF),
                raise = Color(0xFFFFFFFF),
                knob = Color(0xFFFFFFFF),
                preview = Color(0xFFECECEF),
                ok = Color(0xFF1E9A5C),
                warn = Color(0xFFB97A10),
                error = Color(0xFFD04444),
            )
        }
    }
}
