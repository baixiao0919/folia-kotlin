package dev.folia.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 契约 12 号 §2：bravais 墙展开聚焦卡时的块内重排（blockReflows / getBlockReflow）。
 *
 * 数据层的精确覆盖与镜像已由生成脚本离线校验；这里从公开 API 再验一遍，防止改动 BravaisWall 后走样。
 */
class BravaisReflowTest {

    /** 4 套模板 × 若干采样块（含负数坐标，覆盖四个模板取向）。 */
    private val sampleBlocks: List<Pair<Int, Int>> = listOf(
        0 to 0, 1 to 0, 2 to 0, 3 to 0,
        -1 to 0, -1 to -1, 5 to -3, -4 to 7,
    )

    private fun reflect(rect: BravaisSlotRect, reflection: Int): BravaisSlotRect = when (reflection) {
        0 -> rect
        1 -> BravaisSlotRect(BravaisMetrics.BLOCK_COLS - rect.x - rect.cols, rect.y, rect.cols, rect.rows)
        2 -> BravaisSlotRect(rect.x, BravaisMetrics.BLOCK_ROWS - rect.y - rect.rows, rect.cols, rect.rows)
        else -> BravaisSlotRect(
            BravaisMetrics.BLOCK_COLS - rect.x - rect.cols,
            BravaisMetrics.BLOCK_ROWS - rect.y - rect.rows,
            rect.cols,
            rect.rows,
        )
    }

    /** 找到第一个朝向恰为 [orientation] 的块坐标（扫描范围足以覆盖 16 种朝向）。 */
    private fun coordsForOrientation(orientation: Int): Pair<Int, Int> {
        for (row in -8..8) {
            for (column in -8..8) {
                if (BravaisWall.orientation(column, row) == orientation) return column to row
            }
        }
        error("找不到朝向 $orientation 的块坐标")
    }

    /** 断言这 12 个矩形面积和 = 96、两两不重叠、完全覆盖 12×8。 */
    private fun assertExactCover(rects: List<BravaisSlotRect>, label: String) {
        assertEquals("$label: slot 数", BravaisMetrics.SLOTS_PER_BLOCK, rects.size)
        var area = 0
        val grid = Array(BravaisMetrics.BLOCK_ROWS) { BooleanArray(BravaisMetrics.BLOCK_COLS) }
        for (rect in rects) {
            area += rect.cols * rect.rows
            for (yy in rect.y until rect.y + rect.rows) {
                for (xx in rect.x until rect.x + rect.cols) {
                    val inBounds = xx in 0 until BravaisMetrics.BLOCK_COLS && yy in 0 until BravaisMetrics.BLOCK_ROWS
                    assertTrue("$label: 越界 ($xx,$yy) rect=$rect", inBounds)
                    assertFalse("$label: 重叠 ($xx,$yy) rect=$rect", grid[yy][xx])
                    grid[yy][xx] = true
                }
            }
        }
        assertEquals("$label: 面积和", BravaisMetrics.BLOCK_COLS * BravaisMetrics.BLOCK_ROWS, area)
        for (yy in 0 until BravaisMetrics.BLOCK_ROWS) {
            for (xx in 0 until BravaisMetrics.BLOCK_COLS) {
                assertTrue("$label: 空格 ($xx,$yy)", grid[yy][xx])
            }
        }
    }

    private fun contains(outer: BravaisSlotRect, inner: BravaisSlotRect): Boolean =
        outer.x <= inner.x && outer.y <= inner.y &&
            outer.x + outer.cols >= inner.x + inner.cols &&
            outer.y + outer.rows >= inner.y + inner.rows

    @Test
    fun everyExpandedSlotReCoversBlock() {
        for ((column, row) in sampleBlocks) {
            for (expandedSlot in 0 until BravaisMetrics.SLOTS_PER_BLOCK) {
                val rects = BravaisReflow.reflow(column, row, expandedSlot)
                assertNotNull("block=($column,$row) slot=$expandedSlot 不应为 null", rects)
                assertExactCover(rects!!, "block=($column,$row) expanded=$expandedSlot")
            }
        }
    }

    @Test
    fun expandedCardIsSixBySixAndContainsOriginalSlot() {
        for (orientation in 0 until BravaisMetrics.ORIENTATION_COUNT) {
            val (column, row) = coordsForOrientation(orientation)
            val slots = BravaisWall.template(column, row)
            for (expandedSlot in 0 until BravaisMetrics.SLOTS_PER_BLOCK) {
                val expanded = BravaisReflow.expandedRect(column, row, expandedSlot)
                assertNotNull(expanded)
                assertEquals("朝向 $orientation 展开卡宽", BravaisReflow.EXPANDED_SPAN, expanded!!.cols)
                assertEquals("朝向 $orientation 展开卡高", BravaisReflow.EXPANDED_SPAN, expanded.rows)
                // 数据不保证展开卡与原槽位左上角重合（求解器会在块内挪动 6×6 的位置），
                // 但展开卡必须完整覆盖原槽位矩形——卡片身份因此保持不变。
                assertTrue(
                    "朝向 $orientation slot=$expandedSlot 展开卡应覆盖原槽位 $expanded vs ${slots[expandedSlot]}",
                    contains(expanded, slots[expandedSlot]),
                )
            }
        }
    }

    @Test
    fun expandedCardAnchorsToSlotCornerWhenUnmirrored() {
        for (template in 0 until 4) {
            val (column, row) = coordsForOrientation(template * 4) // 镜像 = 0
            val slots = BravaisWall.template(column, row)
            for (expandedSlot in 0 until BravaisMetrics.SLOTS_PER_BLOCK) {
                val expanded = BravaisReflow.expandedRect(column, row, expandedSlot)!!
                val slot = slots[expandedSlot]
                val expectedX = minOf(slot.x, BravaisMetrics.BLOCK_COLS - BravaisReflow.EXPANDED_SPAN)
                val expectedY = minOf(slot.y, BravaisMetrics.BLOCK_ROWS - BravaisReflow.EXPANDED_SPAN)
                assertEquals("模板 $template slot=$expandedSlot 展开卡左上 x", expectedX, expanded.x)
                assertEquals("模板 $template slot=$expandedSlot 展开卡左上 y", expectedY, expanded.y)
            }
        }
    }

    @Test
    fun outOfRangeExpandedSlotReturnsNull() {
        assertNull(BravaisReflow.reflow(0, 0, 12))
        assertNull(BravaisReflow.reflow(0, 0, -1))
        assertNull(BravaisReflow.expandedRect(0, 0, BravaisMetrics.SLOTS_PER_BLOCK))
        assertNull(BravaisReflow.expandedRect(0, 0, -1))
    }

    @Test
    fun reflectionMatchesWallTemplate() {
        for (template in 0 until 4) {
            val (baseColumn, baseRow) = coordsForOrientation(template * 4) // 镜像 = 0
            val baseSlots = BravaisWall.template(baseColumn, baseRow)
            for (reflection in 1 until 4) {
                val (column, row) = coordsForOrientation(template * 4 + reflection)
                assertEquals("模板 $template 镜像 $reflection 朝向", template * 4 + reflection, BravaisWall.orientation(column, row))
                // 墙模板：镜像后的槽位 = 原槽位的镜像。
                val mirroredSlots = BravaisWall.template(column, row)
                for (slot in 0 until BravaisMetrics.SLOTS_PER_BLOCK) {
                    assertEquals(
                        "模板 $template 镜像 $reflection slot=$slot 墙模板镜像不一致",
                        reflect(baseSlots[slot], reflection),
                        mirroredSlots[slot],
                    )
                }
                // 重排表：同样按相同镜像生成，槽位下标保持不变（卡片身份不变）。
                for (expandedSlot in 0 until BravaisMetrics.SLOTS_PER_BLOCK) {
                    val base = BravaisReflow.reflow(baseColumn, baseRow, expandedSlot)!!
                    val mirrored = BravaisReflow.reflow(column, row, expandedSlot)!!
                    for (slot in 0 until BravaisMetrics.SLOTS_PER_BLOCK) {
                        assertEquals(
                            "模板 $template 镜像 $reflection expanded=$expandedSlot slot=$slot 重排镜像不一致",
                            reflect(base[slot], reflection),
                            mirrored[slot],
                        )
                    }
                    // 展开卡在镜像后仍与墙模板对应槽位覆盖关系一致。
                    assertTrue(
                        "模板 $template 镜像 $reflection expanded=$expandedSlot 展开卡应覆盖对应槽位",
                        contains(mirrored[expandedSlot], mirroredSlots[expandedSlot]),
                    )
                }
            }
        }
    }

    @Test
    fun reflowIsStableAcrossCalls() {
        val first = BravaisReflow.reflow(2, 1, 5)
        val second = BravaisReflow.reflow(2, 1, 5)
        val third = BravaisReflow.reflow(2, 1, 5)
        assertNotNull(first)
        assertEquals(first, second)
        assertEquals(second, third)
        // 展开卡与 reflow 中同下标的矩形一致。
        assertEquals(first!![5], BravaisReflow.expandedRect(2, 1, 5))
    }

    @Test
    fun allOrientationsAreReachable() {
        val seen = mutableSetOf<Int>()
        for (row in -8..8) {
            for (column in -8..8) {
                seen.add(BravaisWall.orientation(column, row))
            }
        }
        assertEquals(BravaisMetrics.ORIENTATION_COUNT, seen.size)
    }
}
