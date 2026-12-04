package dev.folia.player.ui.screen.home

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.model.BravaisSeamLevel
import dev.folia.domain.model.BravaisSeamSpec
import dev.folia.domain.model.BravaisSurface
import dev.folia.domain.model.LibraryWallLook
import dev.folia.domain.model.Track
import dev.folia.player.state.home.HomeCard
import dev.folia.player.ui.feature.bravais.BravaisCardUi
import dev.folia.player.ui.feature.bravais.BravaisSeam
import dev.folia.player.ui.feature.bravais.BravaisSeamActions
import dev.folia.player.ui.feature.bravais.BravaisSeamModel
import dev.folia.player.ui.feature.bravais.BravaisStage
import dev.folia.player.ui.kit.FoliaEmptyState
import dev.folia.player.ui.state.suite.LibraryWallLookViewModel
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.util.formatTime

/**
 * 集合页 · bravais 版本（契约 13 号 §7）。
 *
 * **点歌单不切主题**：这一屏仍是 bravais 的墙，只是从 home 层翻到 collection 层，
 * 整层倾斜 −4°（[BravaisSurface.COLLECTION]）。缝从书脊展开成完整信息条，标题是歌单名。
 *
 * 与 grid 的 [CollectionScreen] 并列：两者只共享 `card / tracks / onBack / onPlay` 这组参数，
 * 谁也不 import 谁的内部实现。
 */
@Composable
fun BravaisCollectionScreen(
    card: HomeCard,
    tracks: List<Track>,
    loadCover: suspend (Long, Int) -> Bitmap?,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onOpenPlayer: () -> Unit,
    wallLookViewModel: LibraryWallLookViewModel = hiltViewModel(),
) {
    val wallLook by wallLookViewModel.state.collectAsStateWithLifecycle()
    val resolved = remember(card.trackIds, tracks) {
        card.trackIds.mapNotNull { id -> tracks.firstOrNull { it.id == id } }
    }
    val items = remember(resolved) { resolved.mapIndexed { index, track -> track.toBravaisUi(index) } }
    val density = LocalDensity.current.density

    var levelOverride by rememberSaveable { mutableStateOf(-1) }

    BackHandler(onBack = onBack)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FoliaTheme.colors.background),
    ) {
        if (resolved.isEmpty()) {
            FoliaEmptyState(
                message = "这个歌单还没有曲目",
                actionLabel = null,
                onAction = onBack,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val widthDp = constraints.maxWidth / density
                val autoLevel = BravaisSeamSpec.defaultLevel(widthDp)
                val level = if (levelOverride < 0) autoLevel else BravaisSeamLevel.entries[levelOverride]
                val totalMs = resolved.sumOf { it.durationMs }

                BravaisStage(
                    items = items,
                    look = wallLook,
                    loadCover = loadCover,
                    onSelectItem = { selected ->
                        val index = items.indexOfFirst { it.id == selected.id }
                        if (index >= 0) onPlay(resolved, index)
                    },
                    surface = BravaisSurface.COLLECTION,
                    seamLevel = level,
                    modifier = Modifier.fillMaxSize(),
                    seamLabel = card.name,
                    seam = {
                        BravaisSeam(
                            model = BravaisSeamModel(
                                variant = BravaisSeamSpec.variant(BravaisSurface.COLLECTION, level),
                                title = card.name,
                                meta = "${resolved.size} 首 · ${formatTime(totalMs)}",
                            ),
                            actions = BravaisSeamActions(
                                onBack = onBack,
                                onToggleLevel = {
                                    levelOverride = when (level) {
                                        BravaisSeamLevel.FULL -> BravaisSeamLevel.SPINE.ordinal
                                        else -> BravaisSeamLevel.FULL.ordinal
                                    }
                                },
                                onPlay = { onPlay(resolved, 0) },
                                onShuffle = { onPlay(resolved.shuffled(), 0) },
                            ),
                            compact = level == BravaisSeamLevel.SPINE,
                            bottomInset = if (level == BravaisSeamLevel.SPINE) 84.dp else 96.dp,
                            seeThrough = wallLook.look != LibraryWallLook.SOLID,
                            seamClear = wallLook.seamClear,
                        )
                    },
                )
            }

            HomePlayerBar(
                onOpenPlayer = onOpenPlayer,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = FoliaSpacing.md, vertical = FoliaSpacing.sm),
            )
        }
    }
}

/** 曲目 → 磁贴：角标是时长，标题是曲名，副标题是歌手。 */
private fun Track.toBravaisUi(index: Int): BravaisCardUi = BravaisCardUi(
    // 同一张专辑里可能有同名曲：下标进 id，磁贴的 key 才唯一。
    id = "$id#$index",
    name = title,
    subtitle = displaySubtitle,
    tag = formatTime(durationMs),
    coverAlbumId = albumId,
    trackCount = 1,
)
