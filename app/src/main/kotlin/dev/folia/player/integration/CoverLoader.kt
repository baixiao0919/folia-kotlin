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
 * MediaStore 封面实现：API 29+ 优先用 albums 集合的 loadThumbnail（albumart 老通道在新系统上
 * 经常抛 FileNotFoundException），失败回退 albumart 流；26–28 只走 albumart。
 * 内存 LruCache 兜底，避免大列表反复取图。
 */
class MediaStoreCoverLoader(private val context: Context) : CoverLoader {

    private val cache = LruCache<Long, Bitmap>(CACHE_ENTRIES)

    override suspend fun load(albumId: Long, sizePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (albumId < 0) return@withContext null
        cache.get(albumId)?.let { return@withContext it }
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val size = Size(sizePx, sizePx)
            runCatching {
                context.contentResolver.loadThumbnail(albumsUri(albumId), size, null)
            }.getOrElse {
                runCatching {
                    context.contentResolver.loadThumbnail(ALBUM_ART_URI.append(albumId), size, null)
                }.getOrNull()
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                context.contentResolver.openInputStream(ALBUM_ART_URI.append(albumId))?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { source ->
                        Bitmap.createScaledBitmap(source, sizePx, sizePx, true)
                    }
                }
            }.getOrNull()
        }
        bitmap?.let { cache.put(albumId, it) }
        bitmap
    }

    /** albums 集合里的专辑行（API 29+ 支持直接 loadThumbnail 出封面）。 */
    private fun albumsUri(albumId: Long): Uri = ContentUris.withAppendedId(
        MediaStore.Audio.Albums.getContentUri(MediaStore.VOLUME_EXTERNAL),
        albumId,
    )

    private companion object {
        val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")
        const val CACHE_ENTRIES = 128

        fun Uri.append(albumId: Long): Uri = ContentUris.withAppendedId(this, albumId)
    }
}
