package dev.folia.player.ui.feature.playerpanel

import androidx.compose.ui.graphics.Color
import dev.folia.player.ui.theme.FoliaPanelColors

/**
 * 面板材质（契约 20 号 §2.1）：暗 / 日光两套玻璃令牌。
 *
 * `glassAlpha` 独立给出，因为 Android 无 backdrop blur，需要靠不透明度补足可读性。
 */
data class PanelSkin(
    val glass: Color,
    val glassAlpha: Float,
    val edge: Color,
    val like: Color,
    val raise: Color,
) {
    /** 实际绘制用的玻璃底。 */
    val glassFill: Color get() = glass.copy(alpha = glassAlpha)
}

object PanelSkins {
    fun of(isDark: Boolean): PanelSkin = if (isDark) {
        PanelSkin(
            glass = FoliaPanelColors.glassDark,
            glassAlpha = FoliaPanelColors.GLASS_ALPHA_DARK,
            edge = FoliaPanelColors.edgeDark,
            like = FoliaPanelColors.likeDark,
            raise = FoliaPanelColors.raiseDark,
        )
    } else {
        PanelSkin(
            glass = FoliaPanelColors.glassLight,
            glassAlpha = FoliaPanelColors.GLASS_ALPHA_LIGHT,
            edge = FoliaPanelColors.edgeLight,
            like = FoliaPanelColors.likeLight,
            raise = FoliaPanelColors.edgeLight,
        )
    }
}
