package dev.folia.player.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import dev.folia.domain.model.FoliaTheme
import dev.folia.domain.model.ThemeMode

/**
 * 把 domain 的主题数据投影成 Material3 色方案——UI 层不含任何主题决策。
 * 深浅各一套，颜色全部来自 FoliaTheme 单一真源。
 */
private fun schemeFor(theme: FoliaTheme): ColorScheme {
    val primary = Color(theme.primary)
    val onSurface = Color(theme.onSurface)
    val accent = Color(theme.accent)
    val outline = Color(theme.outline)
    val surface = Color(theme.surface)
    val variant = Color(theme.surfaceVariant)
    val base = if (theme.isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = variant,
            onSecondary = primary,
            background = Color(theme.background),
            onBackground = primary,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = variant,
            onSurfaceVariant = primary.copy(alpha = 0.6f),
            outline = outline,
            outlineVariant = outline,
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = variant,
            onSecondary = primary,
            background = Color(theme.background),
            onBackground = primary,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = variant,
            onSurfaceVariant = primary.copy(alpha = 0.6f),
            outline = outline,
            outlineVariant = outline,
        )
    }
    return base
}

/** 按模式解析出实际生效的主题数据。SYSTEM 时跟系统深浅。 */
@Composable
fun resolveTheme(mode: ThemeMode): FoliaTheme {
    val systemDark = isSystemInDarkTheme()
    val dark = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    return if (dark) FoliaTheme.MIDNIGHT else FoliaTheme.DAYLIGHT
}

/** Folia 主题外壳：整个 App 的颜色都由它提供。 */
@Composable
fun FoliaThemeRoot(mode: ThemeMode, content: @Composable () -> Unit) {
    val theme = resolveTheme(mode)
    MaterialTheme(colorScheme = schemeFor(theme), content = content)
}
