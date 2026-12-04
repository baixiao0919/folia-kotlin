package dev.folia.player.ui.feature.hexgrid.geometry

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 布局断点与半径派生（契约 10 号 §3）——**纯 Kotlin，禁止任何 Compose / Android 依赖**。
 *
 * 四档断点表来自 `useGridViewLayout.ts`；半径派生常量
 * （clipRadius 追加 200px、renderBufferFactor 0.75、可见性缓冲 96px）
 * 放在 `ui/theme/FoliaHexGrid.kt`，由视图层传入。
 */

/** 四档断点卡片盒（§3.1，单位 CSS px；08 号规范 1 px = 1 dp）。 */
data class GridCardBox(
    val cardWidth: Float,
    val cardHeight: Float,
    val spacingX: Float,
    val spacingY: Float,
    val maxDistance: Float,
    val lodStart: Float,
    val lodEnd: Float,
)

/** 四档断点表（resolveGridViewCardBox，按视口宽选档）。 */
fun resolveGridViewCardBox(viewportWidth: Float): GridCardBox = when {
    viewportWidth < 768f -> GridCardBox(
        cardWidth = 180f, cardHeight = 280f, spacingX = 205f, spacingY = 270f,
        maxDistance = 420f, lodStart = 280f, lodEnd = 320f,
    )
    viewportWidth < 1440f -> GridCardBox(
        cardWidth = 220f, cardHeight = 330f, spacingX = 250f, spacingY = 320f,
        maxDistance = 500f, lodStart = 340f, lodEnd = 385f,
    )
    viewportWidth < 2000f -> GridCardBox(
        cardWidth = 250f, cardHeight = 375f, spacingX = 285f, spacingY = 365f,
        maxDistance = 580f, lodStart = 400f, lodEnd = 450f,
    )
    else -> GridCardBox(
        cardWidth = 280f, cardHeight = 420f, spacingX = 320f, spacingY = 410f,
        maxDistance = 660f, lodStart = 450f, lodEnd = 510f,
    )
}

/**
 * 方卡盒（§3.3）：side = round(√(w·h))；spacing 分别乘 side/w、side/h
 * （两个比例相乘 = 1，径向密度不变，maxDistance/lod 不需要调整）。
 */
fun squareGridCardBox(box: GridCardBox): GridCardBox {
    val side = sqrt(box.cardWidth * box.cardHeight).roundToInt().toFloat()
    val ratioX = side / box.cardWidth
    val ratioY = side / box.cardHeight
    return box.copy(
        cardWidth = side,
        cardHeight = side,
        spacingX = box.spacingX * ratioX,
        spacingY = box.spacingY * ratioY,
    )
}

/** 拖拽边界（§5.2 dragBounds）：相机位移 dragX/dragY 的合法区间。 */
data class DragBounds(
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
) {
    fun clampX(value: Float): Float = value.coerceIn(left, right)
    fun clampY(value: Float): Float = value.coerceIn(top, bottom)

    companion object {
        val Zero = DragBounds(0f, 0f, 0f, 0f)
    }
}

/** 布局全景（§3.2 半径派生结果 + 盒参数）。 */
data class HexWallLayout(
    val box: GridCardBox,
    /** √((W/2)² + (H/2)²)。 */
    val viewportRadius: Float,
    /** viewportRadius + cardRadius + clipRadiusExtra。 */
    val clipRadius: Float,
    /** clipRadius + max(Sx, Sy) × renderBufferFactor。 */
    val renderRadius: Float,
    /** ceil(renderRadius / min(Sx, Sy)) + 1。 */
    val renderRing: Int,
)

/** 半径派生（§3.2，顺序固定，后项依赖前项）。 */
fun deriveHexWallLayout(
    box: GridCardBox,
    containerWidth: Float,
    containerHeight: Float,
    /** Token：clipRadius 追加量（200px 防快速拖拽 pop-in）。 */
    clipRadiusExtra: Float,
    /** Token：renderRadius 缓冲系数（0.75）。 */
    renderBufferFactor: Float,
): HexWallLayout {
    val halfW = containerWidth / 2f
    val halfH = containerHeight / 2f
    val viewportRadius = sqrt(halfW * halfW + halfH * halfH)
    val cardRadius = sqrt(box.cardWidth * box.cardWidth + box.cardHeight * box.cardHeight) / 2f
    val clipRadius = viewportRadius + cardRadius + clipRadiusExtra
    val renderRadius = clipRadius + max(box.spacingX, box.spacingY) * renderBufferFactor
    val renderRing = (renderRadius / min(box.spacingX, box.spacingY)).toInt() + 1
    return HexWallLayout(box, viewportRadius, clipRadius, renderRadius, renderRing)
}

/**
 * 拖拽边界（§5.2）：遍历全部 baseX/baseY 求极值，
 * buffer = max(0, 容器半边长 − 2·spacing)；left = −maxX − bufferX，其余对称。
 */
fun computeDragBounds(
    coords: List<HexGridCoord>,
    containerWidth: Float,
    containerHeight: Float,
    box: GridCardBox,
): DragBounds {
    if (coords.isEmpty()) return DragBounds.Zero
    var minX = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (c in coords) {
        if (c.baseX < minX) minX = c.baseX
        if (c.baseX > maxX) maxX = c.baseX
        if (c.baseY < minY) minY = c.baseY
        if (c.baseY > maxY) maxY = c.baseY
    }
    val bufferX = max(0f, containerWidth / 2f - 2f * box.spacingX)
    val bufferY = max(0f, containerHeight / 2f - 2f * box.spacingY)
    return DragBounds(
        left = -maxX - bufferX,
        right = -minX + bufferX,
        top = -maxY - bufferY,
        bottom = -minY + bufferY,
    )
}
