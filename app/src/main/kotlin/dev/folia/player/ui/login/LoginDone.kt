package dev.folia.player.ui.login

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.material3.Text
import dev.folia.domain.login.LoginProvider
import dev.folia.domain.login.LoginUser
import dev.folia.player.ui.theme.FoliaTheme
import kotlin.math.hypot
import kotlin.math.max

/**
 * 登录成功的动画（对照 sonnet `src/components/login/done/LoginDone.tsx` + `loginDoneFrame.ts`）。
 *
 * 读到账号之后：那一块画收成一个圆，平台的颜色从它铺满整个窗口，头像和「登录成功！」/名字落下，
 * 对勾弹出来，平台记号作水印；站一小会儿，整窗放大着淡出，然后窗口关掉。
 * 时间点和 sonnet 那四个常数一致：front 110、shown 740、leave 1260、end 1800 毫秒。
 */
private const val FRONT_AT = 110L
private const val SHOWN_AT = 740L
private const val LEAVE_AT = 1260L
private const val END_AT = 1800L

private fun easeOut(x: Float): Float = 1f - (1f - x) * (1f - x) * (1f - x)
private fun easeInOut(x: Float): Float = if (x < 0.5f) 2f * x * x else 1f - ((-2f * x + 2f) * (-2f * x + 2f)) / 2f

/** 一段变化在 t 这一刻走了多少：之前是 0，之后是 1。 */
private fun part(t: Long, from: Long, to: Long, ease: (Float) -> Float = ::easeOut): Float {
    if (t <= from) return 0f
    if (t >= to) return 1f
    return ease((t - from).toFloat() / (to - from).toFloat())
}

private fun mix(a: Float, b: Float, k: Float): Float = a + (b - a) * k

@Composable
fun LoginDoneOverlay(
    provider: LoginProvider,
    user: LoginUser?,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FoliaTheme.colors
    val mark = Color(provider.markColor)
    var t by remember(provider.id) { mutableLongStateOf(0L) }

    LaunchedEffect(provider.id) {
        var startedAt = -1L
        while (true) {
            val now = withInfiniteAnimationFrameMillis { it }
            if (startedAt < 0L) startedAt = now
            t = (now - startedAt).coerceAtLeast(0L)
            if (t >= END_AT) {
                onFinished()
                break
            }
        }
    }

    val front = part(t, FRONT_AT, 570L, ::easeInOut)
    val leaving = t >= LEAVE_AT
    val words = 1f - part(t, LEAVE_AT, LEAVE_AT + 140, ::easeOut)
    val lift = 1f - part(t, 200L, 640L, ::easeInOut)
    val picture = part(t, 200L, 340L)
    val scale = mix(1.2f, 1f, part(t, 200L, 640L))
    val line1 = part(t, 250L, 530L)
    val line2 = part(t, 290L, 610L)
    val tick = part(t, 560L, SHOWN_AT)
    val watermark = part(t, 220L, 620L)
    val liftDistancePx = with(androidx.compose.ui.platform.LocalDensity.current) { 150.dp.toPx() }
    val drift = 1f - part(t, 140L, 940L)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .graphicsLayer {
                val k = part(t, LEAVE_AT, END_AT)
                alpha = 1f - k
                scaleX = 1f + 0.06f * k
                scaleY = 1f + 0.06f * k
            },
    ) {
        val reach = hypot(maxWidth.value, maxHeight.value) * 1.05f

        Canvas(modifier = Modifier.fillMaxSize()) {
            val centre = Offset(size.width / 2f, size.height / 2f)
            val radius = mix(size.minDimension * 0.135f, reach * density, front)
            // 平台的颜色从那一块画长满整窗。
            drawCircle(color = mark, radius = radius, center = centre)
            // 紧跟在前沿后面那一道光。
            val light = 0.16f * part(t, 110L, 220L) * (1f - part(t, 430L, 570L))
            if (light > 0.001f && front > 0f && front < 1f) {
                drawCircle(
                    color = Color.White.copy(alpha = light),
                    radius = radius + 2f * density,
                    center = centre,
                    style = Stroke(width = 10f * density),
                )
            }
        }

        // 水印：平台的记号画得很大，很淡。
        Text(
            text = provider.letter,
            color = Color.White.copy(alpha = 0.1f * watermark * words),
            fontSize = 190.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    translationX = 30.dp.toPx() * drift
                    scaleX = 1f + 0.08f * drift
                    scaleY = 1f + 0.08f * drift
                },
        )

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = picture
                        translationY = liftDistancePx * lift
                        scaleX = scale
                        scaleY = scale
                    },
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(mark)
                        .border(3.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    val icon = providerIconRes(provider.id)
                    if (icon != null) {
                        Image(
                            painter = painterResource(icon),
                            contentDescription = provider.displayName,
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                        )
                    } else {
                        Text(provider.letter, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    }
                }
                // 落到位置之后弹出来的对勾。
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .graphicsLayer {
                            alpha = tick
                            val s = mix(0.5f, 1f, tick)
                            scaleX = s
                            scaleY = s
                        }
                        .offset(x = 4.dp, y = 4.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(14.dp)) {
                        val path = androidx.compose.ui.graphics.Path().apply {
                            moveTo(size.width * 0.1f, size.height * 0.55f)
                            lineTo(size.width * 0.4f, size.height * 0.85f)
                            lineTo(size.width * 0.95f, size.height * 0.2f)
                        }
                        drawPath(path, color = mark, style = Stroke(width = 2.2f * density, cap = StrokeCap.Round))
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            Text(
                text = "登录成功！",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.graphicsLayer {
                    alpha = line1 * words
                    translationY = 10.dp.toPx() * (1f - line1)
                },
            )
            if (!user?.nickname.isNullOrBlank()) {
                Text(
                    text = user.nickname.orEmpty(),
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = 14.sp,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .graphicsLayer {
                            alpha = line2 * words
                            translationY = 12.dp.toPx() * (1f - line2)
                        },
                )
            }
        }

        // 动效关着时只留淡淡一层，不要突兀的闪光。
        if (colors.isDark) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.02f)))))
        }
    }
}