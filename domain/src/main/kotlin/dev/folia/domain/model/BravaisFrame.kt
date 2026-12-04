package dev.folia.domain.model

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 帧几何（bravaisFrame.computeBravaisFrame / seamPlan 的纯数据部分，契约 13 号 B10 修正）。
 *
 * sonnet 的墙是**两半**：缝（seam）开在一条块边界上，锚点左边的 slot 进左半世界层，
 * 右边的进右半世界层；缝在屏幕正中间（默认 `lineX = viewWidth / 2`），两半墙各让开半个开口。
 * 倾斜（tilt）绕「缝的右缘 + 视口半高」转，两半墙与缝一起转——是同一张纸。
 *
 * **缝骑在世界坐标上**（seamPlan：The split belongs to the world, it rides with the camera）：
 * 拖动墙时锚点不动、相机动，缝在屏幕上跟着移；靠近视口边缘时开口被挤窄，出屏即完全合拢，
 * 屏幕边上出现一枚竖直标签（点击在当前视口重新裂开）。
 *
 * 这里的单位一律是屏幕 dp（世界坐标 × scale 后的量）；调用方（Compose）乘 density 转 px。
 */

/** 视图中心（世界 dp）：真源是「缝基准线下的世界点」，屏幕 = 世界 × scale + 相机位移。 */
data class BravaisWorldPoint(val x: Float, val y: Float)

/**
 * 一帧要写到屏幕上的几何（纯计算）。
 * - [leftX] / [rightX]：两半墙世界层的 transform x（dp）；
 * - [layerY]：两半墙世界层的 transform y（dp，两半相同）；
 * - [seamScreenX]：缝中心的屏幕 x（dp，未收窄时的中线）；
 * - [seamLeft]：缝左缘的屏幕 x（dp）；
 * - [seamWidth]：**实际画出来的**开口宽度（dp，被视口边缘挤窄后的值；收起时为 0）；
 * - [tiltPivotX] / [tiltPivotY]：整层倾斜的 pivot（缝右缘 + 视口半高）；
 * - [contentOpacity]：缝内容的透明度（开口比排版宽度窄时淡出）；
 * - [collapsed]：本该张开却被挤到屏外、已合拢（边缘标签出现）；
 * - [collapsedSideLeft]：收起时缝在哪一侧（true = 左边）。
 */
data class BravaisFrame(
    val scale: Float,
    val leftX: Float,
    val rightX: Float,
    val layerY: Float,
    val seamScreenX: Float,
    val seamLeft: Float,
    val seamWidth: Float,
    val tiltPivotX: Float,
    val tiltPivotY: Float,
    val seamVisible: Boolean,
    val contentOpacity: Float = 1f,
    val collapsed: Boolean = false,
    val collapsedSideLeft: Boolean = false,
)

object BravaisFrameGeometry {
    /** 缝的中线相对块左缘的偏移（seamPlan.seamOffset = gap / 2）。 */
    private const val SEAM_OFFSET = BravaisMetrics.GAP / 2f

    /** 开口与视口边之间留的边距（seamPlan.SEAM_EDGE_MARGIN = 14 屏幕 px，约 5dp）。 */
    const val SEAM_EDGE_MARGIN = 5f

    /**
     * 离 [x] 最近的块边界（世界 dp），缝开在它上面（seamPlan.nearestSeamBoundaryX）：
     * `round((x + gap/2) / blockWidth) * blockWidth - gap/2`。
     */
    fun nearestSeamBoundaryX(x: Float): Float {
        val blockWidth = BravaisMetrics.blockWidth
        val index = ((x + SEAM_OFFSET) / blockWidth).roundToInt()
        return index * blockWidth - SEAM_OFFSET
    }

    /**
     * 计算一帧。锚点 [anchorX] 为 null 或开口 [openWidth] ≤ 0 时缝合拢：两半墙重合，缝不可见。
     *
     * [contentWidth] 是缝里内容按多少宽度排版（翻转不重排，所以不等于开口宽度）；只影响 [BravaisFrame.contentOpacity]。
     *
     * [cameraOpenWidth] 是**相机让位**用的开口宽度，独立于 [openWidth]：
     * 契约 18 号 §4.2 要求缝宽 0.36s、两半墙让位 0.42s 两条补间错开收尾，
     * 所以同一帧里可以让「缝已经开到 0.36s 的位置」而「墙还停在 0.42s 的稍慢位置」。
     * 不传时等于 [openWidth]（闭合补间共用一条时钟，向后兼容）。
     */
    fun compute(
        center: BravaisWorldPoint,
        anchorX: Float?,
        viewWidth: Float,
        viewHeight: Float,
        scale: Float,
        openWidth: Float,
        contentWidth: Float = openWidth,
        edge: Float = SEAM_EDGE_MARGIN,
        cameraOpenWidth: Float = openWidth,
    ): BravaisFrame {
        val lineX = viewWidth / 2f
        val cameraX = lineX - center.x * scale
        val cameraY = viewHeight / 2f - center.y * scale

        if (anchorX == null || (openWidth <= 0f && cameraOpenWidth <= 0f)) {
            return BravaisFrame(
                scale = scale,
                leftX = cameraX,
                rightX = cameraX,
                layerY = cameraY,
                seamScreenX = lineX,
                seamLeft = lineX,
                seamWidth = 0f,
                tiltPivotX = lineX,
                tiltPivotY = viewHeight / 2f,
                seamVisible = false,
                contentOpacity = 0f,
            )
        }

        // 缝的屏幕中心：lineX + (锚点 − 视图中心) × scale；锚点 = 视图中心时严格居中。
        val seamScreenX = lineX + (anchorX - center.x) * scale
        // seamPlan.geometryOnAxis：靠近视口边缘时开口被挤窄，出屏时归零（collapsed）。
        val room = min(seamScreenX, viewWidth - seamScreenX) - edge
        val width = max(0f, min(openWidth, room * 2f))
        // 相机让位分量单独钳一次：它与 [width] 只差补间进度，不允许越过视口边界。
        val cameraWidth = max(0f, min(cameraOpenWidth, room * 2f))
        val collapsed = openWidth > 1f && width < 2f
        val sideLeft = seamScreenX < lineX
        // contentOpacity：原型的 (开口 / 排版宽度 − .35) / .65，开到三成五以下就看不见。
        val opacity = ((width / max(contentWidth, 1f) - 0.35f) / 0.65f).coerceIn(0f, 1f)

        // 两半墙各让开半个**实际**开口 + 半个 gap（getSeamSplitOffsets 的 pad）；收起时两半正好贴合。
        // 让位用 [cameraWidth]（0.42s 时钟），缝宽用 [width]（0.36s 时钟），两条补间各走各的。
        val cameraPad = (BravaisMetrics.GAP / 2f) * scale * min(1f, cameraWidth / 16f)
        return BravaisFrame(
            scale = scale,
            leftX = cameraX - cameraWidth / 2f - cameraPad,
            rightX = cameraX + cameraWidth / 2f + cameraPad,
            layerY = cameraY,
            seamScreenX = seamScreenX,
            seamLeft = seamScreenX - width / 2f,
            seamWidth = width,
            tiltPivotX = seamScreenX + width / 2f,
            tiltPivotY = viewHeight / 2f,
            seamVisible = width >= 1f,
            contentOpacity = opacity,
            collapsed = collapsed,
            collapsedSideLeft = sideLeft,
        )
    }

    /**
     * 一个世界 slot 属于左半还是右半（BravaisWall 的分半）：slot 左缘在锚点左侧归左。
     * 锚点为 null（缝合拢）时全部归右——那时两半墙 transform 相同，无所谓。
     */
    fun isLeftHalf(slotX: Float, anchorX: Float?): Boolean = anchorX != null && slotX < anchorX
}
