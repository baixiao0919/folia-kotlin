package dev.folia.player.integration

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 封面加载契约（G4）。UI 只依赖这个函数类型拿图，不碰 ContentResolver。
 * 放 app 层 integration 而非 domain：domain 是纯 JVM 模块，不能出现 android.graphics.Bitmap。
 */
interface CoverLoader {
    suspend fun load(albumId: Long, sizePx: Int): Bitmap?
}

/**
 * MediaStore 封面实现：API 29+ 用 [android.content.ContentResolver.loadThumbnail]，
 * 26–28 用 albumart 流 + [BitmapFactory]，内存 LruCache 兜底，避免大列表反复取图。
 */
class MediaStoreCoverLoader(private val context: Context) : CoverLoader {

    private val cache = LruCache<Long, Bitmap>(CACHE_ENTRIES)

    override suspend fun load(albumId: Long, sizePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (albumId < 0) return@withContext null
        cache.get(albumId)?.let { return@withContext it }
        val uri = ContentUris.withAppendedId(ALBUM_ART_URI, albumId)
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null)
            }.getOrNull()
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { source ->
                        Bitmap.createScaledBitmap(source, sizePx, sizePx, true)
                    }
                }
            }.getOrNull()
        }
        bitmap?.let { cache.put(albumId, it) }
        bitmap
    }

    private companion object {
        val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")
        const val CACHE_ENTRIES = 128
    }
}
