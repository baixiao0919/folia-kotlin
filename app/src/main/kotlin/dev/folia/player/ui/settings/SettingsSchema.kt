package dev.folia.player.ui.settings

import dev.folia.domain.model.PlayerControlSlotAction

/**
 * 设置项注册表（契约 19/23 号）。**每一项都是可施工的真实设置**：
 * `id` = 存储键（原样沿用 sonnet），`default` = 默认值，`kind` = 控件形态。
 *
 * 只收录「本地真实生效」的项；歌词样式/背景视觉（15/16 号）、液态玻璃、云端缓存、
 * 桌面专属（🖥️）、在线音源与 AI（需网络/凭证）按契约排除，不在导航中伪造入口。
 * 每项的默认值与键名逐条取自契约 23 号 §三。
 */
enum class SettingKind { TOGGLE, SEGMENTED, SLIDER, SELECT, PICTURE }

data class SettingOption(val value: String, val label: String)

data class SettingSpec(
    val id: String,
    val title: String,
    val kind: SettingKind,
    val default: String,
    val subtitle: String? = null,
    val options: List<SettingOption> = emptyList(),
    val min: Float = 0f,
    val max: Float = 1f,
    val step: Float = 0f,
    val unit: String = "",
    val visible: (Map<String, String>) -> Boolean = { true },
)

data class SettingsPage(val id: String, val group: String, val title: String, val specs: List<SettingSpec>)

object SettingsSchema {

    private fun opts(vararg pairs: Pair<String, String>): List<SettingOption> =
        pairs.map { SettingOption(it.first, it.second) }

    private fun toggle(
        id: String, title: String, default: Boolean, subtitle: String? = null,
        visible: (Map<String, String>) -> Boolean = { true },
    ) = SettingSpec(id, title, SettingKind.TOGGLE, default.toString(), subtitle, visible = visible)

    private fun seg(
        id: String, title: String, default: String, options: List<SettingOption>,
        subtitle: String? = null, visible: (Map<String, String>) -> Boolean = { true },
    ) = SettingSpec(id, title, SettingKind.SEGMENTED, default, subtitle, options, visible = visible)

    private fun slider(
        id: String, title: String, default: Float, min: Float, max: Float, step: Float = 0f,
        unit: String = "", subtitle: String? = null, visible: (Map<String, String>) -> Boolean = { true },
    ) = SettingSpec(id, title, SettingKind.SLIDER, default.toString(), subtitle, min = min, max = max, step = step, unit = unit, visible = visible)

    private fun select(
        id: String, title: String, default: String, options: List<SettingOption>,
        subtitle: String? = null, visible: (Map<String, String>) -> Boolean = { true },
    ) = SettingSpec(id, title, SettingKind.SELECT, default, subtitle, options, visible = visible)

    private fun picture(
        id: String, title: String, default: String, options: List<SettingOption>,
        subtitle: String? = null, visible: (Map<String, String>) -> Boolean = { true },
    ) = SettingSpec(id, title, SettingKind.PICTURE, default, subtitle, options, visible = visible)

    private fun isOn(state: Map<String, String>, id: String): Boolean = state[id] == "true"

    // ---- 界面 / 外观（歌词动画、场景、壁纸按契约 🚫 排除）----
    private val appearance = SettingsPage(
        id = "appearance", group = "界面", title = "外观",
        specs = listOf(
            seg("theme_preset", "主题预设", "default", opts("default" to "默认", "custom" to "自定义")),
            toggle("auto_switch_song_theme", "按歌曲自动切换主题", false),
            toggle(
                "auto_generate_song_theme", "自动生成歌曲主题", false,
                visible = { isOn(it, "auto_switch_song_theme") },
            ),
            seg(
                "theme_generation_source", "主题生成来源", "ai",
                opts("ai" to "AI", "cover" to "封面取色"),
            ),
            toggle("prefer_custom_theme", "优先自定义主题", false),
            toggle("keyword_coloring_enabled", "全局关键词着色", true),
        ),
    )

    // ---- 界面 / 播放页（背景视频等按「背景暂缓」排除）----
    private val player = SettingsPage(
        id = "player", group = "界面", title = "播放页",
        specs = listOf(
            picture(
                "playback_entry_view", "播放页进入视图", "player",
                opts("player" to "播放页", "lattice" to "队列拼贴", "stay" to "停留"),
            ),
            seg("lattice_wall_form", "队列拼贴形态", "poster", opts("poster" to "海报", "radio" to "电台")),
            toggle("lattice_vignette", "拼贴暗角", true),
            toggle("lattice_poster_tint", "海报叠色", true),
            toggle(
                "lattice_poster_tint_custom_color", "自定义叠色", false,
                visible = { isOn(it, "lattice_poster_tint") },
            ),
            slider(
                "lattice_poster_tint_intensity", "叠色强度", 0.5f, 0f, 1f, 0.01f,
                visible = { isOn(it, "lattice_poster_tint") },
            ),
            toggle("lattice_badge_current_only", "仅当前卡显示角标", false),
            toggle("auto_hide_player_chrome", "自动隐藏播放页控件", false),
            toggle(
                "auto_hide_cursor_with_player_chrome", "随控件一起隐藏光标", true,
                visible = { isOn(it, "auto_hide_player_chrome") },
            ),
            toggle("hide_player_progress_bar", "隐藏播放进度条", false),
            toggle("hide_player_translation_subtitle", "隐藏翻译字幕", false),
            toggle("hide_player_right_panel_button", "隐藏右侧面板按钮", false),
            toggle("always_show_player_back_button", "总是显示返回键", false),
            toggle("always_show_track_switch_buttons", "总是显示切歌键", true),
            toggle("show_open_panel_close_button", "面板显示关闭键", true),
            seg("stage_track_pill_mode", "舞台曲目标签", "auto", opts("auto" to "自动", "always" to "常显", "never" to "不显示")),
            slider(
                "stage_track_pill_timeout", "标签停留时长", 10f, 3f, 60f, 0f, unit = "s",
                visible = { it["stage_track_pill_mode"] == "auto" },
            ),
            toggle("stage_track_pill_on_home", "首页显示舞台标签", false),
            toggle("stage_track_pill_in_obs", "OBS 中显示舞台标签", false),
        ),
    )

    // ---- 界面 / 主页与歌单（grid 参数；suite/bravais 由专门组件渲染）----
    private val home = SettingsPage(
        id = "home", group = "界面", title = "主页与歌单",
        specs = listOf(
            picture("grid3d_card_style", "网格卡片样式", "image", opts("image" to "图片", "card" to "卡片")),
            toggle("remember_home_card_position", "记住首页卡片位置", true),
            toggle("grid_view_full_bleed_cover", "网格全出血封面", false),
            toggle(
                "grid_view_square_card", "方形卡片", false,
                visible = { isOn(it, "grid_view_full_bleed_cover") },
            ),
            slider("grid_view_min_card_scale", "卡片最小缩放", 0.45f, 0.2f, 1.1f, 0.01f),
            slider("grid_view_min_card_opacity", "卡片最小透明度", 0.4f, 0f, 1f, 0.01f),
            toggle("scratchpad_show_handle", "显示便签把手", true),
            picture(
                "scratchpad_handle_style", "把手样式", "strip",
                opts("strip" to "条", "line" to "线", "dot" to "点", "shapes" to "图形"),
            ),
            slider("scratchpad_handle_position", "把手位置", 0.5f, 0f, 1f, 0.01f),
        ),
    )

    // ---- 界面 / 动画与性能 ----
    private val graphics = SettingsPage(
        id = "graphics", group = "界面", title = "动画与性能",
        specs = listOf(
            toggle("folia_ai_inference_disabled", "禁用 AI 推理", true),
            toggle("enable_static_mode", "静态模式", false),
            toggle("disable_home_dynamic_background", "禁用首页动态背景", false),
            toggle("enable_player_page_native_blur", "播放页原生模糊", false),
            toggle("visualizer_frame_rate", "限制歌词帧率", true),
            seg(
                "visualizer_frame_rate_value", "帧率上限", "120",
                opts("30" to "30", "60" to "60", "90" to "90", "120" to "120"),
                visible = { isOn(it, "visualizer_frame_rate") },
            ),
            seg("lyric_render_scale", "歌词渲染倍率", "1", opts("0.5" to "0.5×", "0.75" to "0.75×", "1" to "1×", "1.5" to "1.5×", "2" to "2×")),
            seg("lyric_antialias", "歌词抗锯齿", "auto", opts("auto" to "自动", "on" to "开", "off" to "关")),
            toggle("glow_blur_quantize", "辉光量化修复", false),
            toggle("reduce_motion_follow_system", "跟随系统降低动态", false),
            toggle("reduce_motion_lattice", "降低拼贴动态", false),
            toggle("reduce_motion_transition_overlay", "降低转场覆盖动画", false),
            toggle("reduce_motion_collection_morph", "降低集合变形动画", false),
            toggle("reduce_motion_monet_background", "降低莫奈背景动画", false),
            toggle("reduce_motion_ui_micro_motion", "降低控件微动效", false),
            toggle("reduce_motion_settings_scroll", "降低设置滚动动画", false),
        ),
    )

    // ---- 音乐 / 播放控制 ----
    private val playback = SettingsPage(
        id = "playback", group = "音乐", title = "播放控制",
        specs = listOf(
            toggle("automix_enabled", "无缝过渡", false),
            seg("transition_mode", "过渡模式", "crossfade", opts("crossfade" to "淡入淡出", "automix" to "自动混音")),
            slider(
                "crossfade_max_seconds", "淡入淡出时长", 5f, 1f, 25f, unit = "s",
                visible = { it["transition_mode"] != "automix" },
            ),
            toggle("transition_performance", "过渡性能模式", false),
            toggle("transition_animation_ring", "过渡环形动画", false),
            toggle("transition_animation_card", "过渡卡片动画", false),
            seg("replay_gain_mode", "响度归一", "auto", opts("off" to "关", "auto" to "自动", "track" to "单曲", "album" to "专辑")),
            toggle("playback_fade", "播放淡入淡出", true),
            // 胶囊右侧两个可定制槽位（契约 20 号 §4.1）：和长按槽位打开的浮层读写同一组键。
            select(
                PlayerControlSlotAction.KEY_PRIMARY, "胶囊主槽位",
                PlayerControlSlotAction.DEFAULT_PRIMARY.key,
                PlayerControlSlotAction.entries.map { SettingOption(it.key, it.label) },
            ),
            select(
                PlayerControlSlotAction.KEY_SECONDARY, "胶囊副槽位",
                PlayerControlSlotAction.DEFAULT_SECONDARY.key,
                PlayerControlSlotAction.entries.map { SettingOption(it.key, it.label) },
            ),
            seg("queue_default_behavior", "入队行为", "append", opts("append" to "追加", "next" to "下一首")),
            toggle("auto_skip_unplayable", "自动跳过不可播", false),
            toggle("shuffle_round_no_repeat", "打乱一轮不重复", false),
        ),
    )

    // ---- 音乐 / 歌词（样式与背景视觉排除，仅保留数据/匹配类）----
    private val lyrics = SettingsPage(
        id = "lyrics", group = "音乐", title = "歌词",
        specs = listOf(
            toggle("auto_use_best_lyric", "自动选择最佳歌词", true),
            toggle("keep_provider_word_timing", "保留音源逐字时序", true),
            seg("local_lyrics_priority", "本地歌词优先", "local", opts("local" to "本地", "online" to "在线")),
            toggle("auto_ai_lyric_segmentation", "AI 自动断句", false),
        ),
    )

    // ---- 应用 / 通用 ----
    private val general = SettingsPage(
        id = "general", group = "应用", title = "通用",
        specs = listOf(
            select(
                "app_language", "语言", "system",
                opts("system" to "跟随系统", "zh-CN" to "简体中文", "zh-TW" to "繁體中文", "en" to "English", "in" to "Bahasa", "vi" to "Tiếng Việt"),
            ),
            toggle("auto_play_on_launch", "启动时自动播放", false),
            toggle("auto_jump_to_visualizer_on_launch", "启动时进入播放页", false),
            toggle("open_player_on_launch", "启动时打开播放器", false),
            seg("ponder_hint_visibility", "思索提示", "unseen", opts("always" to "始终", "unseen" to "未读时", "off" to "关闭")),
            toggle("ponder_touch_button", "思索触控按钮", true),
            toggle("keep_screen_awake", "保持屏幕常亮", false),
        ),
    )

    // ---- 应用 / 快捷操作 ----
    private val interaction = SettingsPage(
        id = "interaction", group = "应用", title = "快捷操作",
        specs = listOf(
            seg("grid_slide_target", "网格滑动目标", "filter", opts("filter" to "筛选", "command-palette" to "命令面板")),
            toggle("grid_palette_hotkey", "裸按 S 筛选", false),
        ),
    )

    // ---- 应用 / 存储与备份 ----
    private val storage = SettingsPage(
        id = "storage", group = "应用", title = "存储与备份",
        specs = listOf(
            toggle("enable_media_cache", "启用媒体缓存", true),
            toggle("prebuild_tracks", "预构建曲目", true),
            toggle("local_library_auto_scan", "本地曲库自动扫描", false),
        ),
    )

    // ---- 音乐 / 账号与登录 ----
    private val account = SettingsPage(
        id = "account", group = "音乐", title = "账号与登录",
        specs = emptyList(),
    )

    // ---- 高级 / 模组 ----
    private val mods = SettingsPage(
        id = "mods", group = "高级", title = "模组",
        specs = listOf(
            toggle("enable_mod_system", "启用模组系统", true),
        ),
    )

    // ---- 高级 / 开发者 ----
    private val developer = SettingsPage(
        id = "developer", group = "高级", title = "开发者",
        specs = listOf(
            toggle("perf_diagnostics", "性能诊断", false),
            toggle("console_log_capture", "控制台日志捕获", false),
        ),
    )

    val groups: List<String> = listOf("界面", "音乐", "应用", "高级")

    val pages: List<SettingsPage> = listOf(
        appearance, player, home, graphics, playback, account, lyrics, general, interaction, storage, mods, developer,
    )

    fun pagesOf(group: String): List<SettingsPage> = pages.filter { it.group == group }

    fun page(id: String): SettingsPage? = pages.firstOrNull { it.id == id }
}
