package dev.folia.domain.tone

import dev.folia.domain.model.FilterType
import dev.folia.domain.model.PeqBand
import dev.folia.domain.model.Prescription
import dev.folia.domain.model.ToneEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 频率响应契约：曲线必须与引擎实际频响一致。
 * 这里不比对"画出来好不好看"，而是用 biquad 的解析性质验证数值正确性。
 */
class EqResponseTest {

    private fun assertNear(actual: Double, expected: Double, tol: Double = 0.15) {
        assertTrue(
            "expected $expected ±$tol but was $actual",
            abs(actual - expected) <= tol,
        )
    }

    /** 正在生效的配方：显式解除直通，模拟用户调过参数后的真实状态。 */
    private fun engaged(
        bassDb: Float = 0f,
        trebleDb: Float = 0f,
        peq: List<PeqBand> = emptyList(),
    ) = Prescription(passthrough = false, bassDb = bassDb, trebleDb = trebleDb, peq = peq)

    @Test
    fun neutral_prescription_is_flat_at_zero_db() {
        val p = Prescription()
        val freqs = EqResponse.logFrequencies(40)
        freqs.forEach { assertNear(EqResponse.magnitudeDb(p, it), 0.0, 1e-9) }
    }

    @Test
    fun passthrough_is_flat_even_with_bands_configured() {
        // 直通开启时引擎整条链旁路（master_bypass），曲线必须全 0，不能显示"配了但没生效"的曲线。
        val p = Prescription(
            passthrough = true,
            bassDb = 9f,
            peq = listOf(PeqBand(enabled = true, freqHz = 1000f, gainDb = 12f)),
        )
        val freqs = EqResponse.logFrequencies(40)
        freqs.forEach { assertNear(EqResponse.magnitudeDb(p, it), 0.0, 1e-9) }
    }

    @Test
    fun peaking_band_peaks_at_center_frequency() {
        // RBJ peaking 在中心频率处增益恰为 gainDb（Q 只影响带宽，不影响峰值）。
        val p = engaged(
            peq = listOf(PeqBand(enabled = true, freqHz = 1000f, gainDb = 9f, q = 1.0f)),
        )
        assertNear(EqResponse.magnitudeDb(p, 1000.0), 9.0)
        // 远离中心处应回落接近 0
        assertNear(EqResponse.magnitudeDb(p, 20.0), 0.0, 1.0)
    }

    @Test
    fun peaking_band_shape_is_symmetric_on_log_axis() {
        // 对数轴上，中心频率上下各一个八度的响应应近似相等。
        val p = engaged(
            peq = listOf(PeqBand(enabled = true, freqHz = 1000f, gainDb = 8f, q = 1.0f)),
        )
        val low = EqResponse.magnitudeDb(p, 500.0)
        val high = EqResponse.magnitudeDb(p, 2000.0)
        assertNear(low, high, 0.5)
    }

    @Test
    fun disabled_band_does_not_shape_curve() {
        val p = engaged(
            peq = listOf(PeqBand(enabled = false, freqHz = 1000f, gainDb = 15f)),
        )
        assertNear(EqResponse.magnitudeDb(p, 1000.0), 0.0, 1e-9)
    }

    @Test
    fun bass_shelf_boosts_low_and_leaves_high() {
        val p = engaged(bassDb = 12f)
        // shelf 拐点在 200Hz；低频应被抬升，高频应几乎不变。
        val low = EqResponse.magnitudeDb(p, 30.0)
        val high = EqResponse.magnitudeDb(p, 12000.0)
        assertTrue("低频应被抬升，实际 $low", low > 8.0)
        assertNear(high, 0.0, 1.0)
    }

    @Test
    fun treble_shelf_boosts_high_and_leaves_low() {
        val p = engaged(trebleDb = 12f)
        val low = EqResponse.magnitudeDb(p, 30.0)
        val high = EqResponse.magnitudeDb(p, 15000.0)
        assertNear(low, 0.0, 1.0)
        assertTrue("高频应被抬升，实际 $high", high > 8.0)
    }

    @Test
    fun bands_cascade_by_summing_db() {
        // 两段同频同增益级联 = 幅值相乘 = dB 相加。
        val band = PeqBand(enabled = true, freqHz = 1000f, gainDb = 6f, q = 1.0f)
        val single = engaged(peq = listOf(band))
        val double = engaged(peq = listOf(band, band))
        val one = EqResponse.magnitudeDb(single, 1000.0)
        val two = EqResponse.magnitudeDb(double, 1000.0)
        assertNear(two, one * 2.0, 1e-9)
    }

    @Test
    fun low_pass_attenuates_above_cutoff() {
        val p = engaged(
            peq = listOf(PeqBand(type = FilterType.LOW_PASS, enabled = true, freqHz = 1000f, q = 0.707f)),
        )
        val below = EqResponse.magnitudeDb(p, 100.0)
        val above = EqResponse.magnitudeDb(p, 10000.0)
        assertTrue("通带应接近 0dB，实际 $below", abs(below) < 1.0)
        assertTrue("阻带应显著衰减，实际 $above", above < -30.0)
    }

    @Test
    fun log_frequencies_are_monotonic_with_correct_endpoints() {
        val freqs = EqResponse.logFrequencies(10, 20.0, 20000.0)
        assertEquals(10, freqs.size)
        assertNear(freqs.first(), 20.0, 1e-9)
        assertNear(freqs.last(), 20000.0, 1e-6)
        for (i in 1 until freqs.size) {
            assertTrue("频率应单调递增", freqs[i] > freqs[i - 1])
        }
    }

    @Test
    fun move_band_edit_moves_node_and_disables_passthrough() {
        val start = Prescription(
            passthrough = true,
            peq = listOf(PeqBand(enabled = true, freqHz = 1000f, gainDb = 0f)),
        )
        val moved = ToneReducer.reduce(start, ToneEdit.MoveBand(0, 3000f, 7f))
        assertFalse(moved.passthrough)
        assertEquals(3000f, moved.peq[0].freqHz, 1e-6f)
        assertEquals(7f, moved.peq[0].gainDb, 1e-6f)
    }
}
