package dev.folia.player.ui.insets

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import dev.folia.domain.device.AndroidLayout

/**
 * 安全区四值（单位 px），对应 sonnet `phoneInsets.ts`（契约 22 号 §3.1）。
 *
 * `isUnmeasured`：四项同时为 0 时视为「未派发」，不覆盖已存在的真值；
 * 一旦写过真值，后续全 0 也不再覆盖（避免转屏瞬间闪一下 0）。
 */
data class PhoneInsets(
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val left: Int = 0,
) {
    fun isAllZero(): Boolean = top == 0 && right == 0 && bottom == 0 && left == 0

    /** 逐项钳到 0..200。 */
    fun clamped(): PhoneInsets = PhoneInsets(
        top = AndroidLayout.clampInset(top),
        right = AndroidLayout.clampInset(right),
        bottom = AndroidLayout.clampInset(bottom),
        left = AndroidLayout.clampInset(left),
    )

    companion object {
        val Zero = PhoneInsets()
    }
}

val LocalPhoneInsets = staticCompositionLocalOf { PhoneInsets.Zero }
val LocalSafeAreaBypass = staticCompositionLocalOf { false }

/**
 * 从 `WindowInsets.statusBars / navigationBars / displayCutout` 直读并分发安全区。
 * `bypass = true`（平板 / 手机横屏）时四值归零；可视化层与控件用同一份口径。
 *
 * 真值读取直接放在组合体内，系统栏变化时 Compose 会自动重组；无需 sonnet 的 native 桥。
 */
@Composable
fun ProvidePhoneInsets(
    bypass: Boolean = false,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    var lastNonZero by remember { mutableStateOf(PhoneInsets.Zero) }

    val status = WindowInsets.statusBars
    val nav = WindowInsets.navigationBars
    val cutout = WindowInsets.displayCutout
    val measured = PhoneInsets(
        top = maxOf(status.getTop(density), cutout.getTop(density)),
        right = maxOf(status.getRight(density, layoutDirection), cutout.getRight(density, layoutDirection)),
        bottom = nav.getBottom(density),
        left = maxOf(status.getLeft(density, layoutDirection), cutout.getLeft(density, layoutDirection)),
    ).clamped()
    if (!measured.isAllZero()) lastNonZero = measured

    val effective = if (bypass) PhoneInsets.Zero else lastNonZero
    CompositionLocalProvider(
        LocalPhoneInsets provides effective,
        LocalSafeAreaBypass provides bypass,
        content = content,
    )
}
