package dev.folia.domain.model

import dev.folia.domain.tone.ToneReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 混音台的验收：链路顺序、状态判定、旁路/接入的往返一致性。
 *
 * 这些断言保护的是「界面上看到的一行 = 引擎里真的发生的事」——
 * 如果哪天有人在 `AudioChain` 里漏了一节，或把宽度的中性值写成 0，
 * 第一条与第四条会立刻红。
 */
class AudioChainTest {

    @Test
    fun `chain order matches engine registry`() {
        // 与 C++ dsp::registry() 同序：改顺序等于改声音，这里钉住它。
        assertEquals(
            listOf(
                "REPLAY_GAIN", "PREAMP", "PEQ", "CROSSFEED", "WIDTH",
                "TONE", "LOUDNESS", "MATRIX", "LIMITER", "DITHER",
            ),
            AudioChain.order.map { it.name },
        )
    }

    @Test
    fun `default prescription has no active stage`() {
        val states = AudioChain.stateOf(Prescription())
        assertEquals(AudioChain.order.size, states.size)
        assertEquals(0, AudioChain.activeCount(Prescription()))
        assertTrue(states.none { it.active })
        // 默认配方是直通的：链上十节都该是中性。
        assertTrue(Prescription().passthrough)
    }

    @Test
    fun `width neutral is one not zero`() {
        assertFalse(AudioChain.isActive(Prescription(width = 1f), ChainStage.WIDTH))
        assertTrue(AudioChain.isActive(Prescription(width = 1.2f), ChainStage.WIDTH))
        // 一个常见的写错方式：把宽度旁路成 0（= 单声道），那会把声音压扁。
        assertEquals(1f, AudioChain.bypass(Prescription(width = 1.5f), ChainStage.WIDTH).width, 0f)
    }

    @Test
    fun `engage then bypass returns to neutral`() {
        AudioChain.order.filter { it.adjustable }.forEach { stage ->
            val engaged = AudioChain.engage(Prescription(), stage)
            assertTrue("${stage.name} 接入后应生效", AudioChain.isActive(engaged, stage))
            val bypassed = AudioChain.bypass(engaged, stage)
            assertFalse("${stage.name} 旁路后应回到中性", AudioChain.isActive(bypassed, stage))
        }
    }

    @Test
    fun `engage keeps existing adjustments`() {
        val tuned = Prescription(crossfeed = 0.8f)
        // 已经生效的一节再点一次「接入」不该把用户调到 0.8 的值重置成 0.3。
        assertEquals(0.8f, AudioChain.engage(tuned, ChainStage.CROSSFEED).crossfeed, 0f)
    }

    @Test
    fun `non adjustable stages ignore toggles`() {
        val p = Prescription(peq = listOf(PeqBand(enabled = true)), monoMode = MonoMode.MONO)
        AudioChain.order.filterNot { it.adjustable }.forEach { stage ->
            assertSame("${stage.name} 不可由混音台开关", p, AudioChain.setEnabled(p, stage, false))
        }
    }

    @Test
    fun `reducer turns off passthrough when a stage is engaged`() {
        val p = ToneReducer.reduce(Prescription(), ToneEdit.SetStageEnabled(ChainStage.CROSSFEED, true))
        assertFalse(p.passthrough)
        assertTrue(p.crossfeed > 0f)
    }

    @Test
    fun `reducer keeps passthrough when toggle is a no-op`() {
        // 已经中性的节再点「旁路」= 没改任何参数，不应顺手关掉直通。
        val p = ToneReducer.reduce(Prescription(), ToneEdit.SetStageEnabled(ChainStage.LOUDNESS, false))
        assertTrue(p.passthrough)
    }

    @Test
    fun `detail strings are human readable`() {
        val states = AudioChain.stateOf(
            Prescription(
                width = 1.2f,
                crossfeed = 0.35f,
                bassDb = 3f,
                trebleDb = -1f,
                limiterEnabled = true,
                peq = listOf(PeqBand(enabled = true), PeqBand(enabled = false)),
            ),
        ).associateBy { it.stage }

        assertEquals("120%", states.getValue(ChainStage.WIDTH).detail)
        assertEquals("35%", states.getValue(ChainStage.CROSSFEED).detail)
        assertEquals("低 +3.0 dB · 高 -1.0 dB", states.getValue(ChainStage.TONE).detail)
        assertEquals("开 · -1.0 dB FS", states.getValue(ChainStage.LIMITER).detail)
        assertEquals("1/2 段启用", states.getValue(ChainStage.PEQ).detail)
        assertEquals("中性 · 无扫描数据", states.getValue(ChainStage.REPLAY_GAIN).detail)
    }

    @Test
    fun `active count counts each stage once`() {
        val p = Prescription(
            preampDb = 2f,
            width = 1.2f,
            bassDb = 1f,
            trebleDb = 1f,
            ditherEnabled = true,
            peq = listOf(PeqBand(enabled = true), PeqBand(enabled = true)),
        )
        // preamp + width + tone + dither + peq（两段只算一节）= 5
        assertEquals(5, AudioChain.activeCount(p))
    }
}
