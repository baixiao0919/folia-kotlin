package dev.folia.player.ui.screen.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.folia.data.online.login.OnlinePlaylistClients
import dev.folia.data.online.login.ProviderPlaylistTrack
import dev.folia.player.state.home.HomeCard
import dev.folia.player.state.home.onlineProviderLabel
import dev.folia.player.ui.kit.FoliaEmptyState
import dev.folia.player.ui.login.providerIconRes
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 线上歌单的曲目页：首页「歌」那面墙上的线上卡点进来就是这里。
 *
 * 曲目按「登录的那个平台」去读（`OnlinePlaylistClient.tracks`），读不到就如实说读不到。
 * 播放暂时不接：安卓这边的在线播放还只有酷狗搜索那一条链路，等谱通了再从这里起播。
 */
@HiltViewModel
class OnlineCollectionViewModel @Inject constructor(
    private val clients: OnlinePlaylistClients,
) : ViewModel() {

    var tracks by mutableStateOf<List<ProviderPlaylistTrack>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun load(providerId: String, playlistId: String) {
        viewModelScope.launch {
            loading = true
            error = null
            val client = clients.of(providerId)
            if (client == null) {
                error = "这个平台还没接歌单读取"
                loading = false
                return@launch
            }
            runCatching { client.tracks(playlistId) }
                .onSuccess { tracks = it }
                .onFailure { error = it.message ?: "读取失败" }
            loading = false
        }
    }
}

@Composable
fun OnlineCollectionScreen(
    card: HomeCard,
    onBack: () -> Unit,
    onPlay: (dev.folia.domain.model.OnlineSong) -> Unit = {},
    preparingTitle: String? = null,
    onlineError: String? = null,
    viewModel: OnlineCollectionViewModel = hiltViewModel(),
) {
    val colors = FoliaTheme.colors
    val providerId = card.onlineProvider.orEmpty()
    val playlistId = card.onlinePlaylistId.orEmpty()

    LaunchedEffect(providerId, playlistId) {
        if (providerId.isNotBlank()) viewModel.load(providerId, playlistId)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = FoliaSpacing.md, vertical = FoliaSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "返回",
                color = colors.accent,
                fontSize = 13.sp,
                modifier = Modifier.padding(end = 12.dp).clickable { onBack() },
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.name,
                    color = colors.onSurface,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${onlineProviderLabel(providerId)} · ${viewModel.tracks.size} 首",
                    color = colors.textTertiary,
                    fontSize = 12.sp,
                )
            }
            Box(
                modifier = Modifier.size(28.dp).clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                val icon = providerIconRes(providerId)
                if (icon != null) {
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(icon),
                        contentDescription = onlineProviderLabel(providerId),
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                    )
                }
            }
        }

        if (preparingTitle != null) {
            Text(
                text = "正在准备「$preparingTitle」…",
                color = colors.textTertiary,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = FoliaSpacing.md, vertical = 4.dp),
            )
        }
        if (onlineError != null) {
            Text(
                text = onlineError,
                color = colors.textTertiary,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = FoliaSpacing.md, vertical = 4.dp),
            )
        }
        when {
            viewModel.loading -> FoliaEmptyState(message = "正在读歌单…", modifier = Modifier.fillMaxSize())
            viewModel.error != null -> FoliaEmptyState(
                message = viewModel.error ?: "读取失败",
                modifier = Modifier.fillMaxSize(),
            )
            viewModel.tracks.isEmpty() -> FoliaEmptyState(
                message = "这个歌单里还没有歌",
                modifier = Modifier.fillMaxSize(),
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = FoliaSpacing.md, end = FoliaSpacing.md, bottom = FoliaSpacing.xl,
                ),
                horizontalArrangement = Arrangement.spacedBy(FoliaSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(FoliaSpacing.md),
            ) {
                itemsIndexed(viewModel.tracks, key = { index, track -> "$index-${track.id}" }) { index, track ->
                    // 墙上的曲目格：封面 + 序号徽标 + 歌名 + 歌手（对照 sonnet bravaisProjection 的 track 项）。
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                // 点墙上的一格 = 播这一首（在线歌走「解析地址 → 落缓存 → 起播」那条链路）。
                                onPlay(
                                    dev.folia.domain.model.OnlineSong(
                                        id = track.id,
                                        name = track.title,
                                        artists = track.artist.split("/").mapNotNull { name ->
                                            name.trim().takeIf { it.isNotBlank() }
                                                ?.let { dev.folia.domain.model.OnlineArtist(name = it) }
                                        },
                                        album = track.album.takeIf { it.isNotBlank() }?.let {
                                            dev.folia.domain.model.OnlineAlbum(name = it)
                                        },
                                        sourceRef = dev.folia.domain.model.PlaybackSourceRef.Online(
                                            providerId = providerId,
                                            mediaId = track.id,
                                        ),
                                    ),
                                )
                            },
                    ) {
                        val cover by produceState<android.graphics.Bitmap?>(null, track.coverUrl) {
                            value = track.coverUrl?.let { url ->
                                runCatching { dev.folia.player.ui.feature.bravais.OnlineCoverCache.load(providerId, url) }.getOrNull()
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.card),
                        ) {
                            cover?.let {
                                Image(
                                    bitmap = it.asImageBitmap(),
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Text(
                                text = (index + 1).toString(),
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                        Text(
                            text = track.title,
                            color = colors.onSurface,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Text(
                            text = track.artist.ifBlank { "未知歌手" },
                            color = colors.textTertiary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
