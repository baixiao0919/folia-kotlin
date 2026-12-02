package dev.folia.player.ui.wall

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.folia.domain.model.PlaybackSnapshot
import dev.folia.domain.model.PlaybackStatus
import dev.folia.domain.model.Track

/**
 * 曲库首页。
 *
 * 结构照上游 folia-sonnet 的 bravais 首页：
 *  - 一整面错落封面墙（[CardWall]）+ 从墙里裂开的缝（[SeamRail]）
 *  - 底部迷你播放条
 *  - 登录面板（纯 UI，不接平台接口）
 *
 * 这里只做投影与接线：数据来自 [tracks]，播放动作走回调，页面本身不持有业务状态。
 */
@Composable
fun LibraryScreen(
    tracks: List<Track>,
    snapshot: PlaybackSnapshot,
    accent: Color,
    isDark: Boolean,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenTone: () -> Unit,
    onOpenPlayer: () -> Unit,
    onTogglePlayback: () -> Unit,
    onSeek: (Long) -> Unit,
    onPickTrack: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 一级页签：上游 HomeViewTab 的七个，短形取首字（歌 / 推 / 专 / 本 / A / 听 / 模）。
    val tabs = remember {
        listOf(
            SeamTab("歌单", "歌"),
            SeamTab("推荐", "推"),
            SeamTab("专辑", "专"),
            SeamTab("本地", "本"),
            SeamTab("歌手", "A"),
            SeamTab("听歌", "听"),
            SeamTab("模式", "模"),
        )
    }
    var activeTab by remember { mutableIntStateOf(0) }
    var showLogin by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf<SlotHit?>(null) }
    // 0 书脊 64 / 1 窄缝 120 / 2 完整信息条 300
    var seamLevel by remember { mutableIntStateOf(0) }
    val seamWidthDp = when (seamLevel) {
        0 -> 64f
        1 -> 120f
        else -> 300f
    }
    val camera = remember { WallCameraState() }

    val items = remember(tracks, activeTab, snapshot.currentTrack?.id) {
        buildWallItems(tracks, activeTab, snapshot.currentTrack?.id)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val viewW = constraints.maxWidth.toFloat()
        val density = LocalDensity.current
        val metrics = remember { WallMetrics() }
        val seamPx = with(density) { seamWidthDp.dp.toPx() }

        CardWall(
            items = items,
            flipKey = activeTab,
            accent = accent,
            isDark = isDark,
            camera = camera,
            seamOpenWidthDp = seamWidthDp,
            focused = focused,
            onTapSlot = { hit ->
                focused = hit
            },
            onDoubleTapSlot = { hit ->
                focused = null
                tracks.firstOrNull { it.id == hit.item.id }?.let(onPickTrack)
            },
        )

        // 缝栏：位置与墙共用同一份相机，永远不会脱开。
        if (camera.isReady) {
            SeamRail(
                widthDp = seamWidthDp,
                tabs = tabs,
                activeTab = activeTab,
                onSelectTab = { index ->
                    if (index != activeTab) {
                        activeTab = index
                        focused = null
                    }
                },
                onBack = onOpenSettings,
                onLogin = { showLogin = true },
                onSearch = onOpenSearch,
                onSettings = onOpenSettings,
                onGrid = { activeTab = 2; focused = null },
                onMore = onOpenTone,
                onExpand = { seamLevel = (seamLevel + 1) % 3 },
                accountName = null,
                accent = accent,
                isDark = isDark,
                modifier = Modifier.offset {
                    val layout = WallGeometry.seamLayout(
                        cameraX = camera.x,
                        anchorX = camera.anchorX,
                        scale = camera.scale,
                        openWidth = seamPx,
                        viewWidth = viewW,
                        m = metrics,
                    )
                    IntOffset(layout.left.toInt(), 0)
                },
            )
        }

        MiniPlayer(
            title = snapshot.currentTrack?.title,
            positionMs = snapshot.positionMs,
            durationMs = snapshot.durationMs,
            isPlaying = snapshot.status == PlaybackStatus.PLAYING,
            accent = accent,
            isDark = isDark,
            onToggle = onTogglePlayback,
            onSeek = onSeek,
            onOpenTone = onOpenTone,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 14.dp),
        )

        AnimatedVisibility(
            visible = showLogin,
            enter = fadeIn() + scaleIn(initialScale = 0.96f),
            exit = fadeOut() + scaleOut(targetScale = 0.97f),
        ) {
            LoginSheet(accent = accent, onDismiss = { showLogin = false })
        }
    }
}

/**
 * 把曲目投影成墙上的海报。
 *
 * 墙上重复是常态（块场本身是无限的），所以条目按 tab 聚合而不是逐首铺。
 */
private fun buildWallItems(tracks: List<Track>, tab: Int, currentId: String?): List<WallItem> {
    if (tracks.isEmpty()) {
        return listOf(
            WallItem("empty", "空曲库", "扫描本地音乐后显示", "歌单", 240),
        )
    }
    val hue = { index: Int -> (index * 47 + 18) % 360 }

    fun collection(title: String, subtitle: String, badge: String, special: Boolean, index: Int) =
        WallItem("group:$title", title, subtitle, badge, hue(index), isSpecial = special)

    return when (tab) {
        2 -> tracks.groupBy { it.album.ifBlank { "未知专辑" } }
            .entries.toList()
            .mapIndexed { i, e ->
                collection(e.key, "${e.value.size} 首 · 专辑", "专辑", i == 0, i)
            }

        3 -> tracks.groupBy { it.album.ifBlank { "未分类" } }
            .entries.toList()
            .mapIndexed { i, e ->
                collection(e.key, "${e.value.size} 首 · 文件夹", "文件夹", false, i + 3)
            }

        4 -> tracks.groupBy { it.artist.ifBlank { "未知歌手" } }
            .entries.toList()
            .mapIndexed { i, e ->
                collection(e.key, "${e.value.size} 首 · 歌手", "歌手", i == 0, i + 5)
            }

        1 -> listOf(
            collection("每日推荐", "为你挑选 · 歌单", "歌单", true, 0),
            collection("推荐歌单", "根据口味 · 歌单", "歌单", false, 1),
            collection("排行榜", "热歌榜 · 歌单", "歌单", false, 2),
            collection("私人 FM", "随心听 · 电台", "电台", true, 3),
            collection("新歌速递", "本周上新 · 歌单", "歌单", false, 4),
            collection("回忆", "经典 · 歌单", "歌单", false, 5),
        )

        5 -> listOf(
            collection("听歌识曲", "哼一段就能找到", "识曲", true, 6),
            collection("私人 FM", "随心听 · 电台", "电台", false, 3),
            collection("每日推荐", "为你挑选 · 歌单", "歌单", false, 0),
            collection("排行榜", "热歌榜 · 歌单", "歌单", false, 2),
        )

        6 -> listOf(
            collection("全部歌曲", "${tracks.size} 首 · 歌单", "歌单", true, 6),
            collection("最近播放", "刚听过 · 歌单", "歌单", false, 1),
            collection("我喜欢的", "收藏 · 歌单", "歌单", false, 0),
            collection("音乐云盘", "云端 · 歌单", "歌单", false, 4),
        )

        else -> buildList {
            add(collection("我喜欢的", "收藏 · 歌单", "歌单", true, 0))
            add(collection("最近播放", "刚听过 · 歌单", "歌单", false, 1))
            add(collection("每日推荐", "为你挑选 · 歌单", "歌单", false, 2))
            add(collection("私人 FM", "随心听 · 电台", "电台", true, 3))
            add(collection("音乐云盘", "云端 · 歌单", "歌单", false, 4))
            add(collection("回忆", "经典 · 歌单", "歌单", false, 5))
            add(collection("全部歌曲", "${tracks.size} 首 · 歌单", "歌单", false, 6))
            add(collection("舒服", "轻听 · 歌单", "歌单", false, 7))
            // 再补几张单曲卡，让墙的内容更接近真实的"铺满"。
            tracks.take(24).forEachIndexed { i, track ->
                add(
                    WallItem(
                        id = track.id,
                        title = track.title.ifBlank { "未命名" },
                        subtitle = track.artist.ifBlank { "未知歌手" },
                        badge = "单曲",
                        hue = hue(i + 9),
                        isCurrent = track.id == currentId,
                    )
                )
            }
        }
    }
}
