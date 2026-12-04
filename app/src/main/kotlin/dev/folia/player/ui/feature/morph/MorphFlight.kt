package dev.folia.player.ui.feature.morph

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.folia.domain.model.GridMorph
import dev.folia.player.ui.theme.LocalReducedMorph
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * grid 移形换影（契约 18 号 §4.5 D9）：首页卡片的封面从原位置飞到集合页的那张卡上。
 *
 * 原生端没有 DOM 的 `getBoundingClientRect` 跨页共享，所以等价物是：
 * - 起飞点：[MorphFlightController.launch] 带上的**实测**卡片矩形（`boundsInRoot`）；
 * - 落点：集合页把网格容器的实测矩形交给 [MorphFlightController.land]，取其中央一张卡的位置；
 * - 目标在观察窗（[GridMorph.OBSERVATION_WINDOW_MS]，450ms）内没出现时，按起飞点同尺寸收尾（不无限等待）。
 *
 * 覆盖层挂在导航根上，**不随页面切换销毁**，所以两屏之间能连起来。
 */
data class MorphFlight(
    val coverAlbumId: Long,
    val from: Rect,
    val to: Rect? = null,
    /** 同一张封面连点两次也要重新起飞。 */
    val sequence: Int = 0,
)

@Stable
class MorphFlightController {
    var flight by mutableStateOf<MorphFlight?>(null)
        private set

    private var sequence = 0

    /** 起飞：记下卡片此刻的屏幕矩形。 */
    fun launch(coverAlbumId: Long, from: Rect) {
        if (from.width <= 0f || from.height <= 0f) return
        sequence += 1
        flight = MorphFlight(coverAlbumId = coverAlbumId, from = from, sequence = sequence)
    }

    /** 落地：集合页报告网格容器的矩形，取中央一张卡。只在有飞行时生效。 */
    fun land(container: Rect) {
        val current = flight ?: return
        if (current.to != null || container.width <= 0f || container.height <= 0f) return
        val side = minOf(container.width, container.height) * CARD_SIDE_RATIO
        val target = Rect(
            left = container.center.x - side / 2f,
            top = container.center.y - side / 2f,
            right = container.center.x + side / 2f,
            bottom = container.center.y + side / 2f,
        )
        flight = current.copy(to = target)
    }

    fun clear(sequence: Int) {
        if (flight?.sequence == sequence) flight = null
    }
}

/** 网格里中央那张卡的边长 ≈ 容器短边的这个比例（fullBleed 卡在手机上的实测值）。 */
private const val CARD_SIDE_RATIO = 0.42f

/** 飞行时长（与 18 号 §4.5 的级联同属一次转场；比级联略短，先落位再让网格浮入）。 */
private const val FLIGHT_MS = 460

private val FlightEase = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

val LocalMorphFlight = compositionLocalOf<MorphFlightController?> { null }

/**
 * 覆盖层：一张封面从 [MorphFlight.from] 补间到 [MorphFlight.to]。
 * 目标未到时先原地停住（最多 [GridMorph.OBSERVATION_WINDOW_MS]），拿到目标再飞。
 */
@Composable
fun MorphFlightOverlay(
    controller: MorphFlightController,
    loadCover: suspend (Long, Int) -> Bitmap?,
    modifier: Modifier = Modifier,
) {
    val flight = controller.flight ?: return
    val reducedMorph = LocalReducedMorph.current
    val progress = remember(flight.sequence) { Animatable(0f) }
    val cover by produceState<Bitmap?>(initialValue = null, key1 = flight.coverAlbumId) {
        value = if (flight.coverAlbumId >= 0) loadCover(flight.coverAlbumId, 512) else null
    }

    LaunchedEffect(flight.sequence, reducedMorph) {
        if (reducedMorph) {
            progress.snapTo(1f)
            controller.clear(flight.sequence)
            return@LaunchedEffect
        }
        // 观察窗：等集合页把落点交上来（页面刚组合，通常 1~2 帧内到）。
        var waited = 0L
        while (controller.flight?.to == null && waited < GridMorph.OBSERVATION_WINDOW_MS) {
            delay(OBSERVE_STEP_MS)
            waited += OBSERVE_STEP_MS
        }
        progress.animateTo(1f, tween(FLIGHT_MS, easing = FlightEase))
        controller.clear(flight.sequence)
    }

    // 落点还没到时停在起飞点（t=0），到了再飞。
    val target = controller.flight?.to ?: flight.from
    val t = progress.value
    val density = LocalDensity.current
    val left = flight.from.left + (target.left - flight.from.left) * t
    val top = flight.from.top + (target.top - flight.from.top) * t
    val width = flight.from.width + (target.width - flight.from.width) * t
    val height = flight.from.height + (target.height - flight.from.height) * t

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                .size(with(density) { width.toDp() }, with(density) { height.toDp() })
                .clip(RoundedCornerShape((16f * (1f - t) + 10f * t).dp))
                .background(Color.Black.copy(alpha = 0.08f)),
        ) {
            val bitmap = cover
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

private const val OBSERVE_STEP_MS = 16L
