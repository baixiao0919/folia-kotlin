package dev.folia.domain.tone

import dev.folia.domain.model.PlaybackSnapshot
import dev.folia.domain.model.Prescription
import dev.folia.domain.model.ToneEdit
import dev.folia.domain.model.Track
import dev.folia.domain.repository.PlayerController
import dev.folia.domain.repository.PresetRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ToneSessionTest {

    @Test
    fun loads_stored_prescription_and_pushes_it_to_engine_on_start() = runTest {
        val stored = Prescription(passthrough = false, width = 1.4f)
        val player = FakePlayer()
        val presets = FakePresets(stored)

        val session = ToneSession(player, presets, this, persistDelayMs = 100)
        advanceUntilIdle()

        assertEquals(stored, session.state.value)
        assertEquals(listOf(stored), player.applied)
    }

    @Test
    fun edit_applies_immediately_but_persists_only_after_quiet_period() = runTest {
        val player = FakePlayer()
        val presets = FakePresets()
        val session = ToneSession(player, presets, this, persistDelayMs = 100)
        advanceUntilIdle()
        player.applied.clear()

        session.dispatch(ToneEdit.SetWidthPercent(140))
        runCurrent()

        // 引擎立刻拿到新配方，UI 无需等落盘
        assertEquals(1, player.applied.size)
        assertEquals(1.4f, player.applied.last().width, 1e-6f)
        assertEquals(0, presets.saves)

        advanceTimeBy(60)
        runCurrent()
        assertEquals("静默期内不应落盘", 0, presets.saves)

        advanceTimeBy(60)
        runCurrent()
        assertEquals("静默期结束后落一次", 1, presets.saves)
        assertEquals(1.4f, presets.stored.value.width, 1e-6f)
    }

    @Test
    fun rapid_edits_coalesce_into_one_persist_with_last_value() = runTest {
        val player = FakePlayer()
        val presets = FakePresets()
        val session = ToneSession(player, presets, this, persistDelayMs = 100)
        advanceUntilIdle()

        repeat(8) { step ->
            session.dispatch(ToneEdit.SetWidthPercent(100 + step * 10))
            advanceTimeBy(10)
            runCurrent()
        }
        // 此时最后一次编辑后又过了 10ms，仍未到 100ms 静默期
        assertEquals(0, presets.saves)

        advanceTimeBy(150)
        runCurrent()

        assertEquals("拖动过程只落盘一次", 1, presets.saves)
        assertEquals(1.7f, presets.stored.value.width, 1e-6f)
    }

    @Test
    fun no_op_edit_does_not_hit_engine_or_storage() = runTest {
        val player = FakePlayer()
        val presets = FakePresets()
        val session = ToneSession(player, presets, this, persistDelayMs = 100)
        advanceUntilIdle()
        player.applied.clear()

        // 默认就是 100%
        session.dispatch(ToneEdit.SetWidthPercent(100))
        advanceTimeBy(200)
        runCurrent()

        assertEquals(0, player.applied.size)
        assertEquals(0, presets.saves)
    }

    @Test
    fun user_edit_before_load_wins_over_stored_value() = runTest {
        val stored = Prescription(passthrough = false, width = 0.5f)
        val player = FakePlayer()
        val presets = FakePresets(stored)
        val session = ToneSession(player, presets, this, persistDelayMs = 100)

        // 加载协程还没跑，用户先动了参数
        session.dispatch(ToneEdit.SetWidthPercent(150))
        advanceUntilIdle()

        assertEquals(1.5f, session.state.value.width, 1e-6f)
        assertEquals(1.5f, player.applied.last().width, 1e-6f)
    }

    private class FakePlayer : PlayerController {
        val applied = mutableListOf<Prescription>()
        override val snapshot: StateFlow<PlaybackSnapshot> = MutableStateFlow(PlaybackSnapshot())

        override fun setQueue(tracks: List<Track>, startIndex: Int) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun toggle() = Unit
        override fun next() = Unit
        override fun previous() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun setVolume(volume: Float) = Unit
        override fun apply(prescription: Prescription) {
            applied += prescription
        }

        override fun release() = Unit
    }

    private class FakePresets(initial: Prescription = Prescription()) : PresetRepository {
        val stored = MutableStateFlow(initial)
        var saves = 0
        override val prescription: StateFlow<Prescription> = stored

        override suspend fun save(prescription: Prescription) {
            saves++
            stored.value = prescription
        }
    }
}
