package dev.folia.domain.model

/**
 * 本地歌单（G7）。只存曲目 ID 的有序列表，曲目本体仍从曲库解析——
 * 这样曲库重扫、文件移动后歌单指向不会变成「悬空对象」，只丢一条 ID 引用。
 */
data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<String>,
)
