package dev.folia.player.ui.feature.playerpanel

import androidx.compose.ui.unit.dp
import dev.folia.domain.playerpanel.PanelGeometry
import dev.folia.domain.playerpanel.PanelLayout

/**
 * 面板外壳几何的 Compose 视图（契约 20 号 §二）。
 * 数值真源在 `domain/PanelGeometry`，这里只做 dp 包装，禁止再写一遍数字。
 */
object PanelMetrics {
    val HandRoom = PanelGeometry.HAND_ROOM.dp
    val ShortHandRoom = PanelGeometry.SHORT_HAND_ROOM.dp
    val BareGap = PanelGeometry.BARE_GAP.dp
    val TopMargin = PanelGeometry.TOP_MARGIN.dp
    val ShortTopMargin = PanelGeometry.SHORT_TOP_MARGIN.dp
    val Surface = PanelGeometry.SURFACE.dp
    val WideSurface = PanelGeometry.WIDE_SURFACE.dp
    val RailWidth = PanelGeometry.RAIL_WIDTH.dp
    val RailMinHeight = PanelGeometry.RAIL_MIN_HEIGHT.dp
    val Padding = PanelGeometry.PADDING.dp
    val DockHeight = PanelGeometry.DOCK_HEIGHT.dp
    val DockGap = PanelGeometry.DOCK_GAP.dp
    val BodyGap = PanelGeometry.BODY_GAP.dp
    val BodyLine = PanelGeometry.BODY_LINE.dp
    val BodyUnder = PanelGeometry.BODY_UNDER.dp
    val BottomLift = PanelGeometry.BOTTOM_LIFT.dp
    val Corner = PanelGeometry.CORNER.dp

    /** 面板底边到屏幕底的距离：手柄净空 + 基线抬升（手柄与面板同源）。 */
    fun bottomInset(layout: PanelLayout): androidx.compose.ui.unit.Dp =
        ((if (layout.hasHandle) layout.handleRoom else layout.bareGap) + PanelGeometry.BOTTOM_LIFT).dp
}
