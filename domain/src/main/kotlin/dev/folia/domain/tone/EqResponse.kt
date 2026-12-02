package dev.folia.domain.tone

import dev.folia.domain.model.FilterType
import dev.folia.domain.model.PeqBand
import dev.folia.domain.model.Prescription
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 频率响应：把一份 [Prescription] 折算成 EQ 曲线，供图形 UI 绘制。
 *
 * 系数公式逐行对齐 C++ `dsp/biquad.cc`（RBJ Audio EQ Cookbook），包括 usable() 守卫、
 * `kGainEpsilonDb` 退化判定与 shelf 的 S=1 固定斜率。因此这里画出的曲线就是引擎
 * 实际施加的频响，而不是另画一条"看起来对"的近似线——曲线与听感一致是可验证的。
 *
 * 采样率固定为 [REFERENCE_SAMPLE_RATE_HZ]：曲线只是绘图参考，引擎按设备实际采样率
 * 运行；44.1k 与 48k 在本频段内的形状差异可忽略。
 */
object EqResponse {

    const val REFERENCE_SAMPLE_RATE_HZ = 48000.0

    private const val GAIN_EPSILON_DB = 1e-4
    private const val BASS_FREQ_HZ = 200.0
    private const val TREBLE_FREQ_HZ = 4000.0
    private const val SHELF_Q = 0.707

    private data class Coeffs(
        val b0: Double, val b1: Double, val b2: Double,
        val a1: Double, val a2: Double,
        val passthrough: Boolean,
    ) {
        companion object {
            val PASSTHROUGH = Coeffs(1.0, 0.0, 0.0, 0.0, 0.0, true)
        }
    }

    private fun usable(sr: Double, freq: Double, q: Double): Boolean =
        sr > 0.0 && freq > 0.0 && freq < 0.49 * sr && q > 0.0

    private fun normalized(
        b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double,
    ): Coeffs {
        if (a0 == 0.0 || !a0.isFinite()) return Coeffs.PASSTHROUGH
        return Coeffs(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0, false)
    }

    private fun peaking(sr: Double, freq: Double, gainDb: Double, q: Double): Coeffs {
        if (!usable(sr, freq, q) || abs(gainDb) < GAIN_EPSILON_DB) return Coeffs.PASSTHROUGH
        val w = 2.0 * PI * freq / sr
        val cw = cos(w)
        val sw = sin(w)
        val a = 10.0.pow(gainDb / 40.0)
        val alpha = sw / (2.0 * q)
        return normalized(
            1.0 + alpha * a, -2.0 * cw, 1.0 - alpha * a,
            1.0 + alpha / a, -2.0 * cw, 1.0 - alpha / a,
        )
    }

    private fun lowShelf(sr: Double, freq: Double, gainDb: Double, q: Double): Coeffs {
        if (!usable(sr, freq, q) || abs(gainDb) < GAIN_EPSILON_DB) return Coeffs.PASSTHROUGH
        val w = 2.0 * PI * freq / sr
        val cw = cos(w)
        val sw = sin(w)
        val a = 10.0.pow(gainDb / 40.0)
        val sqrtA = sqrt(a)
        val alpha = sw / 2.0 * sqrt(2.0)
        val twoSqrtAAlpha = 2.0 * sqrtA * alpha
        return normalized(
            a * ((a + 1.0) - (a - 1.0) * cw + twoSqrtAAlpha),
            2.0 * a * ((a - 1.0) - (a + 1.0) * cw),
            a * ((a + 1.0) - (a - 1.0) * cw - twoSqrtAAlpha),
            (a + 1.0) + (a - 1.0) * cw + twoSqrtAAlpha,
            -2.0 * ((a - 1.0) + (a + 1.0) * cw),
            (a + 1.0) + (a - 1.0) * cw - twoSqrtAAlpha,
        )
    }

    private fun highShelf(sr: Double, freq: Double, gainDb: Double, q: Double): Coeffs {
        if (!usable(sr, freq, q) || abs(gainDb) < GAIN_EPSILON_DB) return Coeffs.PASSTHROUGH
        val w = 2.0 * PI * freq / sr
        val cw = cos(w)
        val sw = sin(w)
        val a = 10.0.pow(gainDb / 40.0)
        val sqrtA = sqrt(a)
        val alpha = sw / 2.0 * sqrt(2.0)
        val twoSqrtAAlpha = 2.0 * sqrtA * alpha
        return normalized(
            a * ((a + 1.0) + (a - 1.0) * cw + twoSqrtAAlpha),
            -2.0 * a * ((a - 1.0) + (a + 1.0) * cw),
            a * ((a + 1.0) + (a - 1.0) * cw - twoSqrtAAlpha),
            (a + 1.0) - (a - 1.0) * cw + twoSqrtAAlpha,
            2.0 * ((a - 1.0) - (a + 1.0) * cw),
            (a + 1.0) - (a - 1.0) * cw - twoSqrtAAlpha,
        )
    }

    private fun lowPass(sr: Double, freq: Double, q: Double): Coeffs {
        if (!usable(sr, freq, q)) return Coeffs.PASSTHROUGH
        val w = 2.0 * PI * freq / sr
        val cw = cos(w)
        val sw = sin(w)
        val alpha = sw / (2.0 * q)
        return normalized(
            (1.0 - cw) / 2.0, 1.0 - cw, (1.0 - cw) / 2.0,
            1.0 + alpha, -2.0 * cw, 1.0 - alpha,
        )
    }

    private fun highPass(sr: Double, freq: Double, q: Double): Coeffs {
        if (!usable(sr, freq, q)) return Coeffs.PASSTHROUGH
        val w = 2.0 * PI * freq / sr
        val cw = cos(w)
        val sw = sin(w)
        val alpha = sw / (2.0 * q)
        return normalized(
            (1.0 + cw) / 2.0, -(1.0 + cw), (1.0 + cw) / 2.0,
            1.0 + alpha, -2.0 * cw, 1.0 - alpha,
        )
    }

    private fun coeffsFor(band: PeqBand, sr: Double): Coeffs {
        if (!band.enabled) return Coeffs.PASSTHROUGH
        val f = band.freqHz.toDouble()
        val g = band.gainDb.toDouble()
        val q = band.q.toDouble()
        return when (band.type) {
            FilterType.PEAK -> peaking(sr, f, g, q)
            FilterType.LOW_SHELF -> lowShelf(sr, f, g, q)
            FilterType.HIGH_SHELF -> highShelf(sr, f, g, q)
            FilterType.LOW_PASS -> lowPass(sr, f, q)
            FilterType.HIGH_PASS -> highPass(sr, f, q)
        }
    }

    /** 单个 biquad 在 freqHz 处的幅值响应（dB）。 */
    private fun magnitudeDb(c: Coeffs, freqHz: Double, sr: Double): Double {
        if (c.passthrough) return 0.0
        val w = 2.0 * PI * freqHz / sr
        val cw = cos(w)
        val sw = sin(w)
        val c2w = cos(2.0 * w)
        val s2w = sin(2.0 * w)
        val numRe = c.b0 + c.b1 * cw + c.b2 * c2w
        val numIm = -(c.b1 * sw + c.b2 * s2w)
        val denRe = 1.0 + c.a1 * cw + c.a2 * c2w
        val denIm = -(c.a1 * sw + c.a2 * s2w)
        val num = numRe * numRe + numIm * numIm
        val den = denRe * denRe + denIm * denIm
        if (den <= 0.0 || num <= 0.0) return 0.0
        return 10.0 * log10(num / den)
    }

    /**
     * 总响应（dB）：所有启用段 + bass/treble shelf 级联叠加（dB 相加）。
     * 直通开启时整条链旁路，返回 0.0；preamp/replayGain 是恒定增益、不随频率变化，
     * 不进入 EQ 曲线（它们在 DSP 链里也只平移音量、不改变形状）。
     */
    fun magnitudeDb(prescription: Prescription, freqHz: Double): Double {
        if (prescription.passthrough || freqHz <= 0.0) return 0.0
        val sr = REFERENCE_SAMPLE_RATE_HZ
        var sum = 0.0
        for (band in prescription.peq) {
            sum += magnitudeDb(coeffsFor(band, sr), freqHz, sr)
        }
        val bass = lowShelf(sr, BASS_FREQ_HZ, prescription.bassDb.toDouble(), SHELF_Q)
        sum += magnitudeDb(bass, freqHz, sr)
        val treble = highShelf(sr, TREBLE_FREQ_HZ, prescription.trebleDb.toDouble(), SHELF_Q)
        sum += magnitudeDb(treble, freqHz, sr)
        return sum
    }

    /** 在给定频率列表上采样曲线，返回与输入一一对应的 dB 值。 */
    fun sample(prescription: Prescription, frequencies: List<Double>): List<Double> =
        frequencies.map { magnitudeDb(prescription, it) }

    /** 生成对数分布的频率采样点（UI 横轴用）。 */
    fun logFrequencies(
        count: Int,
        minHz: Double = 20.0,
        maxHz: Double = 20000.0,
    ): List<Double> {
        require(count >= 2) { "count 至少为 2" }
        val ratio = maxHz / minHz
        return (0 until count).map { i -> minHz * ratio.pow(i.toDouble() / (count - 1)) }
    }
}
