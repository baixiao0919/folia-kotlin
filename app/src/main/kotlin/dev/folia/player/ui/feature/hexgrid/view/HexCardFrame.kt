package dev.folia.player.ui.feature.hexgrid.view

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import dev.folia.player.ui.feature.hexgrid.geometry.HexFrameOptions
import dev.folia.player.ui.feature.hexgrid.geometry.HexGridCoord
import dev.folia.player.ui.feature.hexgrid.geometry.HexWallLayout
import dev.folia.player.ui.feature.hexgrid.geometry.computeHexCardFrame
import dev.folia.player.ui.feature.hexgrid.state.HexCoverCache
import dev.folia.player.ui.feature.hexgrid.state.HexGridCameraState
import kotlin.math.roundToInt

/**
 * 单卡渲染帧的 Compose 封装（契约 10 号 §6「渲染循环」的 Compose 等价实现）：
 *
 * - 帧值由纯函数 [computeHexCardFrame] 直接算出（§13.4 门禁：禁止在 Composable 里重写公式）；
 * - **offset / graphicsLayer 内延迟读取**相机位移：拖拽帧只触发 placement + draw，不触发重组；
 * - zIndex 是 50 档整数离散值，单独派生，只在整数变化时才重组；
 * - 可见窗口由 HexGridView 的可见下标（renderedIndexes 等价物）控制，窗口外不挂载。
 */
@Composable
internal fun HexCardFrame(
    coord: HexGridCoord,
    item: HexGridItemUi,
    layout: HexWallLayout,
    frameOptions: HexFrameOptions,
    camera: HexGridCameraState,
    cache: HexCoverCache,
    containerCenterX: Float,
    containerCenterY: Float,
    isFocused: Boolean,
    layoutMode: PolaroidLayout,
    onCenter: () -> Unit,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardWidth: Dp = with(LocalDensity.current) { layout.box.cardWidth.toDp() }
    val cardHeight: Dp = with(LocalDensity.current) { layout.box.cardHeight.toDp() }

    // 每卡帧（derivedStateOf：读相机位移，结构相等去重）。
    val frameState = remember(coord, frameOptions, camera) {
        derivedStateOf {
            computeHexCardFrame(
                coord = coord,
                dragX = camera.dragX,
                dragY = camera.dragY,
                options = frameOptions,
            )
        }
    }
    // zIndex 整数离散（§4.2：中心 50 → 远端 1）：只在整数变化时触发重组。
    val zIndexState = remember(frameState) { derivedStateOf { frameState.value.zIndex } }

    Box(
        modifier = modifier
            .offset {
                // 延迟读取：只触发 placement pass，不触发重组（§6 性能关键）。
                val frame = frameState.value
                IntOffset(
                    (containerCenterX + frame.centerX - layout.box.cardWidth / 2f).roundToInt(),
                    (containerCenterY + frame.centerY - layout.box.cardHeight / 2f).roundToInt(),
                )
            }
            .zIndex(zIndexState.value.toFloat())
            .graphicsLayer {
                val frame = frameState.value
                scaleX = frame.scale
                scaleY = frame.scale
                alpha = frame.opacity
                // §9.2 transformOrigin: center center；perspective 1200px 仅 morph 转场用，一期不实现。
                transformOrigin = TransformOrigin.Center
            },
    ) {
        PolaroidCard(
            item = item,
            layout = layoutMode,
            cardWidth = cardWidth,
            cardHeight = cardHeight,
            cache = cache,
            isFocused = isFocused,
            onCenter = onCenter,
            onSelect = onSelect,
        )
    }
}
