package dev.folia.domain.model

/**
 * 一首可播放的音频。
 *
 * [uri] 是唯一可以被引擎消费的东西，但它**故意不是路径**：
 * Android 的媒体库给的是 content://，SAF/网络流将来也是别的 scheme。
 * 把 URI 换成文件描述符是基础设施的事（engine 模块注入的 opener），
 * domain 只负责携带它。
 */
data class Track(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    /** MediaStore 专辑 ID；-1 表示未知。封面按它加载（G4 最小增量）。 */
    val albumId: Long = -1,
    /** 文件所在父目录（MediaStore DATA 截去文件名）。首页「文件夹」分组用，纯展示不用于访问。 */
    val folderPath: String = "",
    /** 加入媒体库的时间（秒）。组封面取「最近加入、带封面的那首」，对齐 PC getLocalCoverUrl。 */
    val dateAddedSeconds: Long = 0,
) {
    val displaySubtitle: String
        get() = if (artist.isBlank()) album else artist
}
