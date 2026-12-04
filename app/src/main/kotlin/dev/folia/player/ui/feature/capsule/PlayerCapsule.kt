package dev.folia.player.ui.feature.capsule

import android.graphics.Bitmap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.folia.domain.model.PlaybackSnapshot
import dev.folia.domain.model.PlaybackStatus
import dev.folia.domain.model.RepeatMode
import dev.folia.domain.model.Track
import dev.folia.domain.playerpanel.CapsuleForm
import dev.folia.domain.playerpanel.CapsuleGeometry
import dev.folia.domain.playerpanel.CapsuleMachinery
import dev.folia.player.ui.kit.FoliaCover
import dev.folia.player.ui.kit.FoliaIconButton
import dev.folia.player.ui.kit.FoliaProgressBar
import dev.folia.player.ui.kit.foliaClickable
import dev.folia.player.ui.kit.sampleCoverFor
import dev.folia.player.ui.player.ControlSlotUi
import dev.folia.player.ui.player.PlayerControlSlotSide
import dev.folia.player.ui.theme.FoliaEase
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType
import dev.folia.player.ui.util.formatTime

/**
 * 底部播放胶囊三形态（契约 20 号 §三 / 17 号 §1）。
 *
 * 实现要点：
 * - 外壳高度补间，内部内容**固定完整高度并底对齐** → 视觉上等价 `clip-path: inset(top …)`，
 *   切换时只动外层高度、不重排内容（契约验收：最下一行离底边恒定）；
 * - open 420 / grow 340 / close 280，收起时内容先淡出再裁切；
 * - 展开内容比裁切晚 40ms 淡入、上浮 8dp；
 * - 垂直拖拽改位置，拖拽期间所有控件失效（`positioning`）。
 */
@Composable
fun PlayerCapsule(
    form: CapsuleForm,
    track: Track?,
    snapshot: PlaybackSnapshot,
    loadCover: suspend (Long, Int) -> Bitmap?,
    onTapForm: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onCycleRepeat: () -> Unit,
    onShuffle: () -> Unit,
    onOpenPanel: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    initialOffsetDp: Float = 0f,
    onOffsetSettled: (Float) -> Unit = {},
    /** 主 / 副槽位（契约 20 号 §4.1）。null = 旧的四键快捷行。 */
    primarySlot: ControlSlotUi? = null,
    secondarySlot: ControlSlotUi? = null,
    onSlotLongPress: (PlayerControlSlotSide) -> Unit = {},
    /** `hide_player_progress_bar`：收起态 3dp 细线与展开态进度行一起隐藏。 */
    hideProgress: Boolean = false,
    /** `hide_player_right_panel_button`：收起态右端的挂件按钮。 */
    hidePanelButton: Boolean = false,
    /** `always_show_track_switch_buttons`：没有上/下一首时也保持可用外观（仍按队列实际判断点击）。 */
    alwaysShowSwitchButtons: Boolean = false,
) {
    val colors = FoliaTheme.colors
    val skin = dev.folia.player.ui.feature.playerpanel.PanelSkins.of(colors.isDark)

    val expanded = CapsuleGeometry.expandedHeight(HEADER_ROW.value, PROGRESS_ROW.value)
    val fullHeight = CapsuleGeometry.contentHeight(form, expanded)

    // 时长取决于「从哪来 → 到哪去」，所以记得上一形态。
    var lastForm by remember { mutableStateOf(form) }
    val from = lastForm
    androidx.compose.runtime.LaunchedEffect(form) { lastForm = form }

    val toRest = form == CapsuleForm.REST
    val duration = if (reducedMotion) 0 else CapsuleMachinery.durationMs(from, form)
    // 收起：内容先淡出 280ms，裁切随后再收。
    val heightDelay = if (toRest && !reducedMotion) CapsuleGeometry.CONCEAL_MS else 0

    val animatedHeight by animateDpAsState(
        targetValue = fullHeight.dp,
        animationSpec = tween(durationMillis = duration, delayMillis = heightDelay, easing = FoliaEase.out),
        label = "capsuleHeight",
    )

    val reveal = if (toRest) 0f else 1f
    val revealAlpha by animateFloatAsState(
        targetValue = reveal,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else CapsuleGeometry.REVEAL_MS,
            delayMillis = if (reducedMotion) 0 else CapsuleGeometry.REVEAL_DELAY_MS,
            easing = FoliaEase.out,
        ),
        label = "capsuleRevealAlpha",
    )
    val revealRise by animateDpAsState(
        targetValue = if (toRest) CapsuleGeometry.REVEAL_RISE.dp else 0.dp,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else CapsuleGeometry.REVEAL_MS,
            delayMillis = if (reducedMotion) 0 else CapsuleGeometry.REVEAL_DELAY_MS,
            easing = FoliaEase.out,
        ),
        label = "capsuleRevealRise",
    )

    var positioning by remember { mutableStateOf(false) }
    var dragShift by remember { mutableFloatStateOf(initialOffsetDp) }
    val controlsEnabled = !positioning

    Box(
        modifier = modifier
            .offset(y = (-dragShift).dp)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { positioning = true },
                    onDragEnd = {
                        positioning = false
                        onOffsetSettled(dragShift)
                    },
                    onDragCancel = { positioning = false },
                ) { change, dragAmount ->
                    dragShift = (dragShift - dragAmount).coerceIn(-24f, 200f)
                    change.consume()
                }
            },
    ) {
        // 外层：高度补间 + 裁剪（不重排内部）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(animatedHeight)
                .clip(RoundedCornerShape(CapsuleGeometry.RADIUS.dp))
                .background(skin.glassFill)
                .border(1.dp, skin.edge, RoundedCornerShape(CapsuleGeometry.RADIUS.dp)),
        ) {
            // 内部：固定完整高度，底对齐
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(fullHeight.dp)
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = FoliaSpacing.md),
                verticalArrangement = Arrangement.Bottom,
            ) {
                if (CapsuleMachinery.showsQuick(form)) {
                    QuickRow(
                        enabled = controlsEnabled,
                        primarySlot = primarySlot,
                        secondarySlot = secondarySlot,
                        onSlotLongPress = onSlotLongPress,
                        onShuffle = onShuffle,
                        onCycleRepeat = onCycleRepeat,
                        onOpenPanel = onOpenPanel,
                        modifier = Modifier.height(QUICK_ROW),
                    )
                }

                if (fullHeight > CapsuleGeometry.REST_HEIGHT) {
                    HeaderRow(
                        track = track,
                        alpha = revealAlpha,
                        rise = revealRise,
                        enabled = controlsEnabled,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        onCollapse = onTapForm,
                        hasPrevious = snapshot.hasPrevious || alwaysShowSwitchButtons,
                        hasNext = snapshot.hasNext || alwaysShowSwitchButtons,
                    )
                    if (!hideProgress) {
                        ProgressRow(
                            snapshot = snapshot,
                            alpha = revealAlpha,
                            rise = revealRise,
                            onSeek = onSeek,
                            enabled = controlsEnabled,
                        )
                    }
                }

                MainRow(
                    track = track,
                    snapshot = snapshot,
                    loadCover = loadCover,
                    enabled = controlsEnabled,
                    onTapForm = onTapForm,
                    onPlayPause = onPlayPause,
                    onOpenPanel = onOpenPanel,
                    hideProgress = hideProgress,
                    hidePanelButton = hidePanelButton,
                )
            }
        }
    }
}

@Composable
private fun MainRow(
    track: Track?,
    snapshot: PlaybackSnapshot,
    loadCover: suspend (Long, Int) -> Bitmap?,
    enabled: Boolean,
    onTapForm: () -> Unit,
    onPlayPause: () -> Unit,
    onOpenPanel: () -> Unit,
    hideProgress: Boolean,
    hidePanelButton: Boolean,
) {
    val colors = FoliaTheme.colors
    val playing = snapshot.status == PlaybackStatus.PLAYING
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(REST_ROW),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .foliaClickable(enabled = enabled, onClick = onTapForm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FoliaCover(
                key = track?.albumId,
                load = { if (track != null) loadCover(track.albumId, 80) else null },
                modifier = Modifier
                    .size(CapsuleGeometry.COVER.dp)
                    .clip(CircleShape),
                contentDescription = track?.title,
                placeholder = sampleCoverFor(track?.albumId),
            )
            Spacer(Modifier.width(FoliaSpacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track?.title ?: "未在播放",
                    color = colors.primary,
                    fontSize = FoliaType.rowEmphasis,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = track?.displaySubtitle ?: "从曲库选择一首开始播放",
                    color = colors.textSecondary.copy(alpha = 0.6f),
                    fontSize = FoliaType.hint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!hideProgress) {
                    Spacer(Modifier.height(3.dp))
                    // 收起态 3px 进度线（契约 §3.1）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.track),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(snapshot.progress.coerceIn(0f, 1f))
                                .height(3.dp)
                                .background(colors.accent),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.width(FoliaSpacing.sm))

        FoliaIconButton(
            icon = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (playing) "暂停" else "播放",
            onClick = onPlayPause,
            enabled = enabled && track != null,
            size = CapsuleGeometry.COVER.dp,
            iconSize = 22.dp,
            circular = true,
            tint = colors.onAccent,
            container = colors.accent,
        )

        Spacer(Modifier.width(FoliaSpacing.xs))

        // 右端 40dp 挂件位：面板按钮（契约 §3.1 / §3.4）；关闭面板按钮后整格不占位。
        if (!hidePanelButton) {
            FoliaIconButton(
                icon = Icons.Filled.Tune,
                contentDescription = "打开面板",
                onClick = onOpenPanel,
                enabled = enabled,
                size = CapsuleGeometry.WIDGET_ROOM.dp,
                iconSize = 18.dp,
                tint = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun HeaderRow(
    track: Track?,
    alpha: Float,
    rise: Dp,
    enabled: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onCollapse: () -> Unit,
) {
    val colors = FoliaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(HEADER_ROW)
            .offset(y = rise),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "正在播放",
            color = colors.textTertiary.copy(alpha = alpha),
            fontSize = MICRO,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        FoliaIconButton(
            icon = Icons.Filled.SkipPrevious,
            contentDescription = "上一首",
            onClick = onPrevious,
            enabled = enabled && hasPrevious,
            size = 28.dp,
            iconSize = 18.dp,
            tint = colors.textSecondary.copy(alpha = alpha),
        )
        Text(
            text = track?.album ?: "",
            color = colors.textSecondary.copy(alpha = alpha),
            fontSize = FoliaType.tag,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(2f)
                .padding(horizontal = FoliaSpacing.sm),
        )
        FoliaIconButton(
            icon = Icons.Filled.SkipNext,
            contentDescription = "下一首",
            onClick = onNext,
            enabled = enabled && hasNext,
            size = 28.dp,
            iconSize = 18.dp,
            tint = colors.textSecondary.copy(alpha = alpha),
        )
        FoliaIconButton(
            icon = Icons.Filled.KeyboardArrowDown,
            contentDescription = "收起",
            onClick = onCollapse,
            enabled = enabled,
            size = 28.dp,
            iconSize = 18.dp,
            tint = colors.textSecondary.copy(alpha = alpha),
        )
    }
}

@Composable
private fun ProgressRow(
    snapshot: PlaybackSnapshot,
    alpha: Float,
    rise: Dp,
    enabled: Boolean,
    onSeek: (Long) -> Unit,
) {
    val colors = FoliaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(PROGRESS_ROW)
            .offset(y = rise),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatTime(snapshot.positionMs),
            color = colors.textSecondary.copy(alpha = alpha),
            fontSize = FoliaType.tag,
            fontWeight = FontWeight.Medium,
        )
        FoliaProgressBar(
            progress = snapshot.progress,
            onSeekFraction = { fraction ->
                if (snapshot.durationMs > 0) onSeek((fraction * snapshot.durationMs).toLong())
            },
            enabled = enabled && snapshot.durationMs > 0,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = FoliaSpacing.sm),
        )
        Text(
            text = formatTime(snapshot.durationMs),
            color = colors.textSecondary.copy(alpha = alpha),
            fontSize = FoliaType.tag,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun QuickRow(
    enabled: Boolean,
    primarySlot: ControlSlotUi?,
    secondarySlot: ControlSlotUi?,
    onSlotLongPress: (PlayerControlSlotSide) -> Unit,
    onShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenPanel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 契约 20 号 §4.1：右侧两个槽位可定制；还没有解析结果时退回原来的随机 / 循环。
        if (primarySlot != null) {
            SlotActionButton(
                slot = primarySlot,
                controlsEnabled = enabled,
                onLongPress = { onSlotLongPress(PlayerControlSlotSide.PRIMARY) },
            )
        } else {
            QuickAction("随机", Icons.Filled.Shuffle, enabled, onShuffle)
        }
        if (secondarySlot != null) {
            SlotActionButton(
                slot = secondarySlot,
                controlsEnabled = enabled,
                onLongPress = { onSlotLongPress(PlayerControlSlotSide.SECONDARY) },
            )
        } else {
            QuickAction("循环", Icons.Filled.Repeat, enabled, onCycleRepeat)
        }
        QuickAction("面板", Icons.Filled.KeyboardArrowUp, enabled, onOpenPanel)
        QuickAction("调音", Icons.Filled.Tune, enabled, onOpenPanel)
    }
}

/**
 * 可定制槽位按钮：短按执行当前动作，长按（500ms）交给宿主打开原地更换浮层。
 * 动作运行时不可用（如没有歌词时的时间轴）只压暗、不拦长按——否则换不掉。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SlotActionButton(
    slot: ControlSlotUi,
    controlsEnabled: Boolean,
    onLongPress: () -> Unit,
) {
    val colors = FoliaTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = tween(durationMillis = if (pressed) 360 else 180),
        label = "slotPress",
    )
    val tint = when {
        !slot.enabled -> colors.textSecondary.copy(alpha = 0.25f)
        slot.active -> colors.primary
        else -> colors.textSecondary
    }
    Column(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(
                    if (slot.active) colors.textSecondary.copy(alpha = 0.14f) else Color.Transparent,
                )
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = controlsEnabled,
                    onLongClick = onLongPress,
                    onClick = { if (slot.enabled) slot.onClick() },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = slot.icon,
                contentDescription = "${slot.action.label}（长按更换）",
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = slot.action.label,
            color = if (slot.enabled) colors.textTertiary else colors.textTertiary.copy(alpha = 0.45f),
            fontSize = MICRO,
            maxLines = 1,
        )
    }
}

@Composable
private fun QuickAction(label: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    val colors = FoliaTheme.colors
    Column(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FoliaIconButton(
            icon = icon,
            contentDescription = label,
            onClick = onClick,
            enabled = enabled,
            size = 28.dp,
            iconSize = 16.dp,
            tint = colors.textSecondary,
        )
        Text(text = label, color = colors.textTertiary, fontSize = MICRO, maxLines = 1)
    }
}

private fun repeatIcon(mode: RepeatMode): ImageVector = when (mode) {
    RepeatMode.ONE -> Icons.Filled.RepeatOne
    else -> Icons.Filled.Repeat
}

private val REST_ROW = CapsuleGeometry.REST_HEIGHT.dp
private val HEADER_ROW = 30.dp
private val PROGRESS_ROW = 22.dp
private val QUICK_ROW = CapsuleGeometry.QUICK_EXTRA.dp

/** 9sp 大写小标（契约 §3.1「小标 9px/600 大写 letter-spacing .14em」）。 */
private val MICRO = 9.sp
