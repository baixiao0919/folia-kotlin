package dev.folia.player.ui.insets

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * 避让三态的 Compose Modifier 扩展（契约 22 号 §3.2）。
 *
 * sonnet 用 `data-folia-safe-top="shift|pad|nudge"` 三种标记：
 *  - `shift`（margin，元素自身有内边距 / 绝对定位浮层）→ [safePadding]（叠加到已有 padding）
 *  - `pad`（padding，元素自身无内边距）→ [safePadding]（同义，由调用方按需选择）
 *  - `nudge`（相对 top，居中内容整份位移）→ [safeOffset]
 *
 * 只读 [LocalPhoneInsets]，bypass 时四值为 0，天然等于不避让。
 */
@Composable
fun Modifier.safePadding(
    top: Boolean = false,
    right: Boolean = false,
    bottom: Boolean = false,
    left: Boolean = false,
): Modifier {
    val insets = LocalPhoneInsets.current
    val density = LocalDensity.current
    return with(density) {
        padding(
            start = if (left) insets.left.toDp() else 0.dp,
            top = if (top) insets.top.toDp() else 0.dp,
            end = if (right) insets.right.toDp() else 0.dp,
            bottom = if (bottom) insets.bottom.toDp() else 0.dp,
        )
    }
}

/** `nudge`：居中内容整份位移。 */
@Composable
fun Modifier.safeOffset(
    byTop: Boolean = false,
    byBottom: Boolean = false,
): Modifier {
    val insets = LocalPhoneInsets.current
    val density = LocalDensity.current
    val y = with(density) {
        (if (byTop) insets.top.toDp() else 0.dp) - (if (byBottom) insets.bottom.toDp() else 0.dp)
    }
    return offset(y = y)
}
