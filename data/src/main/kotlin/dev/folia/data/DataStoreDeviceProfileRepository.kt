package dev.folia.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.folia.domain.device.DeviceProfile
import dev.folia.domain.device.DeviceType
import dev.folia.domain.device.Orientation
import dev.folia.domain.repository.DeviceProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.deviceProfileDataStore: DataStore<Preferences> by preferencesDataStore("device_profile")

/**
 * 设备画像存储（契约 22 号 §2）。键名原样沿用 sonnet，便于对照与迁移。
 *
 * `uiScale` 以字符串存（可空），与「未调过」语义一致——不写默认值，
 * 由 [dev.folia.domain.device.AndroidLayout.resolveUiScale] 在读取后按设备类型补默认。
 */
class DataStoreDeviceProfileRepository(private val context: Context) : DeviceProfileRepository {

    private object Keys {
        val DEVICE_TYPE = stringPreferencesKey("folia_device_type")
        val UI_SCALE = stringPreferencesKey("folia_ui_scale")
        val ORIENTATION = stringPreferencesKey("folia_android_phone_fit_orientation")
    }

    override val profile: Flow<DeviceProfile> = context.deviceProfileDataStore.data.map { prefs ->
        DeviceProfile(
            deviceType = DeviceType.fromStorage(prefs[Keys.DEVICE_TYPE]),
            uiScale = prefs[Keys.UI_SCALE]?.toIntOrNull(),
            orientation = Orientation.fromStorage(prefs[Keys.ORIENTATION]),
        )
    }

    override suspend fun setDeviceType(type: DeviceType?) {
        context.deviceProfileDataStore.edit { prefs ->
            if (type == null) prefs.remove(Keys.DEVICE_TYPE) else prefs[Keys.DEVICE_TYPE] = type.storageValue
        }
    }

    override suspend fun setUiScale(scale: Int?) {
        context.deviceProfileDataStore.edit { prefs ->
            if (scale == null) prefs.remove(Keys.UI_SCALE) else prefs[Keys.UI_SCALE] = scale.toString()
        }
    }

    override suspend fun setOrientation(orientation: Orientation) {
        context.deviceProfileDataStore.edit { prefs ->
            prefs[Keys.ORIENTATION] = orientation.storageValue
        }
    }
}
