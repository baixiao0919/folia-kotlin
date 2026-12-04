package dev.folia.player.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import dev.folia.domain.model.FoliaTheme as DomainFoliaTheme
import dev.folia.domain.model.ThemeColorMath
import dev.folia.domain.model.ThemeMode

/** 运行时颜色 Token 注入点：UI 只读 `FoliaTheme.colors.*`，不直接构造颜色。 */
val LocalFoliaColors = staticCompositionLocalOf { FoliaColors.from(DomainFoliaTheme.MIDNIGHT) }

/** 供 Composable 内便捷读取（等价于 LocalFoliaColors.current）。 */
object FoliaTheme {
    val colors: FoliaColors
        @Composable
        @ReadOnlyComposable
        get() = LocalFoliaColors.current
}

/** 按模式解析出实际生效的主题数据。SYSTEM 时跟系统深浅。 */
@Composable
fun resolveTheme(mode: ThemeMode): DomainFoliaTheme {
    val systemDark = isSystemInDarkTheme()
    val dark = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    return if (dark) DomainFoliaTheme.MIDNIGHT else DomainFoliaTheme.DAYLIGHT
}

/**
 * 把 domain 主题投影成 Material3 色方案——只服务 Material3 内置组件（Slider / TextField / Dialog）。
 * 我们自己的组件一律读 [FoliaTheme.colors]，不读 MaterialTheme.colorScheme，避免两套语义打架。
 */
private fun schemeFor(theme: DomainFoliaTheme): ColorScheme {
    val primary = Color(theme.primary)
    val accent = Color(theme.accent)
    val outline = Color(theme.outline)
    val surface = Color(theme.surface)
    val variant = Color(theme.surfaceVariant)
    val onAccent = FoliaColors.from(theme).onAccent
    val base = if (theme.isDark) darkColorScheme(primary = accent) else lightColorScheme(primary = accent)
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        secondary = Color(theme.secondary),
        onSecondary = primary,
        background = Color(theme.background),
        onBackground = primary,
        surface = surface,
        onSurface = primary,
        surfaceVariant = variant,
        onSurfaceVariant = primary.copy(alpha = 0.6f),
        outline = outline,
        outlineVariant = outline,
    )
}

/**
 * Folia 主题外壳：提供 FoliaColors + MaterialTheme。
 *
 * [accentHex] 是「按歌曲自动切换主题」生成的强调色（`#RRGGBB`）。它只覆盖本帧的 accent，
 * 不影响持久化的主题模式；null 时原样使用内置主题。
 */
@Composable
fun FoliaThemeRoot(mode: ThemeMode, accentHex: String? = null, content: @Composable () -> Unit) {
    val base = resolveTheme(mode)
    val theme = androidx.compose.runtime.remember(base, accentHex) {
        if (accentHex == null) {
            base
        } else {
            runCatching {
                val rgb = ThemeColorMath.parse(accentHex)
                base.copy(accent = 0xFF000000L or (rgb.toLong() and 0xFFFFFFL))
            }.getOrDefault(base)
        }
    }
    val colors = FoliaColors.from(theme)
    androidx.compose.runtime.CompositionLocalProvider(LocalFoliaColors provides colors) {
        MaterialTheme(colorScheme = schemeFor(theme), content = content)
    }
}
