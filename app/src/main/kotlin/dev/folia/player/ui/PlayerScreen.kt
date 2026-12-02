package dev.folia.player.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.model.PlaybackSnapshot
import dev.folia.domain.model.PlaybackStatus
import dev.folia.domain.model.Track

/**
 * 基础可用阶段的界面：曲库列表 + 正在播放栏。
 * 视觉层（Vulkan 舞台/MSDF 歌词）在阶段 5 替换本文件即可，不动其他任何模块。
 */
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel = hiltViewModel(),
    onOpenTone: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val volume by viewModel.volume.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val permission = remember { audioPermission() }
    var granted by remember { mutableStateOf(hasPermission(context, permission)) }
    var logText by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (ok) viewModel.refreshLibrary()
    }

    LaunchedEffect(granted) {
        if (granted) viewModel.refreshLibrary() else launcher.launch(permission)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            Header(
                trackCount = tracks.size,
                scanning = scanning,
                onOpenTone = onOpenTone,
                onShowLog = { logText = viewModel.diagnostics() },
                onBack = onBack,
            )

            Box(modifier = Modifier.weight(1f)) {
                when {
                    !granted -> EmptyHint("需要读取媒体库权限才能显示本地音乐", "重新授权") {
                        launcher.launch(permission)
                    }
                    tracks.isEmpty() && !scanning -> EmptyHint("媒体库里没有找到音乐", "重新扫描") {
                        viewModel.refreshLibrary()
                    }
                    else -> TrackList(
                        tracks = tracks,
                        currentIndex = snapshot.queueIndex,
                        currentPlaying = snapshot.status == PlaybackStatus.PLAYING,
                        onSelect = viewModel::playAt,
                    )
                }
            }

            NowPlayingBar(
                snapshot = snapshot,
                volume = volume,
                onToggle = viewModel::togglePlayback,
                onNext = viewModel::next,
                onPrevious = viewModel::previous,
                onSeek = viewModel::seekTo,
                onVolume = viewModel::setVolume,
            )
        }
    }

    logText?.let { text ->
        LogDialog(text = text, onDismiss = { logText = null })
    }
}

@Composable
private fun Header(
    trackCount: Int,
    scanning: Boolean,
    onOpenTone: () -> Unit,
    onShowLog: () -> Unit,
    onBack: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 12.dp, top = 32.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Folia",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = if (scanning) "正在扫描媒体库…" else "$trackCount 首曲目",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // 出问题时第一件事是取证：入口放在最显眼的地方，且不依赖 adb
        TextButton(onClick = onBack) { Text("曲库") }
        TextButton(onClick = onOpenTone) { Text("调音") }
        TextButton(onClick = onShowLog) { Text("日志") }
    }
}

@Composable
private fun LogDialog(text: String, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("引擎日志") },
        text = {
            Box(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    clipboard.setText(AnnotatedString(text))
                    Toast.makeText(context, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
            ) { Text("复制") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun TrackList(
    tracks: List<Track>,
    currentIndex: Int,
    currentPlaying: Boolean,
    onSelect: (Int) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
            TrackRow(
                track = track,
                isCurrent = index == currentIndex,
                isPlaying = index == currentIndex && currentPlaying,
                onClick = { onSelect(index) },
            )
        }
    }
}

@Composable
private fun TrackRow(track: Track, isCurrent: Boolean, isPlaying: Boolean, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(
                if (isCurrent) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f) else Color.Transparent,
            )
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) accent else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatDuration(track.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = track.displaySubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isPlaying) {
                Text(
                    text = "▶",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
}

@Composable
private fun NowPlayingBar(
    snapshot: PlaybackSnapshot,
    volume: Float,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolume: (Float) -> Unit,
) {
    val track = snapshot.currentTrack
    Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track?.title ?: "未在播放",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            snapshot.message.isNotEmpty() -> snapshot.message
                            track != null -> track.displaySubtitle
                            else -> statusText(snapshot)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (snapshot.message.isNotEmpty()) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${formatDuration(snapshot.positionMs)} / ${formatDuration(snapshot.durationMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SeekBar(snapshot = snapshot, onSeek = onSeek)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onPrevious) { Text("上一首") }
                OutlinedButton(onClick = onToggle) {
                    Text(
                        when (snapshot.status) {
                            PlaybackStatus.PLAYING -> "暂停"
                            PlaybackStatus.ERROR -> "出错"
                            else -> "播放"
                        },
                    )
                }
                TextButton(onClick = onNext) { Text("下一首") }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "${snapshot.latencyMs} ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "音量",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Slider(
                    value = volume,
                    onValueChange = onVolume,
                    valueRange = 0f..1f,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SeekBar(snapshot: PlaybackSnapshot, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging ?: snapshot.progress
    Column {
        Slider(
            value = shown,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                val ratio = dragging
                if (ratio != null && snapshot.durationMs > 0) onSeek((ratio * snapshot.durationMs).toLong())
                dragging = null
            },
            valueRange = 0f..1f,
        )
        if (snapshot.xruns > 0) {
            Text(
                text = "断流 ${snapshot.xruns} 次",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun EmptyHint(message: String, action: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(onClick = onClick) { Text(action) }
    }
}

private fun statusText(snapshot: PlaybackSnapshot): String = when (snapshot.status) {
    PlaybackStatus.IDLE -> "空闲"
    PlaybackStatus.PREPARING -> "准备中"
    PlaybackStatus.PLAYING -> "播放中"
    PlaybackStatus.PAUSED -> "已暂停"
    PlaybackStatus.ENDED -> "播放完毕"
    PlaybackStatus.ERROR -> "无法播放这个文件"
}

private fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

private fun formatDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
