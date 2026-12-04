package dev.folia.player.ui.state.device

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.folia.domain.device.DeviceProfile
import dev.folia.domain.device.DeviceType
import dev.folia.domain.device.Orientation
import dev.folia.domain.repository.DeviceProfileRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 设备画像的唯一持有者（契约 22 号 §2）：读偏好、写偏好，UI 只做投影。
 * 首页 / 设置页 / MainActivity 共用同一 Activity 作用域实例。
 */
@HiltViewModel
class DeviceProfileViewModel @Inject constructor(
    private val repo: DeviceProfileRepository,
) : ViewModel() {

    val profile: StateFlow<DeviceProfile> = repo.profile.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        DeviceProfile(),
    )

    fun setDeviceType(type: DeviceType?) = viewModelScope.launch { repo.setDeviceType(type) }

    fun setUiScale(scale: Int?) = viewModelScope.launch { repo.setUiScale(scale) }

    fun setOrientation(orientation: Orientation) = viewModelScope.launch { repo.setOrientation(orientation) }
}
