package dev.folia.player.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.folia.domain.model.ThemeMode
import dev.folia.domain.repository.ThemeRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 主题模式的唯一持有者：读偏好、写偏好，UI 只做投影。 */
@HiltViewModel
class ThemeViewModel @Inject constructor(
    private val repo: ThemeRepository,
) : ViewModel() {
    val mode: StateFlow<ThemeMode> = repo.mode.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        ThemeMode.SYSTEM,
    )

    fun setMode(mode: ThemeMode) = viewModelScope.launch { repo.setMode(mode) }
}
