package dev.folia.player.ui.player

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.model.PlayerControlSlotAction
import dev.folia.domain.model.RepeatMode
import dev.folia.domain.model.Track
import dev.folia.domain.playerpanel.CapsuleForm
import dev.folia.domain.playerpanel.CapsuleGeometry
import dev.folia.domain.playerpanel.PanelGeometry
import dev.folia.player.ui.PlayerViewModel
import dev.folia.player.ui.feature.capsule.PlayerCapsule
import dev.folia.player.ui.feature.playerpanel.PanelAccountTab
import dev.folia.player.ui.feature.playerpanel.PanelConsoleTab
import dev.folia.player.ui.feature.playerpanel.PanelControlsTab
import dev.folia.player.ui.feature.playerpanel.PanelCoverTab
import dev.folia.player.ui.feature.playerpanel.PanelEqualizerTab
import dev.folia.player.ui.feature.playerpanel.PanelLocalTab
import dev.folia.player.ui.feature.playerpanel.PanelMetrics
import dev.folia.player.ui.feature.playerpanel.PanelNoteTab
import dev.folia.player.ui.feature.playerpanel.PanelPlaceholderTab
import dev.folia.player.ui.feature.playerpanel.PanelQueueTab
import dev.folia.player.ui.feature.playerpanel.PanelSourceTab
import dev.folia.player.ui.feature.playerpanel.PanelTab
import dev.folia.player.ui.feature.playerpanel.UnifiedPanel
import dev.folia.player.ui.insets.safePadding
import dev.folia.player.ui.kit.FoliaCover
import dev.folia.player.ui.kit.FoliaIconButton
import dev.folia.player.ui.kit.foliaClickable
import dev.folia.player.ui.kit.sampleCoverFor
import dev.folia.player.ui.settings.SettingsViewModel
import dev.folia.player.ui.theme.FoliaRadius
import dev.folia.player.ui.theme.FoliaSpacing
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf

/**
 * 全屏播放页（契约 17 号 §0 骨架）：`Box { 视觉层; Chrome; 面板; 胶囊 }`。
 *
 * 视觉层（歌词 / 背景）按约定后置，这里是纯色占位；Chrome 与面板、胶囊互不依赖，
 * 三者都只经 [PlayerViewModel] 单向取数。
 */
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    onOpenCommands: () -> Unit = {},
    onOpenTone: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onBack: () -> Unit = {},
    /** 「歌曲墙」槽位：队列拼贴页。 */
    onOpenWall: () -> Unit = {},
) {
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val volume by viewModel.volume.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val scratchpadNotes by viewModel.scratchpadNotes.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val settings by settingsViewModel.values.collectAsStateWithLifecycle()

    var panelOpen by rememberSaveable { mutableStateOf(false) }
    var tabName by rememberSaveable { mutableStateOf(PanelTab.COVER.name) }
    var formName by rememberSaveable { mutableStateOf(CapsuleForm.REST.name) }
    var bottomOffset by rememberSaveable { mutableStateOf(0f) }
    // 控制槽定制（契约 20 号 §4.1）：长按槽位打开原地更换浮层。
    var pickerSide by remember { mutableStateOf<PlayerControlSlotSide?>(null) }
    val primaryAction = PlayerControlSlotAction.resolve(
        settings[PlayerControlSlotAction.KEY_PRIMARY],
        PlayerControlSlotAction.DEFAULT_PRIMARY,
    )
    val secondaryAction = PlayerControlSlotAction.resolve(
        settings[PlayerControlSlotAction.KEY_SECONDARY],
        PlayerControlSlotAction.DEFAULT_SECONDARY,
    )
    val hideProgress = settings["hide_player_progress_bar"] == "true"
    val hidePanelButton = settings["hide_player_right_panel_button"] == "true"
    val alwaysShowSwitch = settings["always_show_track_switch_buttons"] == "true"
    val showPanelClose = settings["show_open_panel_close_button"] != "false"
    // 便签把手（设置 `scratchpad_show_handle` / `_style` / `_position`）：贴在播放页左缘，点开便签页签。
    val showScratchpadHandle = settings["scratchpad_show_handle"] != "false"
    val scratchpadStyle = settings["scratchpad_handle_style"] ?: "strip"
    val scratchpadPosition = (settings["scratchpad_handle_position"]?.toFloatOrNull() ?: 0.5f).coerceIn(0f, 1f)
    // `auto_hide_player_chrome`：播放中 3s 后收起顶部 Chrome，点空白再唤出。
    val autoHideChrome = settings["auto_hide_player_chrome"] == "true"
    val alwaysShowBack = settings["always_show_player_back_button"] == "true"
    var chromeVisible by remember { mutableStateOf(true) }
    LaunchedEffect(autoHideChrome, panelOpen, snapshot.status) {
        if (autoHideChrome && !panelOpen) {
            chromeVisible = true
            delay(3000)
            chromeVisible = false
        } else {
            chromeVisible = true
        }
    }

    // 换槽位：选到另一个槽位正在用的动作时，两个槽位互换（与 sonnet 一致）。
    fun assignSlot(side: PlayerControlSlotSide, action: PlayerControlSlotAction) {
        val current = if (side == PlayerControlSlotSide.PRIMARY) primaryAction else secondaryAction
        if (action == current) return
        if (side == PlayerControlSlotSide.PRIMARY) {
            if (action == secondaryAction) {
                settingsViewModel.set(PlayerControlSlotAction.KEY_SECONDARY, primaryAction.key)
            }
            settingsViewModel.set(PlayerControlSlotAction.KEY_PRIMARY, action.key)
        } else {
            if (action == primaryAction) {
                settingsViewModel.set(PlayerControlSlotAction.KEY_PRIMARY, secondaryAction.key)
            }
            settingsViewModel.set(PlayerControlSlotAction.KEY_SECONDARY, action.key)
        }
    }

    /** 动作 → 胶囊槽位的按钮描述（可用性按当前播放状态判定）。 */
    fun slotUi(action: PlayerControlSlotAction): ControlSlotUi {
        fun openTab(tab: PanelTab) {
            tabName = tab.name
            panelOpen = true
        }
        val (enabled, active, onClick) = when (action) {
            PlayerControlSlotAction.LOOP -> Triple(
                true,
                snapshot.repeatMode != RepeatMode.OFF,
                { viewModel.cycleRepeatMode() },
            )
            PlayerControlSlotAction.PREV -> Triple(snapshot.hasPrevious, false, { viewModel.previous() })
            PlayerControlSlotAction.NEXT -> Triple(snapshot.hasNext, false, { viewModel.next() })
            PlayerControlSlotAction.SHUFFLE -> Triple(true, false, { viewModel.shuffle() })
            PlayerControlSlotAction.VOLUME -> Triple(true, false, { openTab(PanelTab.CONTROLS) })
            PlayerControlSlotAction.QUEUE -> Triple(true, false, { openTab(PanelTab.QUEUE) })
            PlayerControlSlotAction.SONG_WALL -> Triple(true, false, onOpenWall)
            // 以下动作的底层能力（喜爱 / 歌词时间轴 / 定时关闭 / 定位当前曲）本期未接：
            // 仍可被选进槽位，但按钮压暗、点了不动作，等对应功能落地后接 handler。
            PlayerControlSlotAction.LIKE,
            PlayerControlSlotAction.LYRICS_TIMELINE,
            PlayerControlSlotAction.SLEEP_TIMER,
            PlayerControlSlotAction.LOCATE,
            -> Triple(false, false, {})
        }
        return ControlSlotUi(
            action = action,
            icon = controlSlotIcon(action, snapshot.repeatMode, liked = false),
            active = active,
            enabled = enabled,
            onClick = onClick,
        )
    }

    val selectedTab = PanelTab.fromId(tabName)
    val form = runCatching { CapsuleForm.valueOf(formName) }.getOrDefault(CapsuleForm.REST)

    val configuration = LocalConfiguration.current
    val widthDp = configuration.screenWidthDp.toFloat()
    val heightDp = configuration.screenHeightDp.toFloat()
    val docked = PanelGeometry.isDock(widthDp)
    val layout = remember(widthDp, heightDp, docked) {
        PanelGeometry.resolve(widthDp, heightDp, hasHandle = true, docked = docked)
    }
    val maxPanelHeight = PanelGeometry.maxHeight(heightDp, layout).dp

    val reducedMotion = settings["reduce_motion_ui_micro_motion"].asBool() ||
        settings["reduce_motion_follow_system"].asBool()

    // 胶囊纵向偏移：读到持久化值后恢复一次（之后由用户拖拽驱动）。
    LaunchedEffect(settings["player_bottom_bar_offset"]) {
        val saved = settings["player_bottom_bar_offset"]?.toFloatOrNull()
        if (saved != null && bottomOffset == 0f) bottomOffset = saved
    }

    val track = snapshot.currentTrack
    val tabs = PanelTab.entries

    Surface(modifier = Modifier.fillMaxSize(), color = FoliaTheme.colors.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            // z-0 视觉层占位（歌词 / 背景后置，契约 17 号 §0）
            Box(modifier = Modifier.fillMaxSize())

            // 点空白关闭面板（在 Chrome 之下、面板之上）
            if (panelOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .foliaClickable {
                            panelOpen = false
                        },
                )
            }

            // 自动隐藏时，点画面空白处唤出 / 收起 Chrome（胶囊与面板各自消费自己的点击）。
            if (autoHideChrome && !panelOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(autoHideChrome) {
                            detectTapGestures {
                                chromeVisible = !chromeVisible
                            }
                        },
                )
            }
            if (chromeVisible || !autoHideChrome) {
                PlayerChrome(onBack = onBack, onOpenCommands = onOpenCommands)
            } else if (alwaysShowBack) {
                // 控件已自动隐藏，但用户要求返回键常驻：只留左上角一枚。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .safePadding(top = true)
                        .padding(top = 6.dp)
                        .padding(horizontal = FoliaSpacing.sm, vertical = FoliaSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FoliaIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        onClick = onBack,
                    )
                }
            }

            UnifiedPanel(
                visible = panelOpen,
                layout = layout,
                maxHeight = maxPanelHeight,
                tabs = tabs,
                selected = selectedTab,
                onSelect = { tabName = it.name },
                onDismiss = { panelOpen = false },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .safePadding(right = true, bottom = true)
                    .padding(
                        end = FoliaSpacing.lg,
                        bottom = PanelMetrics.bottomInset(layout) + FoliaSpacing.sm,
                    ),
                header = {
                    PanelSongHeader(
                        track = track,
                        loadCover = viewModel::loadCover,
                        onOpenTone = onOpenTone,
                        showClose = showPanelClose,
                        onClose = { panelOpen = false },
                    )
                },
                content = { tab ->
                    when (tab) {
                        PanelTab.COVER -> PanelCoverTab(
                            track = track,
                            loadCover = viewModel::loadCover,
                        )

                        PanelTab.CONTROLS -> PanelControlsTab(
                            volume = volume,
                            onVolume = viewModel::setVolume,
                            repeatMode = snapshot.repeatMode,
                            onRepeatMode = viewModel::setRepeatMode,
                            onShuffle = viewModel::shuffle,
                            onOpenAppearance = onOpenSettings,
                        )

                        PanelTab.QUEUE -> PanelQueueTab(
                            queue = queue,
                            currentIndex = snapshot.queueIndex,
                            noteIds = scratchpadNotes.keys,
                            loadCover = viewModel::loadCover,
                            onPlayAt = { index -> viewModel.playQueue(queue, index) },
                            onMoveToNext = viewModel::moveToNext,
                            onMoveToEnd = viewModel::moveToEnd,
                            onRemoveAt = viewModel::removeAt,
                            onShuffle = viewModel::shuffle,
                            onClear = viewModel::clearQueue,
                        )

                        PanelTab.NOTE -> PanelNoteTab(
                            track = track,
                            note = remember(track?.id) {
                                track?.let { viewModel.noteFlow(it.id) } ?: flowOf("")
                            },
                            onSave = { text -> track?.let { viewModel.saveNote(it.id, text) } },
                        )

                        PanelTab.ACCOUNT -> PanelAccountTab(snapshot = snapshot)

                        PanelTab.LOCAL -> PanelLocalTab(
                            trackCount = tracks.size,
                            scanning = scanning,
                            onRefresh = viewModel::refreshLibrary,
                        )

                        PanelTab.CONSOLE -> PanelConsoleTab(
                            snapshot = snapshot,
                            onOpenTone = onOpenTone,
                        )

                        PanelTab.EQUALIZER -> PanelEqualizerTab(onOpenTone = onOpenTone)

                        PanelTab.SOURCE -> PanelSourceTab(track = track)

                        PanelTab.ONLINE_LYRICS -> PanelPlaceholderTab(
                            title = "歌词",
                            gap = "歌词层按约定后置（15 / 16 号契约）",
                        )

                        PanelTab.AI_DIRECTOR -> PanelPlaceholderTab(
                            title = "AI 导演",
                            gap = "需要 AI 服务与主题生成接口，本期未接",
                        )
                    }
                },
            )

            if (showScratchpadHandle && !panelOpen && track != null) {
                ScratchpadHandle(
                    style = scratchpadStyle,
                    position = scratchpadPosition,
                    onClick = {
                        tabName = PanelTab.NOTE.name
                        panelOpen = true
                    },
                    modifier = Modifier.align(Alignment.CenterStart),
                )
            }

            PlayerCapsule(
                form = form,
                track = track,
                snapshot = snapshot,
                loadCover = viewModel::loadCover,
                onTapForm = {
                    formName = if (form == CapsuleForm.REST) {
                        CapsuleForm.EXPANDED.name
                    } else {
                        CapsuleForm.REST.name
                    }
                },
                onPlayPause = viewModel::togglePlayback,
                onNext = viewModel::next,
                onPrevious = viewModel::previous,
                onSeek = viewModel::seekTo,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onShuffle = viewModel::shuffle,
                onOpenPanel = { panelOpen = true },
                reducedMotion = reducedMotion,
                initialOffsetDp = bottomOffset,
                onOffsetSettled = { value ->
                    bottomOffset = value
                    settingsViewModel.set("player_bottom_bar_offset", value.toString())
                },
                primarySlot = slotUi(primaryAction),
                secondarySlot = slotUi(secondaryAction),
                onSlotLongPress = { pickerSide = it },
                hideProgress = hideProgress,
                hidePanelButton = hidePanelButton,
                alwaysShowSwitchButtons = alwaysShowSwitch,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .safePadding(bottom = true)
                    .widthIn(
                        max = if (docked) {
                            CapsuleGeometry.dockCapsuleWidth(widthDp).dp
                        } else {
                            560.dp
                        },
                    )
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (docked) {
                            CapsuleGeometry.dockEdgePad(widthDp).dp
                        } else {
                            FoliaSpacing.lg
                        },
                        vertical = FoliaSpacing.sm,
                    ),
            )

            // 槽位更换浮层：停在胶囊上方，高度按当前形态算，再叠上用户拖出来的偏移。
            pickerSide?.let { side ->
                val capsuleHeight = CapsuleGeometry.contentHeight(
                    form,
                    CapsuleGeometry.expandedHeight(30f, 22f),
                )
                PlayerControlSlotPicker(
                    side = side,
                    current = if (side == PlayerControlSlotSide.PRIMARY) primaryAction else secondaryAction,
                    other = if (side == PlayerControlSlotSide.PRIMARY) secondaryAction else primaryAction,
                    repeatMode = snapshot.repeatMode,
                    bottomPadding = capsuleHeight.dp + 20.dp + bottomOffset.dp,
                    onSelect = { action ->
                        assignSlot(side, action)
                        pickerSide = null
                    },
                    onOpenSettings = {
                        pickerSide = null
                        onOpenSettings()
                    },
                    onDismiss = { pickerSide = null },
                )
            }
        }
    }
}

/** 顶部 Chrome（返回 / 命令面板），独立于视觉层（契约 17 号 §0 硬规则 3）。调音入口在面板头部。 */
@Composable
private fun PlayerChrome(onBack: () -> Unit, onOpenCommands: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 契约 22 号 §3.3：播放页左上返回键 margin-top = top + 6px。
            .safePadding(top = true)
            .padding(top = 6.dp)
            .padding(horizontal = FoliaSpacing.sm, vertical = FoliaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FoliaIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "返回",
            onClick = onBack,
        )
        Text(
            text = "正在播放",
            color = FoliaTheme.colors.primary,
            fontSize = FoliaType.headline,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = FoliaSpacing.sm),
        )
        FoliaIconButton(
            icon = Icons.Filled.Bolt,
            contentDescription = "命令面板",
            onClick = onOpenCommands,
        )
    }
}

/** 面板顶部歌曲行（`FOLDED_PX` 行高 40dp）。 */
@Composable
private fun PanelSongHeader(
    track: Track?,
    loadCover: suspend (Long, Int) -> Bitmap?,
    onOpenTone: () -> Unit,
    showClose: Boolean,
    onClose: () -> Unit,
) {
    val colors = FoliaTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FoliaCover(
            key = track?.albumId,
            load = { if (track != null) loadCover(track.albumId, 80) else null },
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(FoliaRadius.md)),
            contentDescription = track?.title,
            placeholder = sampleCoverFor(track?.albumId),
        )
        Spacer(Modifier.width(FoliaSpacing.sm))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track?.title ?: "未在播放",
                color = colors.primary,
                fontSize = FoliaType.row,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track?.displaySubtitle ?: "—",
                color = colors.textSecondary,
                fontSize = FoliaType.hint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // 调音的唯一常驻入口放在面板头部：播放页右上角那枚已按需求撤掉，
        // 但调音不是"面板里的一个页签"，它是整页，所以入口要独立于页签存在。
        FoliaIconButton(
            icon = Icons.Filled.Tune,
            contentDescription = "调音",
            onClick = onOpenTone,
            size = 28.dp,
            iconSize = 16.dp,
            tint = colors.textSecondary,
        )
        if (showClose) {
            FoliaIconButton(
                icon = Icons.Filled.Close,
                contentDescription = "关闭面板",
                onClick = onClose,
                size = 28.dp,
                iconSize = 16.dp,
                tint = colors.textSecondary,
            )
        }
    }
}

private fun String?.asBool(): Boolean = this == "true"


/**
 * 便签把手：贴在播放页左缘的一小截「纸边」。
 *
 * 三档样式（设置 `scratchpad_handle_style`）：strip 短条 / line 竖线 / dot 圆点 / shapes 菱形。
 * 纵向位置由 `scratchpad_handle_position`（0..1）映射到画面中部 ±120dp——贴边的把手不该跑到
 * 系统栏或胶囊底下去。
 */
@Composable
private fun ScratchpadHandle(
    style: String,
    position: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FoliaTheme.colors
    val offsetY = ((position - 0.5f) * 240f).dp
    Box(
        modifier
            .offset(y = offsetY)
            .size(width = 24.dp, height = 48.dp)
            .foliaClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when (style) {
            "line" -> Box(
                Modifier
                    .size(width = 2.dp, height = 40.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(colors.primary.copy(alpha = 0.34f)),
            )
            "dot" -> Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.72f)),
            )
            "shapes" -> Box(
                Modifier
                    .size(9.dp)
                    .graphicsLayer { rotationZ = 45f }
                    .background(colors.accent.copy(alpha = 0.72f), RoundedCornerShape(2.dp)),
            )
            else -> Box(
                Modifier
                    .size(width = 26.dp, height = 4.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(colors.primary.copy(alpha = 0.34f)),
            )
        }
    }
}
