package dev.folia.data.online

import android.content.Context
import java.security.SecureRandom

/**
 * 设备身份（`kugou.js:278-292` `getKGDeviceIdentity`）。
 *
 * `mid` 会参与搜索签名与取流参数，**必须是一次生成、长期不变**：每次请求换一个 mid，
 * 服务端会把同一台设备当成一堆陌生设备，轻则不给地址，重则直接「本次请求需要验证」。
 *
 * `dfid` 同理，官方客户端里它是设备指纹，网关按它做频控。
 */
data class KugouDevice(
    val mid: String,
    val dfid: String,
)

/** 设备身份的取用方式；[PersistentKugouDevice] 落盘，[InMemoryKugouDevice] 只活在进程里。 */
interface KugouDeviceIdentity {
    suspend fun current(): KugouDevice
}

/**
 * 落盘的设备身份。
 *
 * 用 SharedPreferences 而不是 DataStore：这里只有两条短字符串、读发生在发请求之前，
 * 而且需要一个**同步可得**的初值——DataStore 首次读要先等 IO，发请求前多一层等待没有意义。
 */
class PersistentKugouDevice(private val context: Context) : KugouDeviceIdentity {

    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    override suspend fun current(): KugouDevice = synchronized(this) {
        val existingMid = prefs.getString(KEY_MID, null)
        val existingDfid = prefs.getString(KEY_DFID, null)
        if (!existingMid.isNullOrBlank() && !existingDfid.isNullOrBlank()) {
            return KugouDevice(existingMid, existingDfid)
        }
        val device = KugouDevice(mid = newMid(), dfid = randomKgString(24))
        prefs.edit()
            .putString(KEY_MID, device.mid)
            .putString(KEY_DFID, device.dfid)
            .apply()
        device
    }

    /** `buildKGMid`：md5(`mineradio_毫秒_随机数`)，与官方客户端同形状的 32 位 hex。 */
    private fun newMid(): String = md5Hex("mineradio_${System.currentTimeMillis()}_${randomKgString(16)}")

    private companion object {
        const val PREFS = "kugou_device"
        const val KEY_MID = "mid"
        const val KEY_DFID = "dfid"
    }
}

/** 进程内设备身份（测试与未接入 Context 时）。 */
class InMemoryKugouDevice : KugouDeviceIdentity {
    private var cached: KugouDevice? = null

    override suspend fun current(): KugouDevice = cached ?: KugouDevice(
        mid = md5Hex("mineradio_${System.currentTimeMillis()}_${System.nanoTime()}"),
        dfid = randomKgString(24),
    ).also { cached = it }
}

/** `kgRandomString`：小写字母 + 数字。 */
private fun randomKgString(length: Int): String {
    val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
    val random = SecureRandom()
    return buildString(length) {
        repeat(length) { append(alphabet[random.nextInt(alphabet.length)]) }
    }
}
