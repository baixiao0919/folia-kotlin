package dev.folia.player.tone

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.folia.domain.model.Prescription
import dev.folia.domain.model.ToneEdit
import dev.folia.domain.tone.ToneController
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/**
 * 调音页的薄壳：不存任何状态，只把 [ToneController] 暴露给 Compose。
 * 简单层与高级层共用同一个实例，因此天然共享同一份 [Prescription]。
 */
@HiltViewModel
class ToneViewModel @Inject constructor(
    private val tone: ToneController,
) : ViewModel() {

    val state: StateFlow<Prescription> = tone.state

    fun dispatch(edit: ToneEdit) = tone.dispatch(edit)

    fun reset() = tone.reset()
}
