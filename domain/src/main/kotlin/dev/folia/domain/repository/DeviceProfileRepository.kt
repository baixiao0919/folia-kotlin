package dev.folia.domain.repository

import dev.folia.domain.device.DeviceProfile
import dev.folia.domain.device.DeviceType
import dev.folia.domain.device.Orientation
import kotlinx.coroutines.flow.Flow

/**
 * 设备画像偏好契约（契约 22 号 §2.1／§2.2／§2.4）。
 *
 * 存储键原样沿用 sonnet：
 *  - `folia_device_type`（可空 = auto）
 *  - `folia_ui_scale`（可空 = 未调过）
 *  - `folia_android_phone_fit_orientation`（默认 portrait）
 */
interface DeviceProfileRepository {
    val profile: Flow<DeviceProfile>

    suspend fun setDeviceType(type: DeviceType?)

    suspend fun setUiScale(scale: Int?)

    suspend fun setOrientation(orientation: Orientation)
}
