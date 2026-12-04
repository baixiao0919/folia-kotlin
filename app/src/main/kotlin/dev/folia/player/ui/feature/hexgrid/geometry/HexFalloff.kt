package dev.folia.player.ui.feature.hexgrid.geometry

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 卡片衰减帧计算（契约 10 号 §4）——**纯 Kotlin，禁止任何 Compose / Android 依赖**。
 *
 * 默认值 / 可调边界（§4.1 的出厂衰减）放在 `ui/theme/FoliaHexGrid.kt`，
 * 由视图层组装进 [HexFrameOptions]，本文件只做计算逻辑。
 */

/** 一张卡在当前相机位移下的渲染帧（§4.2 输出）。 */
data class HexCardFrame(
    /** 卡片中心相对视口中心的偏移（px）。 */
    val centerX: Float,
    val centerY: Float,
    /** 距视口中心距离（px）。 */
    val distance: Float,
    val scale: Float,
    val opacity: Float,
    /** 中心 50 → 远端 1（round(50 − 49·progress)）。 */
    val zIndex: Int,
    /** 队列按钮渐隐（§4.2 --queue-opacity）。 */
    val queueOpacity: Float,
    /** 播放按钮渐显（§4.2 --play-opacity）。 */
    val playOpacity: Float,
    /** 播放按钮缩放 1.0 → 0.8。 */
    val playScale: Float,
    /** 可见性 = inRadius && inViewport（两条同时成立）。 */
    val visible: Boolean,
)

/** 帧计算入参（视图层由 Token + 布局派生组装；纯数值）。 */
data class HexFrameOptions(
    /** maxDistance：超出即衰减到底（取 max(...,1) 防除零）。 */
    val maxDistance: Float,
    val clipRadius: Float,
    /** 视口半宽 / 半高（px）。 */
    val viewportHalfWidth: Float,
    val viewportHalfHeight: Float,
    /** 卡片半宽 / 半高（px）。 */
    val cardHalfWidth: Float,
    val cardHalfHeight: Float,
    /** 96px 可见性缓冲。 */
    val visibilityBuffer: Float,
    /** 1.1 视口中心缩放。 */
    val centerScale: Float,
    val minScale: Float,
    val minOpacity: Float,
    val lodStart: Float,
    val lodEnd: Float,
    /** 40px 播放钮渐显半径。 */
    val playRevealRadius: Float,
    /** 0.8 播放钮最远缩放。 */
    val playMinScale: Float,
    /** z 序：中心值与每单位 progress 的衰减量（50 / 49）。 */
    val zCenter: Float,
    val zFalloff: Float,
)

/**
 * computeHexCardFrame（契约 §4.2 逐条对应）。
 *
 * [dragX]/[dragY] 是相机位移；卡片中心相对视口中心 = (baseX + dragX, baseY + dragY)。
 */
fun computeHexCardFrame(
    coord: HexGridCoord,
    dragX: Float,
    dragY: Float,
    options: HexFrameOptions,
): HexCardFrame {
    val centerX = coord.baseX + dragX
    val centerY = coord.baseY + dragY
    val distance = sqrt(centerX * centerX + centerY * centerY)
    val progress = (distance / maxOf(options.maxDistance, 1f)).coerceIn(0f, 1f)

    // 可见性（§4.2）：半径内 + 视口矩形（含卡片半径与 96px 缓冲）内。
    val inRadius = distance <= options.clipRadius
    val inViewport = abs(centerX) <= options.viewportHalfWidth + options.cardHalfWidth + options.visibilityBuffer &&
        abs(centerY) <= options.viewportHalfHeight + options.cardHalfHeight + options.visibilityBuffer
    val visible = inRadius && inViewport

    val scale = options.centerScale - (options.centerScale - options.minScale) * progress
    val opacity = if (visible) 1f - (1f - options.minOpacity) * progress else 0f
    val zIndex = (options.zCenter - options.zFalloff * progress).roundToInt()

    // 队列按钮渐隐：lodStart 内全显，lodStart..lodEnd 线性到 0。
    val queueOpacity = when {
        distance < options.lodStart -> 1f
        options.lodEnd <= options.lodStart || distance > options.lodEnd -> 0f
        else -> 1f - (distance - options.lodStart) / (options.lodEnd - options.lodStart)
    }

    // 播放按钮渐显：distance < 40 才出现，1.0 → 0.8。
    val playOpacity: Float
    val playScale: Float
    if (distance < options.playRevealRadius) {
        val playProgress = distance / options.playRevealRadius
        playOpacity = 1f - playProgress
        playScale = 1f - 0.2f * playProgress
    } else {
        playOpacity = 0f
        playScale = options.playMinScale
    }

    return HexCardFrame(
        centerX = centerX,
        centerY = centerY,
        distance = distance,
        scale = scale,
        opacity = opacity,
        zIndex = zIndex,
        queueOpacity = queueOpacity,
        playOpacity = playOpacity,
        playScale = playScale,
        visible = visible,
    )
}
