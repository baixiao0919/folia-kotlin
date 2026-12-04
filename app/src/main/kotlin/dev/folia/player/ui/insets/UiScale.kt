package dev.folia.player.ui.insets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * 全局 UI 缩放档（契约 22 号 §2.2）：把 density 按 scale% 缩放，等价 sonnet 的
 * `--folia-ui-scale-normal = scale%`。100% 时不改变任何东西（平板默认就是 100）。
 *
 * 必须放在 [ProvidePhoneInsets] **内侧**：insets 是物理 px，要用真实 density 读取；
 * 缩放只影响 dp/sp 的视觉尺寸。
 */
@Composable
fun ProvideUiScale(scalePercent: Int, content: @Composable () -> Unit) {
    if (scalePercent == 100) {
        content()
        return
    }
    val base = LocalDensity.current
    val factor = scalePercent / 100f
    CompositionLocalProvider(
        LocalDensity provides Density(base.density * factor, base.fontScale),
        content = content,
    )
}
