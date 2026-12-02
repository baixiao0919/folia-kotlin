package dev.folia.player.ui.wall

import androidx.compose.ui.geometry.Rect

/**
 * 墙的纯几何。全部按上游 folia-sonnet 的定义搬过来：
 *
 * - 世界是无限延伸的块场，一块 12 列 x 8 行，格 128、缝 8（pitch 136）；
 * - 每块按自己的块坐标选模板（四套 + 四种镜像 = 16 种朝向），所以相邻块不会重复；
 * - 屏幕坐标 `screen = camera + world * scale`；
 * - 缝只开在块边界上，两半墙各让开半个开口，所以不会有卡片被切开或挤压。
 *
 * 这里不碰 Compose 的任何东西，只有数与矩形，便于单测。
 */
internal data class WallMetrics(
    val cellSize: Float = 128f,
    val gap: Float = 8f,
) {
    val pitch: Float get() = cellSize + gap
    val blockWidth: Float get() = WallTemplates.BLOCK_COLS * pitch
    val blockHeight: Float get() = WallTemplates.BLOCK_ROWS * pitch
}

internal object WallGeometry {

    /** 一块的模板（已施加镜像），12 个编码矩形。按块坐标缓存，最多 16 种。 */
    private val oriented = HashMap<Int, IntArray>()

    private fun mixBlockCoords(blockColumn: Int, blockRow: Int): Int {
        var value = (blockColumn * -1640531527) xor (blockRow * -1859775393)
        value = (value xor (value ushr 15)) * 73244475
        value = value xor (value ushr 12)
        return value and 0x7fffffff
    }

    /** 0..15：模板号 x 4 + 镜像号。 */
    fun orientation(column: Int, row: Int): Int {
        val count = WallTemplates.BASE.size
        val template = ((column + row * 2) % count + count) % count
        val reflection = mixBlockCoords(column, row) % 4
        return template * 4 + reflection
    }

    fun templateCodes(column: Int, row: Int): IntArray {
        val key = orientation(column, row)
        oriented[key]?.let { return it }
        val template = key / 4
        val reflection = key % 4
        val base = WallTemplates.BASE[template]
        val flipX = reflection == 1 || reflection == 3
        val flipY = reflection == 2 || reflection == 3
        val out = IntArray(base.size)
        for (i in base.indices) {
            val code = base[i]
            var x = WallTemplates.x(code)
            var y = WallTemplates.y(code)
            val cols = WallTemplates.cols(code)
            val rows = WallTemplates.rows(code)
            if (flipX) x = WallTemplates.BLOCK_COLS - x - cols
            if (flipY) y = WallTemplates.BLOCK_ROWS - y - rows
            out[i] = x or (y shl 4) or (cols shl 8) or (rows shl 12)
        }
        oriented[key] = out
        return out
    }

    /** 一个槽位的世界矩形（左上角与尺寸，未扣缝宽）。 */
    fun slotRect(column: Int, row: Int, slotIndex: Int, m: WallMetrics): Rect {
        val code = templateCodes(column, row)[slotIndex]
        val x = column * WallTemplates.BLOCK_COLS * m.pitch + WallTemplates.x(code) * m.pitch
        val y = row * WallTemplates.BLOCK_ROWS * m.pitch + WallTemplates.y(code) * m.pitch
        val w = WallTemplates.cols(code) * m.pitch - m.gap
        val h = WallTemplates.rows(code) * m.pitch - m.gap
        return Rect(x, y, x + w, y + h)
    }

    /** 某一块被展开时的 12 个矩形（下标仍是原来的槽位）。 */
    fun reflowRects(column: Int, row: Int, expandedSlot: Int, m: WallMetrics): List<Rect> {
        if (expandedSlot !in 0 until WallTemplates.SLOTS_PER_BLOCK) return emptyList()
        val key = orientation(column, row)
        val template = key / 4
        val reflection = key % 4
        val flipX = reflection == 1 || reflection == 3
        val flipY = reflection == 2 || reflection == 3
        val base = WallTemplates.REFLOW[template][expandedSlot]
        val originX = column * WallTemplates.BLOCK_COLS * m.pitch
        val originY = row * WallTemplates.BLOCK_ROWS * m.pitch
        return base.map { code ->
            var x = WallTemplates.x(code)
            var y = WallTemplates.y(code)
            val cols = WallTemplates.cols(code)
            val rows = WallTemplates.rows(code)
            if (flipX) x = WallTemplates.BLOCK_COLS - x - cols
            if (flipY) y = WallTemplates.BLOCK_ROWS - y - rows
            val left = originX + x * m.pitch
            val top = originY + y * m.pitch
            Rect(left, top, left + cols * m.pitch - m.gap, top + rows * m.pitch - m.gap)
        }
    }

    /** 离 x 最近的块边界世界坐标（缝开在它上面）。 */
    fun nearestSeamBoundaryX(x: Float, m: WallMetrics): Float {
        val span = m.blockWidth
        val offset = (span - m.blockWidth + m.gap) / 2f
        val index = Math.round((x + offset) / span)
        return index * span - offset
    }

    /**
     * 两半墙的屏幕位移。开口 width、缩放 scale：
     * 各自让开半个开口，再多让半个缝距（封顶 1），纸条与两侧海报之间就正好留一道缝。
     */
    fun splitOffsets(width: Float, scale: Float, m: WallMetrics): Pair<Float, Float> {
        val pad = (m.gap / 2f) * scale * minOf(1f, width / 16f)
        return Pair(-width / 2f - pad, width / 2f + pad)
    }

    /**
     * 缝在屏幕上的位置与开口。墙和缝栏都从这里取，两边的坐标永远不会对不上。
     * 开口贴到视口边时会被压窄（上游 getSeamGeometry 的 room 规则）。
     */
    fun seamLayout(
        cameraX: Float,
        anchorX: Float,
        scale: Float,
        openWidth: Float,
        viewWidth: Float,
        m: WallMetrics,
        edge: Float = 14f,
    ): SeamLayout {
        val center = cameraX + anchorX * scale
        val room = minOf(center, viewWidth - center) - edge
        val width = maxOf(0f, minOf(openWidth, room * 2f))
        val offsets = splitOffsets(width, scale, m)
        return SeamLayout(
            centerX = center,
            width = width,
            left = center - width / 2f,
            right = center + width / 2f,
            offsetLeft = offsets.first,
            offsetRight = offsets.second,
        )
    }
}

/** 缝的屏幕布局：中心位置、实际开口、左右边、两半墙的位移。 */
internal data class SeamLayout(
    val centerX: Float,
    val width: Float,
    val left: Float,
    val right: Float,
    val offsetLeft: Float,
    val offsetRight: Float,
)
