package dev.folia.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 契约 18 号 §4.1–§4.4：翻牌 / 缝 / 倾斜 / 降级的时序数值。 */
class BravaisMotionTest {

    @Test
    fun flipTotalIsThreeSixty() {
        assertEquals(360, BravaisMotion.FLIP_TOTAL_MS)
        assertEquals(150, BravaisMotion.FLIP_OUT_MS)
        assertEquals(210, BravaisMotion.FLIP_IN_MS)
    }

    @Test
    fun seamAndCameraTweens() {
        assertEquals(360, BravaisMotion.SEAM_TWEEN_MS)
        assertEquals(420, BravaisMotion.CAMERA_TWEEN_MS)
    }

    @Test
    fun waveStaggersPerTileWhenNotReduced() {
        assertEquals(0, BravaisMotion.waveDelayMs(0, reducedMotion = false))
        assertEquals(72, BravaisMotion.waveDelayMs(3, reducedMotion = false))
        assertEquals(0, BravaisMotion.waveDelayMs(3, reducedMotion = true))
    }

    @Test
    fun reducedMotionUsesFadeDuration() {
        assertEquals(180, BravaisMotion.flipDurationMs(reducedMotion = true))
        assertEquals(360, BravaisMotion.flipDurationMs(reducedMotion = false))
    }

    @Test
    fun tiltIsSuppressedByReducedMotionBannerAndFiniteCollage() {
        assertTrue(BravaisMotion.tiltApplies(false, false, false))
        assertFalse(BravaisMotion.tiltApplies(true, false, false))
        assertFalse(BravaisMotion.tiltApplies(false, true, false))
        assertFalse(BravaisMotion.tiltApplies(false, false, true))
    }

    @Test
    fun resolveTiltDegReturnsZeroWhenSuppressed() {
        assertEquals(-4f, BravaisMotion.resolveTiltDeg(-4f, false), 0f)
        assertEquals(0f, BravaisMotion.resolveTiltDeg(-4f, true), 0f)
        assertEquals(0f, BravaisMotion.resolveTiltDeg(-10f, false, hasBanner = true), 0f)
    }

    @Test
    fun tiltInIsSlowWithDelayOutIsFaster() {
        assertEquals(950, BravaisMotion.tiltDurationMs(-4f))
        assertEquals(120, BravaisMotion.tiltDelayMs(-4f))
        assertEquals(500, BravaisMotion.tiltDurationMs(0f))
        assertEquals(0, BravaisMotion.tiltDelayMs(0f))
    }

    @Test
    fun tiltEasingMatchesCubicBezier() {
        assertEquals(4, BravaisMotion.TILT_EASING.size)
        assertEquals(0.45f, BravaisMotion.TILT_EASING[0], 0f)
        assertEquals(1f, BravaisMotion.TILT_EASING[3], 0f)
    }
}
