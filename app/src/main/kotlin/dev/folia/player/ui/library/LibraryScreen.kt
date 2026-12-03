package dev.folia.player.ui.library

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.model.Track
import dev.folia.player.ui.PlayerViewModel
import dev.folia.player.ui.kit.FoliaCover
import dev.folia.player.ui.kit.FoliaEmptyState
import dev.folia.player.ui.kit.FoliaLoadingState
import dev.folia.player.ui.kit.FoliaTextButton
import dev.folia.player.ui.kit.sampleCoverFor
import dev.folia.player.ui.player.FloatingPlayerControls
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType
import dev.folia.player.ui.util.formatTime

/**
 * 曲库首页（临时形态，阶段三替换为 grid 墙面）。
 * 只做投影与接线：数据来自 ViewModel，播放动作走回调，页面不持有业务状态。
 * 自绘墙面（CardWall/SeamRail）已按 D3 删除，此处用原生 LazyColumn 承接曲目。
 */
@Composable
fun LibraryScreen(
    viewModel: PlayerViewModel = hiltViewModel(),
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val permission = remember { audioPermission() }
    var granted by remember { mutableStateOf(hasPermission(context, permission)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (ok) viewModel.refreshLibrary()
    }

    LaunchedEffect(granted) {
        if (granted) viewModel.refreshLibrary() else launcher.launch(permission)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = FoliaTheme.colors.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            LibraryHeader(
                trackCount = tracks.size,
                scanning = scanning,
                onOpenSettings = onOpenSettings,
                onOpenSearch = onOpenSearch,
            )

            Box(modifier = Modifier.weight(1f)) {
                when {
                    !granted -> FoliaEmptyState(
                        message = "需要读取媒体库权限才能显示本地音乐",
                        actionLabel = "重新授权",
                        onAction = { launcher.launch(permission) },
                    )
                    tracks.isEmpty() && scanning -> FoliaLoadingState(label = "正在扫描媒体库…")
                    tracks.isEmpty() -> FoliaEmptyState(
                        message = "媒体库里没有找到音乐",
                        actionLabel = "重新扫描",
                        onAction = viewModel::refreshLibrary,
                    )
                    else -> TrackList(
                        tracks = tracks,
                        currentIndex = snapshot.queueIndex,
                        onSelect = { index ->
                            viewModel.playAt(index)
                            onOpenPlayer()
                        },
                        loadCover = viewModel::loadCover,
                    )
                }
            }

            FloatingPlayerControls(
                track = snapshot.currentTrack,
                snapshot = snapshot,
                loadCover = viewModel::loadCover,
                onToggle = viewModel::togglePlayback,
                onNext = viewModel::next,
                onPrevious = viewModel::previous,
                onSeek = viewModel::seekTo,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onShuffle = viewModel::shuffle,
                onOpenPlayer = onOpenPlayer,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(FoliaSpacing.sm),
            )
        }
    }
}

@Composable
private fun LibraryHeader(
    trackCount: Int,
    scanning: Boolean,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = FoliaSpacing.lg, vertical = FoliaSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Folia",
                color = FoliaTheme.colors.primary,
                fontSize = FoliaType.headline,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (scanning) "正在扫描媒体库…" else "$trackCount 首曲目",
                color = FoliaTheme.colors.textSecondary,
                fontSize = FoliaType.hint,
            )
        }
        FoliaTextButton(text = "搜索", onClick = onOpenSearch)
        FoliaTextButton(text = "设置", onClick = onOpenSettings)
    }
}

@Composable
private fun TrackList(
    tracks: List<Track>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    loadCover: suspend (Long, Int) -> android.graphics.Bitmap?,
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
            TrackRow(
                track = track,
                isCurrent = index == currentIndex,
                onClick = { onSelect(index) },
                loadCover = loadCover,
            )
        }
    }
}

@Composable
private fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    loadCover: suspend (Long, Int) -> android.graphics.Bitmap?,
) {
    val colors = FoliaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isCurrent) colors.fill else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = FoliaSpacing.lg, vertical = FoliaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FoliaCover(
            key = track.albumId,
            load = { loadCover(track.albumId, 48) },
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(FoliaRadius.sm)),
            contentDescription = track.title,
            placeholder = sampleCoverFor(track.albumId),
        )
        Spacer(Modifier.width(FoliaSpacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isCurrent) colors.accent else colors.primary,
                fontSize = FoliaType.rowEmphasis,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.displaySubtitle,
                color = colors.textSecondary,
                fontSize = FoliaType.hint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = formatTime(track.durationMs),
            color = colors.textTertiary,
            fontSize = FoliaType.tag,
        )
    }
}

private fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
