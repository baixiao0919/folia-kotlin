package dev.folia.player.ui.feature.home

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.folia.player.state.home.HomeCard
import dev.folia.player.ui.feature.morph.LocalMorphFlight
import dev.folia.player.ui.theme.LocalReducedMorph
import dev.folia.player.ui.theme.FoliaBreakpoint
import dev.folia.player.ui.theme.FoliaCardRail
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 首页网格滑轨（Grid3DSlider.tsx 的 Compose 等价，纯原生组件、无 Canvas）。
 *
 * 行为对齐：
 *  - 横向自由滚动（PC 惯性滚动，不做 snap），两端 edgePadding = (视口宽 − 封面) / 2；
 *  - 滚动中实时计算每张卡 transform：距视口中心 t = dist/600dp，
 *    scale = 1.2 − 0.7t、opacity = 1 − 0.85t（下限 0.15）、上浮 6(1−t)、z 序 10−9t；
 *  - 滚动停止后最近视口中心的卡成为焦点并上报（PC handleScroll 的 closestIndex）；
 *  - 点击非焦点卡 → 平滑滚动带到中心；点击焦点卡 → onSelect（打开集合页）；
 *    不可见卡先跳到附近再平滑居中（同 PC leap 模式的 staging 语义）；
 *  - 底部信息条：焦点卡名（text-2xl bold）+「N 首 · 副标题」。
 *
 * 窗口化渲染交给 LazyRow（PC 的 ±18 手动窗口 / ±12 封面预载由 LazyRow 复用机制覆盖）。
 * 键盘导航 / 滚轮平滑是桌面交互，移动端不适用（差异表 H3）。
 */
@Composable
fun GridSlider(
    cards: List<HomeCard>,
    focusedIndex: Int,
    onFocusedIndexChange: (Int) -> Unit,
    onSelect: (HomeCard, Int) -> Unit,
    loadCover: suspend (Long, Int) -> Bitmap?,
    emptyMessage: String,
    modifier: Modifier = Modifier,
    /** 正在播放的专辑 id：对应卡片勾强调色描边（契约 21 号 §4.3）。 */
    nowPlayingAlbumId: Long? = null,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // coverSize 分档（Grid3DSlider.tsx:301-316）：窄视口 192 / 平板 218 / 平板横屏 312。
        val coverSize = when {
            maxWidth < FoliaBreakpoint.mediumMinDp.dp -> FoliaCardRail.coverCompact
            maxWidth < FoliaBreakpoint.expandedMinDp.dp -> FoliaCardRail.coverRegular
            else -> FoliaCardRail.coverLarge
        }
        val density = LocalDensity.current
        val viewportWidthPx = with(density) { maxWidth.toPx() }
        val coverSizePx = with(density) { coverSize.toPx() }
        val gapPx = with(density) { FoliaCardRail.cardGap.toPx() }
        val edgePaddingPx = ((viewportWidthPx - coverSizePx) / 2f).coerceAtLeast(0f)
        val edgePaddingDp = with(density) { edgePaddingPx.toDp() }
        val transformRangePx = with(density) { FoliaCardRail.transformRange.toPx() }
        val focusLiftPx = with(density) { FoliaCardRail.focusLift.toPx() }

        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        // 移形换影的起飞点：每张卡此刻在根坐标里的矩形（契约 18 号 §4.5 D9）。
        val morph = LocalMorphFlight.current
        val reducedMorph = LocalReducedMorph.current
        val cardBounds = remember { mutableStateMapOf<String, Rect>() }

        // 滚动停止后：最近视口中心的卡成为焦点（PC handleScroll 的 closestIndex）。
        LaunchedEffect(listState, cards.size) {
            snapshotFlow { listState.isScrollInProgress }
                .distinctUntilChanged()
                .collect { scrolling ->
                    if (!scrolling && cards.isNotEmpty()) {
                        closestCardIndex(listState)?.let { onFocusedIndexChange(it) }
                    }
                }
        }

        // 外部焦点变化（页签切换 / 状态恢复）→ 平滑滚动居中；已居中时 no-op。
        LaunchedEffect(focusedIndex, cards.size) {
            if (cards.isEmpty() || listState.isScrollInProgress) return@LaunchedEffect
            val target = focusedIndex.coerceIn(0, cards.size - 1)
            if (closestCardIndex(listState) != target) {
                centerCard(listState, target, edgePaddingPx, viewportWidthPx, coverSizePx, gapPx)
            }
        }

        if (cards.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = emptyMessage,
                    color = FoliaTheme.colors.primary.copy(alpha = 0.4f),
                    fontSize = FoliaType.row,
                    fontWeight = FontWeight.Medium,
                )
            }
        } else {
            LazyRow(
                state = listState,
                // 卡间距（GRID3D_CARD_GAP = 48）；两端 edgePadding 用 contentPadding（同 PC paddingInline）。
                horizontalArrangement = Arrangement.spacedBy(FoliaCardRail.cardGap),
                // 上下 py-24（96px）：给卡片 1.2 倍缩放留出溢出空间，避免与上方 section 页签行重叠。
                contentPadding = PaddingValues(
                    horizontal = edgePaddingDp,
                    vertical = FoliaCardRail.verticalPadding,
                ),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(
                    count = cards.size,
                    key = { index -> cards[index].id },
                    contentType = { "home-card" },
                ) { index ->
                    val card = cards[index]
                    val isFocused = index == focusedIndex.coerceIn(0, cards.size - 1)
                    // z 序跟随缩放曲线（PC zIndex 10−9t）：焦点卡在最上层（LazyRow 默认按 index 叠放）。
                    val itemZ = remember(index) {
                        derivedStateOf {
                            val info = listState.layoutInfo
                            val item = info.visibleItemsInfo.firstOrNull { it.index == index }
                            if (item == null) {
                                0f
                            } else {
                                val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                                val t = (abs(item.offset + item.size / 2f - center) / transformRangePx).coerceIn(0f, 1f)
                                FoliaCardRail.maxZ - FoliaCardRail.zFalloff * t
                            }
                        }
                    }
                    Box(
                        Modifier
                            .zIndex(itemZ.value)
                            .onGloballyPositioned { coords ->
                                cardBounds[card.id] = coords.boundsInRoot()
                            }
                            .graphicsLayer {
                                val info = listState.layoutInfo
                                val item = info.visibleItemsInfo.firstOrNull { it.index == index }
                                if (item == null) {
                                    alpha = 0f
                                } else {
                                    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                                    val dist = abs(item.offset + item.size / 2f - center)
                                    val t = (dist / transformRangePx).coerceIn(0f, 1f)
                                    scaleX = FoliaCardRail.peakScaleCard - (FoliaCardRail.peakScaleCard - FoliaCardRail.minScale) * t
                                    scaleY = scaleX
                                    alpha = maxOf(FoliaCardRail.minOpacity, 1f - FoliaCardRail.opacityFalloff * t)
                                    translationY = -focusLiftPx * (1f - t)
                                }
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (isFocused) {
                                    if (!reducedMorph) {
                                        cardBounds[card.id]?.let { morph?.launch(card.coverAlbumId, it) }
                                    }
                                    onSelect(card, index)
                                } else {
                                    scope.launch {
                                        centerCard(listState, index, edgePaddingPx, viewportWidthPx, coverSizePx, gapPx)
                                    }
                                }
                            },
                    ) {
                        GridCard(
                            card = card,
                            coverSize = coverSize,
                            loadCover = loadCover,
                            isCurrent = nowPlayingAlbumId != null &&
                                card.coverAlbumId >= 0 &&
                                card.coverAlbumId == nowPlayingAlbumId,
                        )
                    }
                }
            }

            // 底部焦点信息条（Grid3DSlider.tsx:897-911）。
            val focusedCard = cards.getOrNull(focusedIndex.coerceIn(0, cards.size - 1))
            if (focusedCard != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = focusedCard.name,
                        color = FoliaTheme.colors.primary,
                        fontSize = FoliaType.homeTitle,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOf(
                            focusedCard.trackCount.takeIf { it > 0 }?.let { "$it 首" },
                            focusedCard.description.takeIf { it.isNotEmpty() && it != focusedCard.name },
                        ).filterNotNull().joinToString(" · "),
                        color = FoliaTheme.colors.secondary,
                        fontSize = FoliaType.cardSubtitle,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

/** 中心距最近的可见卡片 index（PC updateCardTransforms 的 closestIndex）。 */
private fun closestCardIndex(state: LazyListState): Int? {
    val info = state.layoutInfo
    if (info.visibleItemsInfo.isEmpty()) return null
    val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2f
    return info.visibleItemsInfo
        .minByOrNull { abs(it.offset + it.size / 2f - viewportCenter) }
        ?.index
}

/**
 * 把 index 卡带到视口中心。
 * 可见 → 平滑滚动差值；不可见 → 先瞬移到目标（staging）再平滑居中（PC leap 语义）。
 */
private suspend fun centerCard(
    state: LazyListState,
    index: Int,
    edgePaddingPx: Float,
    viewportWidthPx: Float,
    coverSizePx: Float,
    gapPx: Float,
) {
    var item = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (item == null) {
        state.scrollToItem(index)
        item = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    }
    if (item == null) return
    val center = (state.layoutInfo.viewportStartOffset + state.layoutInfo.viewportEndOffset) / 2f
    val delta = item.offset + item.size / 2f - center
    if (abs(delta) > 0.5f) state.animateScrollBy(delta)
}
