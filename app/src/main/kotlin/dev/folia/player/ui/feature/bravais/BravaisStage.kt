package dev.folia.player.ui.feature.bravais

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.folia.domain.model.BravaisFrame
import dev.folia.domain.model.BravaisFrameGeometry
import dev.folia.domain.model.BravaisMetrics
import dev.folia.domain.model.BravaisSeamLevel
import dev.folia.domain.model.BravaisSeamSpec
import dev.folia.domain.model.BravaisSlot
import dev.folia.domain.model.BravaisSurface
import dev.folia.domain.model.BravaisTileKind
import dev.folia.domain.model.BravaisWall
import dev.folia.domain.model.BravaisWorldPoint
import dev.folia.domain.model.LibraryWallLook
import dev.folia.domain.model.LibraryWallLookState
import dev.folia.domain.model.LibraryWallLookRules
import dev.folia.player.ui.kit.FoliaCover
import dev.folia.player.ui.kit.foliaClickable
import dev.folia.player.ui.kit.sampleCoverFor
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaTheme
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * bravais 墙面（契约 12 号 + 13 号 · B10 修正 + 交互修正）。
 *
 * **缝在屏幕正中间**：它开在一条块边界上，锚点左边的 slot 进左半墙、右边的进右半墙，
 * 两半墙各让开半个开口（加半个 gap），缝画在中间。
 *
 * **一个世界层**：块底板与磁贴（卡片）在同一层，共用同一份 transform；卡片就是墙这个 slot 网格里的槽位。
 * 倾斜绕「缝的右缘 + 视口半高」转，两半墙与缝一起转——是同一张纸。
 *
 * **缝骑在世界坐标上**（seamPlan）：拖动墙时锚点不动、相机动，缝在屏幕上跟着移；
 * 靠近视口边缘时开口被挤窄（宽度与内容透明度一起收），出屏即合拢（[BravaisFrame.collapsed]），
 * 屏幕侧边出现一枚竖排标签——点它在当前视口重新裂开。
 *
 * 层序（从后到前）：
 * 1. 背景（实色档的光晕，屏幕固定）；
 * 2. 倾斜层里的左半墙、右半墙；
 * 3. 手势层（拖动平移、点击命中磁贴）；
 * 4. 缝层（**在手势层之上**：缝里的按钮才点得到；缝矩形之外照常拖墙）；
 * 5. 收起时的边缘标签。
 */
@Composable
fun BravaisStage(
    items: List<BravaisCardUi>,
    look: LibraryWallLookState,
    loadCover: suspend (Long, Int) -> Bitmap?,
    onSelectItem: (BravaisCardUi) -> Unit,
    surface: BravaisSurface,
    seamLevel: BravaisSeamLevel,
    modifier: Modifier = Modifier,
    seamLabel: String = "",
    seam: @Composable BoxScope.() -> Unit = {},
) {
    val colors = FoliaTheme.colors
    val density = LocalDensity.current.density

    BoxWithConstraints(modifier = modifier.fillMaxSize().clipToBounds()) {
        val widthDp = constraints.maxWidth / density
        val heightDp = constraints.maxHeight / density
        val scale = remember(widthDp) { BravaisMetrics.scaleFor(widthDp) }
        val reserved = remember(look.look, look.windowsPerBlock) {
            LibraryWallLookRules.visibleWindows(look.look, look.windowsPerBlock)
        }
        // 缝宽与倾斜都来自契约的纯规则：缝留出多少、整层转多少度，只在这一处决定。
        val openWidthDp = BravaisSeamSpec.openWidth(surface, seamLevel, widthDp)
        val tilt = BravaisSeamSpec.tiltDeg(surface)

        // 视图中心（世界 dp）：拖动改它，相机 = lineX − center.x × scale。
        // 换 surface（首页 ↔ 歌单）重新裂开在中间，不带着上一层拖出去的锚点。
        var centerX by rememberSaveable(surface) { mutableStateOf(0f) }
        var centerY by rememberSaveable(surface) { mutableStateOf(0f) }
        // 缝锚点（世界 dp 的块边界）：骑在世界坐标上，拖动时不变，缝跟着世界走。
        var anchorX by rememberSaveable(surface) { mutableStateOf<Float?>(null) }

        // 首次展开：锚点取离视图中心最近的块边界，相机让位把缝带到正中（blockSeamPlan 的居中结果）。
        if (openWidthDp > 0f && anchorX == null) {
            val boundary = BravaisFrameGeometry.nearestSeamBoundaryX(centerX)
            anchorX = boundary
            centerX = boundary
        }

        val center = BravaisWorldPoint(centerX, centerY)
        val frame = BravaisFrameGeometry.compute(
            center = center,
            anchorX = if (openWidthDp > 0f) anchorX else null,
            viewWidth = widthDp,
            viewHeight = heightDp,
            scale = scale,
            openWidth = openWidthDp,
            contentWidth = openWidthDp,
        )

        val plan = remember(items, look.look, reserved, centerX, centerY, anchorX, frame, widthDp, heightDp) {
            buildPlan(items, look.look, reserved, center, anchorX, frame, widthDp, heightDp)
        }

        // 根节点底：实色档画墙面 + 光晕（屏幕固定，不随墙/倾斜走）。
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (look.look == LibraryWallLook.SOLID) {
                drawRect(color = colors.background)
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(colors.accent.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width * 0.14f, size.height * 0.12f),
                        radius = size.maxDimension * 0.36f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(colors.secondary.copy(alpha = 0.20f), Color.Transparent),
                        center = Offset(size.width * 0.86f, size.height * 0.82f),
                        radius = size.maxDimension * 0.40f,
                    ),
                )
            }
        }

        // 整层旋转：两半墙共用一个倾斜，绕「缝的右缘 + 视口半高」。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = tilt
                    transformOrigin = TransformOrigin(
                        if (size.width > 0f) frame.tiltPivotX * density / size.width else 0.5f,
                        if (size.height > 0f) frame.tiltPivotY * density / size.height else 0.5f,
                    )
                },
        ) {
            WallLayer(
                tiles = plan.left,
                plates = plan.leftPlates,
                transformX = frame.leftX,
                transformY = frame.layerY,
                scale = scale,
                coverBackground = lerp(colors.background, colors.primary, 0.12f),
                loadCover = loadCover,
            )
            WallLayer(
                tiles = plan.right,
                plates = plan.rightPlates,
                transformX = frame.rightX,
                transformY = frame.layerY,
                scale = scale,
                coverBackground = lerp(colors.background, colors.primary, 0.12f),
                loadCover = loadCover,
            )
        }

        // 手势：整面墙是一个交互面（拖动平移、点击命中磁贴）。
        // 注意顺序——手势层在墙之上、缝之下：缝里的按钮先拿到点击；点到缝上的空白处不穿透去选磁贴。
        val currentPlan = rememberUpdatedState(plan)
        val currentFrame = rememberUpdatedState(frame)
        val currentOnSelect = rememberUpdatedState(onSelectItem)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(scale) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dragging = false
                        var travel = 0f
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            val delta = change.positionChange()
                            travel += delta.getDistance()
                            if (!dragging && travel > viewConfiguration.touchSlop) dragging = true
                            if (dragging) {
                                // 手指拖墙，墙跟手走：屏幕 px → 世界 dp（除以 scale × density），中心反向移动。
                                centerX -= delta.x / (scale * density)
                                centerY -= delta.y / (scale * density)
                                change.consume()
                            }
                            if (!change.pressed) break
                        }
                        if (!dragging) {
                            val x = down.position.x / density
                            val y = down.position.y / density
                            val f = currentFrame.value
                            // 点在缝上（含缝纸两侧的发丝边）不算点磁贴。
                            val inSeam = f.seamVisible && x >= f.seamLeft && x <= f.seamLeft + f.seamWidth
                            if (!inSeam) {
                                val tiles = currentPlan.value.left + currentPlan.value.right
                                tiles.lastOrNull { it.card != null && it.rect.contains(Offset(x, y)) }
                                    ?.card
                                    ?.let { currentOnSelect.value(it) }
                            }
                        }
                    }
                },
        )

        // 缝层：与墙同一个倾斜（绕缝右缘 + 半高），但**画在手势层之上**，缝里的页签 / 按钮才点得到。
        // 容器只占缝的矩形：缝外的区域照常命中下面的手势层。
        if (frame.seamVisible) {
            // 缝内容按「未挤窄的开口宽」排版（翻转不重排），多出来的两侧被容器裁掉，随宽度淡出。
            val layoutWidth = openWidthDp
            Box(
                modifier = Modifier
                    .offset(x = frame.seamLeft.dp)
                    .width(frame.seamWidth.dp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        rotationZ = tilt
                        // 转轴在缝自己的坐标里就是右缘、半高（缝落定时不随拖动变）。
                        transformOrigin = TransformOrigin(1f, 0.5f)
                    }
                    .shadow(24.dp, RectangleShape)
                    .clipToBounds(),
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = ((frame.seamWidth - layoutWidth) / 2f).dp)
                        .width(layoutWidth.dp)
                        .fillMaxHeight()
                        .alpha(frame.contentOpacity),
                ) {
                    seam()
                }
            }
        }

        // 收起（被拖出屏）：屏幕侧边一枚竖排标签，点它在当前视口重新裂开（seamPlan 的 collapsed）。
        if (frame.collapsed && seamLabel.isNotBlank()) {
            val onLeft = frame.collapsedSideLeft
            val paper = lerp(colors.background, colors.primary, 0.10f)
            val tabShape = if (onLeft) {
                RoundedCornerShape(topEnd = FoliaRadius.sm, bottomEnd = FoliaRadius.sm)
            } else {
                RoundedCornerShape(topStart = FoliaRadius.sm, bottomStart = FoliaRadius.sm)
            }
            Box(
                modifier = Modifier
                    .align(if (onLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .heightIn(max = maxHeight * 0.6f)
                    .widthIn(min = 30.dp)
                    .shadow(12.dp, tabShape)
                    .clip(tabShape)
                    .background(paper)
                    .foliaClickable {
                        // 在当前视口重新裂开（reopenHere）：取最近的块边界，相机让位把它带到正中。
                        val boundary = BravaisFrameGeometry.nearestSeamBoundaryX(centerX)
                        anchorX = boundary
                        centerX = boundary
                    }
                    .padding(horizontal = 8.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                VerticalText(
                    text = seamLabel,
                    color = colors.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = (13f * 1.2f).sp,
                )
            }
        }
    }
}

/** 一张磁贴的落位：世界 slot（place 用）+ 屏幕矩形（命中用，dp）。 */
private data class BravaisTile(
    val slot: BravaisSlot,
    val card: BravaisCardUi?,
    val kind: BravaisTileKind,
    val seeThrough: Boolean,
    val rect: Rect,
)

/** 一块墙的底板（世界 dp）+ 挖洞的窗位。 */
private data class BravaisPlate(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val holes: List<Rect>,
)

private data class BravaisPlan(
    val left: List<BravaisTile>,
    val right: List<BravaisTile>,
    val leftPlates: List<BravaisPlate>,
    val rightPlates: List<BravaisPlate>,
)

/** 视口外多渲染的世界距离（bravaisConstants.BRAVAIS_OVERSCAN）：倾斜后转进来的角也有磁贴。 */
private const val OVERSCAN_WORLD = 420f

/**
 * 世界场的裁剪：只排视口里的块（外加 overscan），块内 12 个 slot 按模板落位、按锚点分左右。
 * 屏幕矩形 = 世界 × scale + 各自半墙的 transform（左 / 右）。
 */
private fun buildPlan(
    items: List<BravaisCardUi>,
    look: LibraryWallLook,
    reservedPerBlock: Int,
    center: BravaisWorldPoint,
    anchorX: Float?,
    frame: BravaisFrame,
    widthDp: Float,
    heightDp: Float,
): BravaisPlan {
    val scale = frame.scale
    if (scale <= 0f || widthDp <= 0f || heightDp <= 0f) return BravaisPlan(emptyList(), emptyList(), emptyList(), emptyList())

    // getViewWorldBounds + seam 放宽（竖缝只放宽左右）+ overscan。
    val seamSlack = frame.seamWidth
    val worldLeft = center.x - (widthDp / 2f + seamSlack) / scale - OVERSCAN_WORLD
    val worldRight = center.x + (widthDp / 2f + seamSlack) / scale + OVERSCAN_WORLD
    val worldTop = center.y - (heightDp / 2f) / scale - OVERSCAN_WORLD
    val worldBottom = center.y + (heightDp / 2f) / scale + OVERSCAN_WORLD

    val blockWidth = BravaisMetrics.blockWidth
    val blockHeight = BravaisMetrics.blockHeight
    val columnFrom = floor(worldLeft / blockWidth).toInt()
    val columnTo = floor(worldRight / blockWidth).toInt()
    val rowFrom = floor(worldTop / blockHeight).toInt()
    val rowTo = floor(worldBottom / blockHeight).toInt()

    val leftTiles = ArrayList<BravaisTile>(32)
    val rightTiles = ArrayList<BravaisTile>(32)
    val leftPlates = ArrayList<BravaisPlate>(4)
    val rightPlates = ArrayList<BravaisPlate>(4)
    val drawsPlates = BravaisWall.drawsPlates(look)

    for (row in rowFrom..rowTo) {
        for (column in columnFrom..columnTo) {
            val slots = BravaisWall.blockSlots(column, row)
            val mask = if (reservedPerBlock > 0) BravaisWall.reservedMask(column, row, reservedPerBlock) else null
            val holes = ArrayList<Rect>(4)
            val blockIsLeft = BravaisFrameGeometry.isLeftHalf(column * blockWidth, anchorX)
            val layerX = if (blockIsLeft) frame.leftX else frame.rightX

            slots.forEach { slot ->
                val rect = Rect(
                    left = slot.x * scale + layerX,
                    top = slot.y * scale + frame.layerY,
                    right = (slot.x + slot.width) * scale + layerX,
                    bottom = (slot.y + slot.height) * scale + frame.layerY,
                )
                if (rect.right < 0f || rect.left > widthDp || rect.bottom < 0f || rect.top > heightDp) return@forEach

                val index = BravaisWall.itemIndex(slot, items.size, reservedPerBlock, wrapOffset = 0)
                val card = index?.let(items::getOrNull)
                val reserved = mask?.getOrNull(slot.slotIndex) == true
                val kind = BravaisWall.tileKind(hasItem = card != null, reserved = reserved)
                val seeThrough = BravaisWall.isSeeThrough(look, kind)
                if (BravaisWall.isPlateHole(kind, seeThrough)) {
                    holes += Rect(
                        left = slot.x,
                        top = slot.y,
                        right = slot.x + slot.width,
                        bottom = slot.y + slot.height,
                    )
                }
                val tile = BravaisTile(slot = slot, card = card, kind = kind, seeThrough = seeThrough, rect = rect)
                if (blockIsLeft) leftTiles += tile else rightTiles += tile
            }

            if (drawsPlates && look != LibraryWallLook.CLEAR) {
                val plate = BravaisPlate(
                    left = column * blockWidth,
                    top = row * blockHeight,
                    width = blockWidth - BravaisMetrics.GAP,
                    height = blockHeight - BravaisMetrics.GAP,
                    holes = holes,
                )
                if (blockIsLeft) leftPlates += plate else rightPlates += plate
            }
        }
    }
    return BravaisPlan(leftTiles, rightTiles, leftPlates, rightPlates)
}

/**
 * 一半墙的世界层：graphicsLayer 做「translate + scale（transform-origin 0,0）」，即屏幕 = 世界 × scale + 平移。
 * 磁贴与块底板按世界坐标 place，缩放交给这一层，文字不再手动乘 scale。
 */
@Composable
private fun WallLayer(
    tiles: List<BravaisTile>,
    plates: List<BravaisPlate>,
    transformX: Float,
    transformY: Float,
    scale: Float,
    coverBackground: Color,
    loadCover: suspend (Long, Int) -> Bitmap?,
) {
    val density = LocalDensity.current.density
    val colors = FoliaTheme.colors

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationX = transformX * density
                translationY = transformY * density
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            },
    ) {
        // 块底板：透光档的「墙面」由它铺，窗位挖洞（磁贴之下、同一世界层）。
        if (plates.isNotEmpty()) {
            val plateColor = lerp(colors.background, colors.primary, 0.12f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val path = Path().apply { fillType = PathFillType.EvenOdd }
                plates.forEach { plate ->
                    path.addRect(
                        Rect(
                            left = plate.left * density,
                            top = plate.top * density,
                            right = (plate.left + plate.width) * density,
                            bottom = (plate.top + plate.height) * density,
                        ),
                    )
                    plate.holes.forEach { hole ->
                        path.addRect(
                            Rect(
                                left = hole.left * density,
                                top = hole.top * density,
                                right = hole.right * density,
                                bottom = hole.bottom * density,
                            ),
                        )
                    }
                }
                drawPath(path = path, color = plateColor)
            }
        }

        // 磁贴：按世界坐标摆放（这一层再 scale，文字保持世界尺寸）。
        Layout(
            content = {
                tiles.forEach { tile ->
                    key(tile.slot.key) {
                        BravaisTileFace(
                            tile = tile,
                            coverBackground = coverBackground,
                            loadCover = loadCover,
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { measurables, constraints ->
            val placeables = measurables.mapIndexed { index, measurable ->
                val tile = tiles[index]
                measurable.measure(
                    Constraints.fixed(
                        width = (tile.slot.width * density).roundToInt().coerceAtLeast(1),
                        height = (tile.slot.height * density).roundToInt().coerceAtLeast(1),
                    ),
                )
            }
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeables.forEachIndexed { index, placeable ->
                    val slot = tiles[index].slot
                    placeable.place(
                        x = (slot.x * density).roundToInt(),
                        y = (slot.y * density).roundToInt(),
                    )
                }
            }
        }
    }
}

/** 磁贴的三种面：内容 / 空画框 / 窗。 */
@Composable
private fun BravaisTileFace(
    tile: BravaisTile,
    coverBackground: Color,
    loadCover: suspend (Long, Int) -> Bitmap?,
) {
    val colors = FoliaTheme.colors
    when (tile.kind) {
        // 空画框：只有一道主色 7% 的发丝线，内部透明（bravais.css .is-wall 的 inset 1px）。
        BravaisTileKind.WALL -> Box(
            modifier = Modifier
                .fillMaxSize()
                .border(0.5.dp, colors.primary.copy(alpha = 0.07f)),
        )

        BravaisTileKind.WINDOW -> Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(colors.accent.copy(alpha = 0.10f), Color.Transparent),
                    ),
                ),
        )

        else -> {
            val card = tile.card ?: return
            Box(modifier = Modifier.fillMaxSize().background(coverBackground)) {
                if (!tile.seeThrough) {
                    FoliaCover(
                        key = card.coverAlbumId,
                        load = { if (card.coverAlbumId >= 0) loadCover(card.coverAlbumId, 512) else null },
                        modifier = Modifier.fillMaxSize(),
                        contentDescription = card.name,
                        placeholder = sampleCoverFor(card.id),
                    )
                }
                // 底部压暗（wall.css .lattice-poster-shade 的 5% / 24% / 92%）。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.34f to Color.Black.copy(alpha = 0.05f),
                                0.56f to Color.Black.copy(alpha = 0.24f),
                                1f to Color.Black.copy(alpha = 0.92f),
                            ),
                        ),
                )

                // 左上角类型标签（.lattice-poster-badge）。
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 14.dp, top = 14.dp)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = card.tag,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (0.12f * 11f).sp,
                    )
                }

                // 左下角标题与副标题（.lattice-poster-copy）。
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 17.dp, end = 17.dp, bottom = 17.dp),
                ) {
                    Text(
                        text = card.name,
                        color = Color.White,
                        fontSize = 22.sp,
                        lineHeight = (22f * 0.96f).sp,
                        letterSpacing = (-0.045f * 22f).sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = card.subtitle,
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
