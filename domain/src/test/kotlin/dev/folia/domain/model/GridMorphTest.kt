package dev.folia.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 契约 18 号 §4.5 / 21 号 §3.3：移形换影与级联入场的数值。 */
class GridMorphTest {

    @Test
    fun travelIsCappedAtTwoSixty() {
        assertEquals(128f, GridMorph.entranceTravel(1000f, 400f), 0.001f)
        assertEquals(260f, GridMorph.entranceTravel(2000f, 2000f), 0.001f)
    }

    @Test
    fun cascadeDelayUsesBasePlusEasedPlusSeed() {
        assertEquals(0.04f, GridMorph.cascadeDelayS(0f, 0f), 0.0001f)
        // 0.04 + 0.5×0.34 + 0.5×0.04 = 0.23
        assertEquals(0.23f, GridMorph.cascadeDelayS(0.5f, 0.5f), 0.0001f)
    }

    @Test
    fun cascadeDelayIsClampedToThirtyTwoHundredths() {
        // 0.04 + 0.34 + 0.04 = 0.42 → 封顶 0.32
        assertEquals(0.32f, GridMorph.cascadeDelayS(1f, 1f), 0.0001f)
    }

    @Test
    fun seedIsStableAndNormalized() {
        val a = GridMorph.seedFor("album-42")
        val b = GridMorph.seedFor("album-42")
        assertEquals(a, b, 0f)
        assertTrue(a >= 0f && a < 1f)
    }

    @Test
    fun seedDiffersAcrossKeys() {
        assertTrue(GridMorph.seedFor("a") != GridMorph.seedFor("b"))
    }

    @Test
    fun stableHashIsNonNegative() {
        listOf("", "x", "很长的中文键名", "album-9999").forEach {
            assertTrue(GridMorph.stableHash(it) >= 0)
        }
    }

    @Test
    fun morphEligibilityUsesMinRectWidth() {
        assertTrue(GridMorph.isMorphEligible(48f))
        assertFalse(GridMorph.isMorphEligible(47.9f))
    }

    @Test
    fun constantsMatchContract() {
        assertEquals(50, GridMorph.Z_INDEX)
        assertEquals(450, GridMorph.OBSERVATION_WINDOW_MS)
        assertEquals(2400, GridMorph.PLAN_TTL_MS)
        assertEquals(0f, GridMorph.ROTATE_DEG, 0f)
    }
}
