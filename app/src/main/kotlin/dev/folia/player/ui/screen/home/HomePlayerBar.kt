package dev.folia.player.ui.screen.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.player.ui.PlayerViewModel
import dev.folia.player.ui.player.FloatingPlayerControls

/**
 * 底部播放条（业务组件，不属于任何一套 suite）。
 *
 * 抽成独立 composable 的唯一理由：grid 与 bravais 都要放它，但摆放方式不同
 * （grid 跟在内容列末尾，bravais 是悬浮在墙上的胶囊）。组件本身只认播放器状态，
 * 不认 suite——这正是「允许的共享」与「禁止的耦合」的分界线。
 */
@Composable
fun HomePlayerBar(
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playerViewModel: PlayerViewModel = hiltViewModel()
    val snapshot by playerViewModel.snapshot.collectAsStateWithLifecycle()
    FloatingPlayerControls(
        track = snapshot.currentTrack,
        snapshot = snapshot,
        loadCover = playerViewModel::loadCover,
        onToggle = playerViewModel::togglePlayback,
        onNext = playerViewModel::next,
        onPrevious = playerViewModel::previous,
        onSeek = playerViewModel::seekTo,
        onCycleRepeat = playerViewModel::cycleRepeatMode,
        onShuffle = playerViewModel::shuffle,
        onOpenPlayer = onOpenPlayer,
        modifier = modifier,
    )
}
