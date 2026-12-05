package dev.folia.player.ui.feature.bravais

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/**
 * 线上封面的内存缓存。
 *
 * 平台封面大多要带登录凭据（飞牛的 `static/cover` 就要 `music-token`），所以图不是由界面直接
 * 去下载的：主页在拿到线上歌单时用各家的客户端把图取回来，解成 [Bitmap] 存这里，
 * 墙上的卡片再按 URL 当键来取。进程内缓存，退出即清。
 */
object OnlineCoverCache {

    /** 由 AppModule 在构造歌单客户端时登记；墙上的卡片按需取图时用它。 */
    @Volatile
    var clients: dev.folia.data.online.login.OnlinePlaylistClients? = null

    private val entries = LinkedHashMap<String, Bitmap>(32, 0.75f, true)

    @Synchronized
    fun put(url: String, bytes: ByteArray) {
        val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() ?: return
        entries[url] = bitmap
        if (entries.size > 64) {
            val oldest = entries.entries.firstOrNull() ?: return
            entries.remove(oldest.key)
        }
    }

    @Synchronized
    fun get(url: String): Bitmap? = entries[url]

    /** 先看缓存，没有就用那家的客户端去取（封面多数要带登录凭据）。 */
    suspend fun load(providerId: String, url: String): Bitmap? {
        get(url)?.let { return it }
        val client = clients?.of(providerId) ?: return null
        val bytes = runCatching { client.cover(url) }.getOrNull() ?: return null
        put(url, bytes)
        return get(url)
    }

    @Synchronized
    fun clear() = entries.clear()
}