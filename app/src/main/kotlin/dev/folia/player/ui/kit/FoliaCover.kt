package dev.folia.player.ui.kit

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale

/** 原版 kitTheme.ts 的无封面占位色（8 色）。 */
val SAMPLE_COVERS = listOf(
    Color(0xFF6D5A8C),
    Color(0xFF3F6F7A),
    Color(0xFFA8664B),
    Color(0xFF56745A),
    Color(0xFF8A4F5D),
    Color(0xFF4D5F8F),
    Color(0xFF8C7A45),
    Color(0xFF5D5D66),
)

/**
 * 通用封面（无业务语义）：异步加载 [load]，成功显示位图，未就绪时显示占位色。
 * [key] 变化时重新加载。组件不知道 albumId / Track 是什么，只认「一个可加载的位图」。
 */
@Composable
fun FoliaCover(
    key: Any?,
    load: suspend () -> Bitmap?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    placeholder: Color = sampleCoverFor(key),
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = key) {
        value = load()
    }
    Box(modifier = modifier) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(Modifier.fillMaxSize().background(placeholder))
        }
    }
}

/** 按 key 稳定取一枚占位色。 */
fun sampleCoverFor(key: Any?): Color =
    SAMPLE_COVERS[((key?.hashCode() ?: 0) and Int.MAX_VALUE) % SAMPLE_COVERS.size]
