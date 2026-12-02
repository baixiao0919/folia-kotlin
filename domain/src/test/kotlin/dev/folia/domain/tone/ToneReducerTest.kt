package dev.folia.domain.tone

import dev.folia.domain.model.FilterType
import dev.folia.domain.model.MonoMode
import dev.folia.domain.model.PeqBand
import dev.folia.domain.model.Prescription
import dev.folia.domain.model.ToneEdit
import dev.folia.domain.model.TonePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * reducer 契约：所有夹取、段数上限、直通联动都在这里锁死。
 * 这些用例就是"跨视图不丢参数、状态一致"的自动化回归基础。
 */
class ToneReducerTest {

    @Test
    fun width_percent_is_the_same_value_for_both_views() {
        val next = ToneReducer.reduce(Prescription(), ToneEdit.SetWidthPercent(140))

        assertEquals(1.4f, next.width, 1e-6f)
        // 简单层读百分比、高级层读原始 width，两者来自同一字段
        assertEquals(140, next.widthPercent)
    }

    @Test
    fun editing_a_parameter_auto_disables_passthrough() {
        val current = Prescription(passthrough = true)
        val next = ToneReducer.reduce(current, ToneEdit.SetWidthPercent(120))

        assertFalse("动参数应当自动解除直通", next.passthrough)
    }

    @Test
    fun explicit_passthrough_toggle_does_not_change_other_fields() {
        val current = Prescription(width = 1.3f, peq = listOf(PeqBand(enabled = true, gainDb = 3f)))
        val next = ToneReducer.reduce(current, ToneEdit.SetPassthrough(true))

        assertTrue(next.passthrough)
        assertEquals(current.width, next.width, 1e-6f)
        assertEquals(current.peq, next.peq)
    }

    @Test
    fun no_op_edit_keeps_passthrough_on() {
        // 宽度本来就是 100%，再设 100% 不是"改参数"，不应把直通关掉
        val current = Prescription(passthrough = true, width = 1f)
        val next = ToneReducer.reduce(current, ToneEdit.SetWidthPercent(100))

        assertSame(current, next)
        assertTrue(next.passthrough)
    }

    @Test
    fun width_percent_is_clamped_to_0_200() {
        assertEquals(2f, ToneReducer.reduce(Prescription(), ToneEdit.SetWidthPercent(250)).width, 1e-6f)
        assertEquals(0f, ToneReducer.reduce(Prescription(), ToneEdit.SetWidthPercent(-10)).width, 1e-6f)
    }

    @Test
    fun preamp_is_clamped_and_nan_falls_back_to_neutral() {
        assertEquals(12f, ToneReducer.reduce(Prescription(), ToneEdit.SetPreampDb(99f)).preampDb, 1e-6f)
        assertEquals(-24f, ToneReducer.reduce(Prescription(), ToneEdit.SetPreampDb(-99f)).preampDb, 1e-6f)
        assertEquals(0f, ToneReducer.reduce(Prescription(), ToneEdit.SetPreampDb(Float.NaN)).preampDb, 1e-6f)
    }

    @Test
    fun band_fields_are_clamped() {
        val base = ToneReducer.reduce(Prescription(), ToneEdit.AddBand())
        assertEquals(1, base.peq.size)

        assertEquals(20_000f, ToneReducer.reduce(base, ToneEdit.SetBandFrequency(0, 1e9f)).peq[0].freqHz, 1e-3f)
        assertEquals(24f, ToneReducer.reduce(base, ToneEdit.SetBandGain(0, 99f)).peq[0].gainDb, 1e-6f)
        assertEquals(18f, ToneReducer.reduce(base, ToneEdit.SetBandQ(0, 999f)).peq[0].q, 1e-6f)
    }

    @Test
    fun add_band_caps_at_ten_and_keeps_existing_bands() {
        var p = Prescription()
        repeat(15) { p = ToneReducer.reduce(p, ToneEdit.AddBand()) }

        assertEquals(ToneLimits.MAX_PEQ_BANDS, p.peq.size)
    }

    @Test
    fun remove_band_out_of_range_is_a_no_op() {
        val p = Prescription(peq = listOf(PeqBand(enabled = true)))
        val next = ToneReducer.reduce(p, ToneEdit.RemoveBand(5))

        assertSame(p, next)
    }

    @Test
    fun remove_band_keeps_other_bands_and_order() {
        val p = Prescription(
            peq = listOf(
                PeqBand(type = FilterType.LOW_SHELF, enabled = true, gainDb = 2f),
                PeqBand(type = FilterType.PEAK, enabled = true, gainDb = 3f),
                PeqBand(type = FilterType.HIGH_SHELF, enabled = true, gainDb = 4f),
            ),
        )
        val next = ToneReducer.reduce(p, ToneEdit.RemoveBand(1))

        assertEquals(2, next.peq.size)
        assertEquals(FilterType.LOW_SHELF, next.peq[0].type)
        assertEquals(FilterType.HIGH_SHELF, next.peq[1].type)
    }

    @Test
    fun band_edit_does_not_touch_width_or_other_parameters() {
        val p = Prescription(width = 1.25f, preampDb = -3f, peq = listOf(PeqBand(enabled = true)))
        val next = ToneReducer.reduce(p, ToneEdit.SetBandGain(0, 6f))

        assertEquals(1.25f, next.width, 1e-6f)
        assertEquals(-3f, next.preampDb, 1e-6f)
        assertEquals(6f, next.peq[0].gainDb, 1e-6f)
    }

    @Test
    fun reset_restores_factory_defaults() {
        val dirty = Prescription(
            passthrough = false,
            width = 1.7f,
            preampDb = 6f,
            peq = listOf(PeqBand(enabled = true, gainDb = 9f)),
        )
        val next = ToneReducer.reduce(dirty, ToneEdit.Reset)

        assertEquals(Prescription(), next)
        assertTrue(next.passthrough)
    }

    @Test
    fun filter_type_ordinals_match_engine_enum() {
        // 这两个数字是跨语言契约：C++ model::FilterType 的取值顺序
        assertEquals(0, FilterType.PEAK.ordinal)
        assertEquals(1, FilterType.LOW_SHELF.ordinal)
        assertEquals(2, FilterType.HIGH_SHELF.ordinal)
        assertEquals(3, FilterType.LOW_PASS.ordinal)
        assertEquals(4, FilterType.HIGH_PASS.ordinal)
    }

    @Test
    fun tone_gains_and_crossfeed_are_clamped_and_nan_safe() {
        assertEquals(12f, ToneReducer.reduce(Prescription(), ToneEdit.SetBassDb(99f)).bassDb, 1e-6f)
        assertEquals(-12f, ToneReducer.reduce(Prescription(), ToneEdit.SetBassDb(-99f)).bassDb, 1e-6f)
        assertEquals(0f, ToneReducer.reduce(Prescription(), ToneEdit.SetBassDb(Float.NaN)).bassDb, 1e-6f)
        assertEquals(12f, ToneReducer.reduce(Prescription(), ToneEdit.SetTrebleDb(99f)).trebleDb, 1e-6f)
        assertEquals(1f, ToneReducer.reduce(Prescription(), ToneEdit.SetCrossfeed(2f)).crossfeed, 1e-6f)
        assertEquals(0f, ToneReducer.reduce(Prescription(), ToneEdit.SetCrossfeed(-1f)).crossfeed, 1e-6f)
    }

    @Test
    fun tone_edits_do_not_touch_other_parameters() {
        val p = Prescription(width = 1.3f, preampDb = -3f, bassDb = 1f)
        val next = ToneReducer.reduce(p, ToneEdit.SetTrebleDb(4f))

        assertEquals(1.3f, next.width, 1e-6f)
        assertEquals(-3f, next.preampDb, 1e-6f)
        assertEquals(1f, next.bassDb, 1e-6f)
        assertEquals(4f, next.trebleDb, 1e-6f)
        assertFalse(next.passthrough)  // 动参数自动解除直通
    }

    @Test
    fun apply_preset_replaces_recipe_and_sanitizes() {
        val dirty = Prescription(passthrough = false, width = 1.9f, bassDb = 9f, peq = emptyList())
        val next = ToneReducer.reduce(dirty, ToneEdit.ApplyPreset(TonePreset.HEADPHONE))

        // 耳机预设：交叉 0.6、宽度 1.15、其余中性
        assertEquals(0.6f, next.crossfeed, 1e-6f)
        assertEquals(1.15f, next.width, 1e-6f)
        assertEquals(0f, next.bassDb, 1e-6f)
        assertEquals(0f, next.trebleDb, 1e-6f)
        assertFalse(next.passthrough)
    }

    @Test
    fun apply_preset_with_peq_survives_band_cap() {
        val next = ToneReducer.reduce(Prescription(), ToneEdit.ApplyPreset(TonePreset.VOCAL))
        assertEquals(1, next.peq.size)
        assertEquals(3000f, next.peq[0].freqHz, 1e-3f)
        assertEquals(2.5f, next.peq[0].gainDb, 1e-6f)
    }

    @Test
    fun flat_preset_restores_factory_defaults() {
        val dirty = Prescription(passthrough = false, bassDb = 6f, crossfeed = 0.8f)
        val next = ToneReducer.reduce(dirty, ToneEdit.ApplyPreset(TonePreset.FLAT))
        assertEquals(Prescription(), next)
    }

    // ---- 阶段 4 收口：限幅 / 响度 / 矩阵 / 抖动 --------------------------------

    @Test
    fun limiter_toggle_clamps_threshold_and_releases_passthrough() {
        val next = ToneReducer.reduce(
            Prescription(),
            ToneEdit.SetLimiterThresholdDb(-99f),  // 越界，夹到 -12
        )
        assertEquals(-12f, next.limiterThresholdDb, 1e-6f)
        assertFalse(next.passthrough)               // 真正改了参数 → 解除直通

        val enabled = ToneReducer.reduce(next, ToneEdit.SetLimiterEnabled(true))
        assertTrue(enabled.limiterEnabled)
    }

    @Test
    fun loudness_and_balance_are_clamped() {
        val loud = ToneReducer.reduce(Prescription(), ToneEdit.SetLoudnessAmount(5f))
        assertEquals(1f, loud.loudnessAmount, 1e-6f)

        val bal = ToneReducer.reduce(Prescription(), ToneEdit.SetBalance(-5f))
        assertEquals(-1f, bal.balance, 1e-6f)
    }

    @Test
    fun mono_mode_edit_updates_and_releases_passthrough() {
        val next = ToneReducer.reduce(Prescription(), ToneEdit.SetMonoMode(MonoMode.MONO))
        assertEquals(MonoMode.MONO, next.monoMode)
        assertFalse(next.passthrough)

        // 非有限数值一律回中性
        val nan = ToneReducer.reduce(Prescription(), ToneEdit.SetBalance(Float.NaN))
        assertEquals(0f, nan.balance, 1e-6f)
    }

    @Test
    fun neutral_new_field_edits_do_not_break_passthrough() {
        // 空操作（设为当前值）不应误关直通
        val passthrough = Prescription()
        val noop = ToneReducer.reduce(passthrough, ToneEdit.SetBalance(0f))
        assertTrue(noop.passthrough)
        assertEquals(passthrough, noop)

        val noopDither = ToneReducer.reduce(passthrough, ToneEdit.SetDitherEnabled(false))
        assertTrue(noopDither.passthrough)
    }
}
