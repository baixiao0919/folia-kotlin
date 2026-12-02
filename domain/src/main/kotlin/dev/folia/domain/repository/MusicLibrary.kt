package dev.folia.domain.repository

import dev.folia.domain.model.Track

/**
 * 音乐库读取契约。
 * 实现可以是 MediaStore、SAF 目录、DLNA 甚至测试假件——UI 只看见 List<Track>。
 */
interface MusicLibrary {
    suspend fun loadTracks(): List<Track>
}
