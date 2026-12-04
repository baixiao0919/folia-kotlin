package dev.folia.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 配方的有限性兜底。
 *
 * 这几条用例保护的是"存储里混进一个 NaN 就整页闪退"这类问题：滑杆拿到非有限值会在
 * 分数计算里炸掉，所以 [Prescription.sanitized] 必须把每个字段都夹回合法区间。
 */
class PrescriptionSanitizeTest {

    @Test
    fun `非有限值回落到中性`() {
        val dirty = Prescription(
            bassDb = Float.NaN,
            trebleDb = Float.POSITIVE_INFINITY,
            preampDb = Float.NEGATIVE_INFINITY,
            crossfeed = Float.NaN,
            width = Float.NaN,
            balance = Float.NaN,
            loudnessAmount = Float.NaN,
            limiterThresholdDb = Float.NaN,
            replayGainDb = Float.NaN,
        )

        val safe = dirty.sanitized()

        assertEquals(0f, safe.bassDb, 0f)
        assertEquals(0f, safe.trebleDb, 0f)
        assertEquals(0f, safe.preampDb, 0f)
        assertEquals(0f, safe.crossfeed, 0f)
        // 宽度是"1 = 原声"，非有限时回到 1 而不是 0（0 会被听成单声道）。
        assertEquals(1f, safe.width, 0f)
        assertEquals(0f, safe.balance, 0f)
        assertEquals(0f, safe.loudnessAmount, 0f)
        assertEquals(0f, safe.limiterThresholdDb, 0f)
        assertEquals(0f, safe.replayGainDb, 0f)
    }

    @Test
    fun `越界值夹回合法区间`() {
        val safe = Prescription(
            bassDb = 99f,
            trebleDb = -99f,
            width = 5f,
            crossfeed = 3f,
            balance = -9f,
            loudnessAmount = 2f,
            limiterThresholdDb = 12f,
            preampDb = 60f,
        ).sanitized()

        assertEquals(12f, safe.bassDb, 0f)
        assertEquals(-12f, safe.trebleDb, 0f)
        assertEquals(2f, safe.width, 0f)
        assertEquals(1f, safe.crossfeed, 0f)
        assertEquals(-1f, safe.balance, 0f)
        assertEquals(1f, safe.loudnessAmount, 0f)
        assertEquals(0f, safe.limiterThresholdDb, 0f)
        assertEquals(12f, safe.preampDb, 0f)
    }

    @Test
    fun `正常配方原样返回`() {
        val clean = Prescription(
            passthrough = false,
            bassDb = 3f,
            trebleDb = -2f,
            width = 1.4f,
            crossfeed = 0.5f,
            peq = listOf(PeqBand(enabled = true, freqHz = 1000f, gainDb = 2f, q = 1f)),
        )

        assertEquals(clean, clean.sanitized())
    }

    @Test
    fun `EQ 段的非有限值与越界也归一`() {
        val safe = PeqBand(
            freqHz = Float.NaN,
            gainDb = Float.POSITIVE_INFINITY,
            q = 0f,
        ).sanitized()

        assertEquals(1000f, safe.freqHz, 0f)
        assertEquals(0f, safe.gainDb, 0f)
        assertTrue(safe.q >= 0.1f)
    }
}
