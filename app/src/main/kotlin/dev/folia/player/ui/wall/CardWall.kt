package dev.folia.player.ui.wall

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 封面墙。
 *
 * 与之前几版的关键差别（全部对照上游 folia-sonnet）：
 *
 * 1. 墙是**无限块场**：一块 12x8 格、12 个模板槽位，块按自己的坐标选模板与镜像，错落且不重复。
 * 2. 缝**把墙裂开**：开口只落在块边界上，两半墙各让开半个开口（外加半个缝距）。
 * 3. 相机 `screen = camera + world * scale`：拖动 1:1 且有指数惯性；双指缩放以手指中心为锚。
 * 4. 换页签是**波次翻牌**：按离缝的格距错开，卡片抬起、缩小、淡出，换内容后落下。
 * 5. 点卡片**就地展开**：该卡吃 6x6，同块另外十一张按上游让位表重排，块的总面积不变。
 */
@Composable
internal fun CardWall(
    items: List<WallItem>,
    flipKey: Any,
    accent: Color,
    isDark: Boolean,
    camera: WallCameraState,
    seamOpenWidthDp: Float,
    focused: SlotHit?,
    onTapSlot: (SlotHit?) -> Unit,
    onDoubleTapSlot: (SlotHit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val metrics = remember { WallMetrics() }
    val measurer = rememberTextMeasurer()
    val textCache = remember { HashMap<String, TextLayoutResult>() }
    val scope = rememberCoroutineScope()
    val seamPx = with(density) { seamOpenWidthDp.dp.toPx() }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val viewW = constraints.maxWidth.toFloat()
        val viewH = constraints.maxHeight.toFloat()
        val scaleBase = when {
            viewW < 640f * density.density -> 0.44f
            viewW < 1100f * density.density -> 0.54f
            else -> 0.65f
        }
        // 上游的 scale 是"世界单位 -> CSS px"；Compose 的 Canvas 是物理像素，所以要乘 density。
        // 少乘这一步，墙的密度会是原来的 2.75 倍（卡片碎成小方块）。
        val scaleBasePx = scaleBase * density.density

        LaunchedEffect(viewW, viewH) { camera.ensureInit(viewW, viewH, scaleBasePx, metrics) }
        if (!camera.isReady) {
            Box(Modifier.fillMaxSize().background(if (isDark) Color(0xFF0C0C10.toInt()) else Color(0xFFF3F1EC.toInt())))
            return@BoxWithConstraints
        }

        // ---- 翻牌时钟：>= 1e5 表示静止 ----
        var flipElapsed by remember { mutableFloatStateOf(1e9f) }
        var renderItems by remember { mutableStateOf(items) }
        LaunchedEffect(flipKey) {
            if (items == renderItems) return@LaunchedEffect
            val swapAt = 620f
            val total = swapAt + 420f
            var swapped = false
            var t0 = 0L
            while (true) {
                val now = withFrameNanos { it }
                if (t0 == 0L) t0 = now
                val e = (now - t0) / 1_000_000f
                flipElapsed = e
                if (!swapped && e >= swapAt) {
                    renderItems = items
                    swapped = true
                }
                if (e >= total) break
            }
            flipElapsed = 1e9f
        }
        LaunchedEffect(items) { if (flipElapsed > 1e5f) renderItems = items }

        // ---- 聚焦展开 ----
        val focusProgress = remember { Animatable(0f) }
        var focusTarget by remember { mutableStateOf<SlotHit?>(null) }
        val focusKey = focused?.let { Triple(it.column, it.row, it.slotIndex) }
        LaunchedEffect(focusKey) {
            if (focused != null) {
                focusTarget = focused
                focusProgress.animateTo(1f, tween(650, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
            } else {
                focusProgress.animateTo(0f, tween(420, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))
                focusTarget = null
            }
        }

        val minScale = 0.45f * scaleBasePx
        val maxScale = 2.6f * scaleBasePx

        fun seam(): SeamLayout = WallGeometry.seamLayout(
            cameraX = camera.x,
            anchorX = camera.anchorX,
            scale = camera.scale,
            openWidth = seamPx,
            viewWidth = viewW,
            m = metrics,
        )

        fun hitTest(pos: Offset): SlotHit? {
            val h = viewH
            val s = seam()
            for (half in 0..1) {
                val off = if (half == 0) s.offsetLeft else s.offsetRight
                val clipL = if (half == 0) 0f else s.right
                val clipR = if (half == 0) s.left else viewW
                if (clipR <= clipL) continue
                val worldL = (clipL - camera.x - off) / camera.scale
                val worldR = (clipR - camera.x - off) / camera.scale
                val worldT = (0f - camera.y) / camera.scale
                val worldB = (h - camera.y) / camera.scale
                val fromCol = kotlin.math.floor(worldL / metrics.blockWidth).toInt()
                val toCol = kotlin.math.floor(worldR / metrics.blockWidth).toInt()
                val fromRow = kotlin.math.floor(worldT / metrics.blockHeight).toInt()
                val toRow = kotlin.math.floor(worldB / metrics.blockHeight).toInt()
                for (row in fromRow..toRow) {
                    for (col in fromCol..toCol) {
                        for (idx in 0 until WallTemplates.SLOTS_PER_BLOCK) {
                            val world = slotWorldRect(col, row, idx, metrics, focusTarget, focusProgress.value)
                            val left = camera.x + off + world.left * camera.scale
                            val top = camera.y + world.top * camera.scale
                            val r = Rect(left, top, left + world.width * camera.scale, top + world.height * camera.scale)
                            if (r.contains(pos) && r.left >= clipL - 2f && r.right <= clipR + 2f) {
                                val item = itemAt(renderItems, col, row, idx) ?: return null
                                return SlotHit(col, row, idx, item, r)
                            }
                        }
                    }
                }
            }
            return null
        }

        var lastTapAt by remember { mutableFloatStateOf(0f) }
        var lastTapPos by remember { mutableStateOf(Offset.Zero) }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        var lastTime = down.uptimeMillis
                        var vx = 0f
                        var vy = 0f
                        var dragged = false
                        var multi = false

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                multi = true
                                val z = event.calculateZoomCompat()
                                val c = event.calculateCentroidCompat()
                                if (z != 1f && z > 0f) {
                                    val next = (camera.scale * z).coerceIn(minScale, maxScale)
                                    val k = next / camera.scale
                                    camera.x = c.x - (c.x - camera.x) * k
                                    camera.y = c.y - (c.y - camera.y) * k
                                    camera.scale = next
                                }
                                event.changes.forEach { it.consume() }
                            } else {
                                val ch = pressed.first()
                                val delta = ch.positionChange()
                                if (!dragged && (ch.position - downPos).getDistance() > 7f * density.density) {
                                    dragged = true
                                }
                                if (dragged && !multi) {
                                    camera.x += delta.x
                                    camera.y += delta.y
                                    val dtMs = ch.uptimeMillis - lastTime
                                    if (dtMs in 1..100) {
                                        val dt = dtMs / 1000f
                                        vx = vx * 0.4f + (delta.x / dt) * 0.6f
                                        vy = vy * 0.4f + (delta.y / dt) * 0.6f
                                    }
                                    lastTime = ch.uptimeMillis
                                    ch.consume()
                                }
                            }
                        }

                        if (!dragged && !multi) {
                            val hit = hitTest(downPos)
                            val now = System.currentTimeMillis().toFloat()
                            val isDouble = now - lastTapAt < 300f &&
                                (downPos - lastTapPos).getDistance() < 48f * density.density
                            if (isDouble && hit != null) {
                                lastTapAt = 0f
                                onDoubleTapSlot(hit)
                            } else {
                                lastTapAt = now
                                lastTapPos = downPos
                                onTapSlot(hit)
                            }
                        } else if (dragged) {
                            val speed = sqrt(vx * vx + vy * vy)
                            if (speed > 40f && System.currentTimeMillis() - lastTime < 90) {
                                val k = min(1f, 4000f / speed)
                                var dx = vx * k
                                var dy = vy * k
                                scope.launch {
                                    var last = System.nanoTime()
                                    while (true) {
                                        val now = System.nanoTime()
                                        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                                        last = now
                                        camera.x += dx * dt
                                        camera.y += dy * dt
                                        val decay = exp(-dt / 0.28f)
                                        dx *= decay
                                        dy *= decay
                                        if (sqrt(dx * dx + dy * dy) < 40f) break
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val s = WallGeometry.seamLayout(
                    cameraX = camera.x,
                    anchorX = camera.anchorX,
                    scale = camera.scale,
                    openWidth = seamPx,
                    viewWidth = w,
                    m = metrics,
                )

                drawWallBackdrop(isDark, accent, w, h)

                for (half in 0..1) {
                    val off = if (half == 0) s.offsetLeft else s.offsetRight
                    val clipL = if (half == 0) 0f else s.right
                    val clipR = if (half == 0) s.left else w
                    if (clipR <= clipL + 1f) continue

                    clipRect(clipL, 0f, clipR, h) {
                        val over = 420f
                        val worldL = (clipL - camera.x - off) / camera.scale - over
                        val worldR = (clipR - camera.x - off) / camera.scale + over
                        val worldT = (0f - camera.y) / camera.scale - over
                        val worldB = (h - camera.y) / camera.scale + over
                        val fromCol = kotlin.math.floor(worldL / metrics.blockWidth).toInt()
                        val toCol = kotlin.math.floor(worldR / metrics.blockWidth).toInt()
                        val fromRow = kotlin.math.floor(worldT / metrics.blockHeight).toInt()
                        val toRow = kotlin.math.floor(worldB / metrics.blockHeight).toInt()

                        var drawn = 0
                        for (row in fromRow..toRow) {
                            if (drawn >= 420) break
                            for (col in fromCol..toCol) {
                                if (drawn >= 420) break
                                for (idx in 0 until WallTemplates.SLOTS_PER_BLOCK) {
                                    if (drawn >= 420) break
                                    val item = itemAt(renderItems, col, row, idx) ?: continue
                                    val isFocused = focusTarget?.let {
                                        it.column == col && it.row == row && it.slotIndex == idx
                                    } == true
                                    if (isFocused) continue

                                    val world = slotWorldRect(col, row, idx, metrics, focusTarget, focusProgress.value)
                                    val left = camera.x + off + world.left * camera.scale
                                    val top = camera.y + world.top * camera.scale
                                    val r = Rect(left, top, left + world.width * camera.scale, top + world.height * camera.scale)
                                    if (r.right < clipL - 8f || r.left > clipR + 8f || r.bottom < -12f || r.top > h + 12f) continue
                                    drawn++

                                    var alpha = 1f
                                    var lift = 0f
                                    var shrink = 1f
                                    val e = flipElapsed
                                    if (e < 1e5f) {
                                        val delayMs = flipDelay(col, row, idx, camera.anchorX, metrics)
                                        if (e < 620f) {
                                            val t = ((e - delayMs) / 280f).coerceIn(0f, 1f)
                                            alpha = 1f - t
                                            lift = -90f * t
                                            shrink = 1f - 0.12f * t
                                        } else {
                                            val t = ((e - (620f + delayMs)) / 420f).coerceIn(0f, 1f)
                                            alpha = t
                                            lift = -90f * (1f - t)
                                            shrink = 1f - 0.12f * (1f - t)
                                        }
                                        if (alpha <= 0.01f) continue
                                    }

                                    drawPoster(
                                        screen = r,
                                        item = item,
                                        alpha = alpha,
                                        liftPx = lift * density.density,
                                        shrink = shrink,
                                        accent = accent,
                                        isDark = isDark,
                                        scale = camera.scale,
                                        measurer = measurer,
                                        cache = textCache,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 聚焦卡：独立一层，带可点动作行。
            val ft = focusTarget
            if (ft != null) {
                val world = slotWorldRect(ft.column, ft.row, ft.slotIndex, metrics, ft, focusProgress.value)
                val s = seam()
                val off = if (world.center.x < camera.anchorX) s.offsetLeft else s.offsetRight
                val leftPx = camera.x + off + world.left * camera.scale
                val topPx = camera.y + world.top * camera.scale
                val wDp = with(density) { (world.width * camera.scale).toDp() }
                val hDp = with(density) { (world.height * camera.scale).toDp() }
                if (wDp > 40.dp && hDp > 40.dp) {
                    FocusCard(
                        item = ft.item,
                        accent = accent,
                        isDark = isDark,
                        modifier = Modifier
                            .offset { IntOffset(leftPx.toInt(), topPx.toInt()) }
                            .size(wDp, hDp),
                        onPlay = { onDoubleTapSlot(ft) },
                        onClose = { onTapSlot(null) },
                    )
                }
            }
        }
    }
}

private fun itemAt(items: List<WallItem>, col: Int, row: Int, idx: Int): WallItem? {
    if (items.isEmpty()) return null
    val cell = (row * 7919 + col) * WallTemplates.SLOTS_PER_BLOCK + idx
    val index = ((cell % items.size) + items.size) % items.size
    return items[index]
}

/** 一个槽位在"展开"状态下的世界矩形（未展开时就是模板矩形）。 */
private fun slotWorldRect(
    col: Int,
    row: Int,
    idx: Int,
    m: WallMetrics,
    focused: SlotHit?,
    progress: Float,
): Rect {
    val base = WallGeometry.slotRect(col, row, idx, m)
    if (focused == null || progress <= 0.001f) return base
    if (focused.column != col || focused.row != row) return base
    val reflow = WallGeometry.reflowRects(col, row, focused.slotIndex, m)
    if (reflow.size != WallTemplates.SLOTS_PER_BLOCK) return base
    val to = reflow[idx]
    return Rect(
        base.left + (to.left - base.left) * progress,
        base.top + (to.top - base.top) * progress,
        base.right + (to.right - base.right) * progress,
        base.bottom + (to.bottom - base.bottom) * progress,
    )
}

/** 翻牌错开：离缝越远越晚，一格 30ms，封顶 340ms。 */
private fun flipDelay(col: Int, row: Int, idx: Int, anchorX: Float, m: WallMetrics): Float {
    val rect = WallGeometry.slotRect(col, row, idx, m)
    return min(340f, abs(rect.center.x - anchorX) / m.pitch * 30f)
}

private fun DrawScope.drawWallBackdrop(isDark: Boolean, accent: Color, w: Float, h: Float) {
    drawRect(if (isDark) Color(0xFF0C0C10.toInt()) else Color(0xFFF3F1EC.toInt()))
    drawRect(
        Brush.radialGradient(
            colors = listOf(accent.copy(alpha = if (isDark) 0.16f else 0.10f), Color.Transparent),
            center = Offset(w * 0.18f, h * 0.12f),
            radius = w * 0.9f,
        )
    )
    drawRect(
        Brush.radialGradient(
            colors = listOf(Color(0xFF6B4BFF.toInt()).copy(alpha = if (isDark) 0.20f else 0.08f), Color.Transparent),
            center = Offset(w * 1.02f, h * 0.85f),
            radius = w * 0.85f,
        )
    )
}

/** 画一张海报。尺寸按世界单位给，乘 scale 后就是屏幕尺寸——缩放墙时文字跟着一起缩。 */
private fun DrawScope.drawPoster(
    screen: Rect,
    item: WallItem,
    alpha: Float,
    liftPx: Float,
    shrink: Float,
    accent: Color,
    isDark: Boolean,
    scale: Float,
    measurer: TextMeasurer,
    cache: MutableMap<String, TextLayoutResult>,
) {
    val w = screen.width
    val h = screen.height
    if (w < 6f || h < 6f) return

    val cx = screen.center.x
    val cy = screen.center.y

    withTransform({
        if (liftPx != 0f) translate(0f, liftPx)
        if (shrink != 1f) scale(shrink, shrink, pivot = Offset(cx, cy))
    }) {
        val left = screen.left
        val top = screen.top

        // 右下两层错开页边（上游的 3px / 6px 两层）。
        if (w > 44f * scale && h > 44f * scale) {
            drawRect(Color(0xFF3B3B46.toInt()).copy(alpha = 0.9f * alpha), Offset(left + 6f * scale, top + 6f * scale), Size(w, h))
            drawRect(Color(0xFF2A2A33.toInt()).copy(alpha = 0.9f * alpha), Offset(left + 3f * scale, top + 3f * scale), Size(w, h))
        }

        // 封面占位：由色相生成的双色斜渐变。
        val topColor = hsl(item.hue.toFloat(), 0.42f, if (isDark) 0.30f else 0.72f)
        val bottomColor = hsl(((item.hue + 34) % 360).toFloat(), 0.50f, if (isDark) 0.12f else 0.50f)
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(topColor.copy(alpha = alpha), bottomColor.copy(alpha = alpha)),
                start = Offset(left, top),
                end = Offset(left + w, top + h),
            ),
            topLeft = Offset(left, top),
            size = Size(w, h),
        )

        // 底部压暗。
        drawRect(
            brush = Brush.verticalGradient(
                0.28f to Color.Transparent,
                0.48f to Color.Black.copy(alpha = 0.18f * alpha),
                1f to Color.Black.copy(alpha = 0.74f * alpha),
            ),
            topLeft = Offset(left, top),
            size = Size(w, h),
        )

        val pad = 14f * scale
        val tagPadH = 8f * scale
        val tagPadV = 5f * scale
        val tagPx = 11f * scale

        // 左上角标签。
        if (w > 95f * scale && h > 64f * scale) {
            val layout = measureCached(cache, measurer, item.badge, tagPx, FontWeight.ExtraBold, 0.12f, 1)
            val tw = layout.size.width.toFloat() + tagPadH * 2
            val th = layout.size.height.toFloat() + tagPadV * 2
            val bg = if (item.isSpecial) accent.copy(alpha = 0.92f * alpha) else Color.Black.copy(alpha = 0.62f * alpha)
            drawRoundRect(
                color = bg,
                topLeft = Offset(left + pad, top + pad),
                size = Size(tw, th),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * scale),
            )
            drawText(layout, topLeft = Offset(left + pad + tagPadH, top + pad + tagPadV), alpha = alpha)
        }

        // 标题与副标题。
        if (h > 74f * scale && w > 74f * scale) {
            val maxW = (w - pad * 2).toInt().coerceAtLeast(24)
            // 标题按卡片的"世界高度"定档（上游 clamp(22px, 2vw, 36px) 同一量级），再乘还原成屏幕尺寸。
            val titlePx = (h / scale * 0.055f).coerceIn(18f, 34f) * scale
            val title = measureCached(
                cache, measurer, item.title, titlePx, FontWeight.Bold, -0.045f, 2,
                maxWidth = maxW, color = if (item.isCurrent) accent else Color.White,
            )
            val subPx = titlePx / 1.55f
            val showSub = h > 112f * scale
            val sub = if (showSub) {
                measureCached(cache, measurer, item.subtitle, subPx, FontWeight.SemiBold, 0f, 1,
                    maxWidth = maxW, color = Color.White.copy(alpha = 0.78f))
            } else null
            val gap = 2f * scale
            val blockH = title.size.height.toFloat() +
                (if (sub != null) gap + sub.size.height.toFloat() else 0f)
            var ty = top + h - pad - blockH
            drawText(title, topLeft = Offset(left + pad, ty), alpha = alpha)
            if (sub != null) {
                ty += title.size.height.toFloat() + gap
                drawText(sub, topLeft = Offset(left + pad, ty), alpha = alpha)
            }
        }
    }

    if (item.isCurrent) {
        drawRect(
            color = accent.copy(alpha = 0.9f * alpha),
            topLeft = Offset(screen.left, screen.top),
            size = Size(w, h),
            style = Stroke(width = max(1.5f, 2f * scale)),
        )
    }
}

private fun measureCached(
    cache: MutableMap<String, TextLayoutResult>,
    measurer: TextMeasurer,
    text: String,
    sizePx: Float,
    weight: FontWeight,
    letterSpacingEm: Float,
    maxLines: Int,
    maxWidth: Int = Int.MAX_VALUE,
    color: Color = Color.White,
): TextLayoutResult {
    val key = "$text|${sizePx.toInt()}|${weight.weight}|$letterSpacingEm|$maxLines|$maxWidth|${color.value}"
    cache[key]?.let { return it }
    val result = measurer.measure(
        text = text,
        style = TextStyle(
            fontSize = sizePx.sp,
            fontWeight = weight,
            letterSpacing = (letterSpacingEm * sizePx).sp,
            color = color,
            lineHeight = (sizePx * 0.96f).sp,
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        constraints = Constraints(maxWidth = maxWidth),
    )
    if (cache.size > 800) cache.clear()
    cache[key] = result
    return result
}

private fun hsl(h: Float, s: Float, l: Float): Color {
    val c = (1f - abs(2f * l - 1f)) * s
    val hp = (h % 360f) / 60f
    val x = c * (1f - abs(hp % 2f - 1f))
    val (r1, g1, b1) = when (hp.toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val m = l - c / 2f
    return Color((r1 + m).coerceIn(0f, 1f), (g1 + m).coerceIn(0f, 1f), (b1 + m).coerceIn(0f, 1f))
}

/** 指针事件的捏合缩放比。 */
private fun androidx.compose.ui.input.pointer.PointerEvent.calculateZoomCompat(): Float {
    val pressed = changes.filter { it.pressed }
    if (pressed.size < 2) return 1f
    var current = 0f
    var previous = 0f
    for (i in 0 until pressed.size - 1) {
        for (j in i + 1 until pressed.size) {
            val a = pressed[i]
            val b = pressed[j]
            val cur = (a.position - b.position).getDistance()
            val prev = (a.previousPosition - b.previousPosition).getDistance()
            if (cur > 1f && prev > 1f) {
                current += cur
                previous += prev
            }
        }
    }
    return if (previous > 0f) current / previous else 1f
}

private fun androidx.compose.ui.input.pointer.PointerEvent.calculateCentroidCompat(): Offset {
    val pressed = changes.filter { it.pressed }
    if (pressed.isEmpty()) return Offset.Zero
    var sum = Offset.Zero
    for (c in pressed) sum += c.position
    return sum / pressed.size.toFloat()
}
