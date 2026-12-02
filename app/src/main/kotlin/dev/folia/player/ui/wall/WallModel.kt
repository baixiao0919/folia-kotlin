package dev.folia.player.ui.wall

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect

/**
 * 墙上的一张海报。
 *
 * 墙只是一层投影：条目从哪来、点了会怎样都由上层决定，这里不持有任何业务状态。
 */
internal data class WallItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val hue: Int,
    val isCurrent: Boolean = false,
    val isSpecial: Boolean = false,
)

/** 被点中的槽位。 */
internal data class SlotHit(
    val column: Int,
    val row: Int,
    val slotIndex: Int,
    val item: WallItem,
    /** 命中时的屏幕矩形，供浮层定位。 */
    val screen: Rect,
)

/**
 * 相机状态。放在外层持有，是因为缝栏要跟墙一起走：缝的屏幕位置由同一份 camera 算出来，
 * 否则要么缝压在卡片上，要么墙动了缝不动——这正是之前几版错位的原因。
 *
 * `screen = camera + world * scale`。
 */
internal class WallCameraState {
    var x by mutableFloatStateOf(Float.NaN)
    var y by mutableFloatStateOf(Float.NaN)
    var scale by mutableFloatStateOf(0.44f)

    /** 缝的锚点世界坐标（一块块的左边界），固定不动，相机平移时缝跟着走。 */
    var anchorX by mutableFloatStateOf(0f)

    val isReady: Boolean get() = !x.isNaN() && !y.isNaN()

    fun ensureInit(viewW: Float, viewH: Float, scaleBase: Float, metrics: WallMetrics) {
        if (isReady) return
        anchorX = WallGeometry.nearestSeamBoundaryX(0f, metrics)
        scale = scaleBase
        // 缝落在视口约 26% 处（上游首页窄缝的观感）。
        x = viewW * 0.26f - anchorX * scale
        y = viewH * 0.44f
    }

    fun seamScreenX(): Float = x + anchorX * scale
}
