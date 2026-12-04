package dev.folia.player.ui.feature.playerpanel

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Input
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 播放页面板页签全集（契约 20 号 §4.3 / 17 号 §2）。
 *
 * 顺序与 sonnet `UnifiedPanel.tsx` 一致。在线音源（Navidrome）整块回退，
 * 对应页签一并移除——留一个永远进不去的入口比没有更糟。
 */
enum class PanelTab(
    val label: String,
    val icon: ImageVector,
    /** 内容少的页签：矮而宽时摊宽上限 392 而非 560。 */
    val narrow: Boolean = false,
) {
    COVER("封面", Icons.Filled.Album, narrow = true),
    CONTROLS("控制", Icons.Filled.Tune),
    QUEUE("播放列表", Icons.Filled.QueueMusic),
    NOTE("便签", Icons.Filled.EditNote),
    CONSOLE("混音台", Icons.Filled.GraphicEq),
    EQUALIZER("均衡器", Icons.Filled.Equalizer),
    ACCOUNT("音质", Icons.Filled.VolumeUp, narrow = true),
    LOCAL("文件夹", Icons.Filled.Folder, narrow = true),
    SOURCE("来源", Icons.Filled.Input),
    ONLINE_LYRICS("歌词", Icons.Filled.Subtitles, narrow = true),
    AI_DIRECTOR("AI 导演", Icons.Filled.AutoAwesome, narrow = true),
    ;

    companion object {
        fun fromId(id: String?): PanelTab =
            entries.firstOrNull { it.name == id } ?: COVER
    }
}
