package dev.folia.domain.playerpanel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 契约 20 号 §3.1–3.4 / 17 号 §1：胶囊三形态、时长与 dock。 */
class CapsuleGeometryTest {

    @Test
    fun restHeightIsFiftySix() {
        assertEquals(56f, CapsuleGeometry.REST_HEIGHT)
        assertEquals(56f, CapsuleGeometry.contentHeight(CapsuleForm.REST, expandedHeight = 140f))
    }

    @Test
    fun quickAddsFiftyThree() {
        assertEquals(193f, CapsuleGeometry.contentHeight(CapsuleForm.QUICK, expandedHeight = 140f))
    }

    @Test
    fun expandedHeightIsRestPlusRows() {
        assertEquals(56f + 38f + 30f, CapsuleGeometry.expandedHeight(38f, 30f))
    }

    @Test
    fun tapTogglesBetweenRestAndExpanded() {
        assertEquals(CapsuleForm.EXPANDED, CapsuleMachinery.onTap(CapsuleForm.REST))
        assertEquals(CapsuleForm.REST, CapsuleMachinery.onTap(CapsuleForm.EXPANDED))
        assertEquals(CapsuleForm.REST, CapsuleMachinery.onTap(CapsuleForm.QUICK))
    }

    @Test
    fun collapseStepsDownOneLevel() {
        assertEquals(CapsuleForm.EXPANDED, CapsuleMachinery.onCollapse(CapsuleForm.QUICK))
        assertEquals(CapsuleForm.REST, CapsuleMachinery.onCollapse(CapsuleForm.EXPANDED))
        assertEquals(CapsuleForm.REST, CapsuleMachinery.onCollapse(CapsuleForm.REST))
    }

    @Test
    fun quickToggles() {
        assertEquals(CapsuleForm.QUICK, CapsuleMachinery.onToggleQuick(CapsuleForm.EXPANDED))
        assertEquals(CapsuleForm.EXPANDED, CapsuleMachinery.onToggleQuick(CapsuleForm.QUICK))
        // 收起态直接开快捷行 → 快捷行（先展开再长一行）
        assertEquals(CapsuleForm.QUICK, CapsuleMachinery.onToggleQuick(CapsuleForm.REST))
    }

    @Test
    fun durationFollowsOpenGrowClose() {
        assertEquals(420, CapsuleMachinery.durationMs(CapsuleForm.REST, CapsuleForm.EXPANDED))
        assertEquals(420, CapsuleMachinery.durationMs(CapsuleForm.REST, CapsuleForm.QUICK))
        assertEquals(340, CapsuleMachinery.durationMs(CapsuleForm.EXPANDED, CapsuleForm.QUICK))
        assertEquals(280, CapsuleMachinery.durationMs(CapsuleForm.EXPANDED, CapsuleForm.REST))
        assertEquals(280, CapsuleMachinery.durationMs(CapsuleForm.QUICK, CapsuleForm.REST))
    }

    @Test
    fun quickOnlyShowsQuickRow() {
        assertFalse(CapsuleMachinery.showsQuick(CapsuleForm.EXPANDED))
        assertTrue(CapsuleMachinery.showsQuick(CapsuleForm.QUICK))
        assertFalse(CapsuleMachinery.showsHeader(CapsuleForm.REST))
    }

    @Test
    fun dockEdgePadSwitchesAtSevenSixtyEight() {
        assertEquals(16f, CapsuleGeometry.dockEdgePad(767f))
        assertEquals(32f, CapsuleGeometry.dockEdgePad(768f))
    }

    @Test
    fun dockCapsuleWidthIsCapped() {
        assertEquals(520f, CapsuleGeometry.dockCapsuleWidth(1200f))
        assertEquals(360f, CapsuleGeometry.dockCapsuleWidth(392f))
    }

    @Test
    fun cornerIsSameForAllForms() {
        assertEquals(28f, CapsuleGeometry.corner(CapsuleForm.REST))
        assertEquals(28f, CapsuleGeometry.corner(CapsuleForm.EXPANDED))
        assertEquals(28f, CapsuleGeometry.corner(CapsuleForm.QUICK))
    }
}
