package dev.folia.player.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 尺寸 / 圆角 / 间距 / 字号 / 动效 Token 单一真源（设计文档 06 号 §4–9）。
 *
 * 换算规范（08 号 §2）：1 CSS px = 1.dp；字号用 sp（跟随系统字体缩放）。
 * UI 代码禁止出现裸 `16.dp` / `13.sp` / `Color(0xFF…)` / `300` 等魔法数——
 * 一律引用这里的常量（本文件是唯一允许出现字面量的地方）。
 */
object FoliaSpacing {
    /** 4dp */
    val xs: Dp = 4.dp

    /** 8dp */
    val sm: Dp = 8.dp

    /** 12dp */
    val md: Dp = 12.dp

    /** 16dp */
    val lg: Dp = 16.dp

    /** 24dp */
    val xl: Dp = 24.dp

    /** 32dp */
    val xxl: Dp = 32.dp
}

object FoliaRadius {
    /** 6dp 标签 */
    val sm: Dp = 6.dp

    /** 8dp 图标钮 */
    val md: Dp = 8.dp

    /** 10dp 行 / 输入 */
    val lg: Dp = 10.dp

    /** 12dp 卡片 */
    val xl: Dp = 12.dp

    /** 16dp 设置窗 */
    val window: Dp = 16.dp

    /** 全圆角（胶囊 / 页签） */
    val pill: RoundedCornerShape = RoundedCornerShape(percent = 50)
}

object FoliaSize {
    /** 40dp 开关宽（kit/Toggle.tsx） */
    val toggleWidth: Dp = 40.dp

    /** 24dp 开关高 */
    val toggleHeight: Dp = 24.dp

    /** 32dp 页头图标钮 */
    val iconButton: Dp = 32.dp

    /** 48dp 播放键（FloatingPlayerControls 展开态） */
    val playButton: Dp = 48.dp

    /** 40dp 队列行（浮岛） */
    val queueRow: Dp = 40.dp

    /** 48dp 最小触控热区（Android 无障碍规范） */
    val touchTarget: Dp = 48.dp
}

object FoliaType {
    /** 13sp/20sp 设置行主文字 */
    val row: TextUnit = 13.sp
    val rowLineHeight: TextUnit = 20.sp

    /** 14sp/20sp 设置行强调 */
    val rowEmphasis: TextUnit = 14.sp

    /** 12sp/18sp 行说明 */
    val hint: TextUnit = 12.sp
    val hintLineHeight: TextUnit = 18.sp

    /** 12sp/19sp 行注释 */
    val note: TextUnit = 12.sp
    val noteLineHeight: TextUnit = 19.sp

    /** 11sp/18sp 行标签 */
    val tag: TextUnit = 11.sp
    val tagLineHeight: TextUnit = 18.sp

    /** 13sp/19sp 队列标题 */
    val queueTitle: TextUnit = 13.sp
    val queueTitleLineHeight: TextUnit = 19.sp

    /** 12sp/17sp 队列副标题 */
    val queueSubtitle: TextUnit = 12.sp
    val queueSubtitleLineHeight: TextUnit = 17.sp

    /** 13sp 面板页签 */
    val panelTab: TextUnit = 13.sp

    /** 15sp 页面主标题 */
    val title: TextUnit = 15.sp

    /** 20sp 页面大标题 */
    val headline: TextUnit = 20.sp

    /** 24sp 首页标题（text-2xl） */
    val homeTitle: TextUnit = 24.sp

    /** 14sp 首页卡片标题（Grid3DSlider text-sm bold） */
    val cardTitle: TextUnit = 14.sp

    /** 12sp 首页卡片副标题（text-xs） */
    val cardSubtitle: TextUnit = 12.sp

    /** 12sp 一级页签（手机档 text-xs；PC md 档 14sp 用 homeTabLg） */
    val homeTab: TextUnit = 12.sp
    val homeTabLg: TextUnit = 14.sp
}

object FoliaMotion {
    /** 120ms 颜色 / 控件应答 / tooltip */
    const val fastMs = 120

    /** 220ms 短程位移（开关拇指、选项标记、页入场） */
    const val moveMs = 220

    /** 300ms 行 / 折叠组开合 */
    const val unfoldMs = 300

    /** 480ms 展开 / 跨位移动 */
    const val showMs = 480

    /** 2200ms 落位行描边闪现 */
    const val flashMs = 2200

    /** 400ms tooltip 悬停延迟 */
    const val tooltipDelayMs = 400

    /** 1600ms 「已完成」确认停留 */
    const val confirmMs = 1600
}

object FoliaEase {
    /** cubic-bezier(.22, 1, .36, 1) —— 出场快、落定软 */
    val out = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** cubic-bezier(.4, 0, .2, 1) —— 两端均匀（颜色用） */
    val standard = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

    /** cubic-bezier(.65, 0, .35, 1) —— 两端慢（位移落位用） */
    val inOut = androidx.compose.animation.core.CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
}

/** 响应式断点宽度（08 号 §10）：compact / medium / expanded。 */
object FoliaBreakpoint {
    const val mediumMinDp = 600
    const val expandedMinDp = 840
}

/**
 * 首页横滑卡流几何（Grid3DSlider.tsx 逐条提取；08 号 §2：世界/布局几何按 1 CSS px = 1 dp）。
 *
 * A 套（1D 线性滑轨）专属，与 `FoliaHexGrid`（B 套 hex 六边形墙）互不引用、互不混用
 * （契约 10 号 §0/§13.4）。原 `FoliaGrid` 更名而来，避免与 B 套语义混淆（§13.2 D3）。
 */
object FoliaCardRail {
    /** 48px 卡间距（GRID3D_CARD_GAP） */
    val cardGap: Dp = 48.dp

    /** 192px 封面：窄视口档（<768px 手机竖屏） */
    val coverCompact: Dp = 192.dp

    /** 218px 封面：普通桌面档（768–1439）；平板映射到本档 */
    val coverRegular: Dp = 218.dp

    /** 312px 封面：大桌面档（≥1440px）；平板横屏映射到本档 */
    val coverLarge: Dp = 312.dp

    /** 96px 滑轨上下留白（py-24） */
    val verticalPadding: Dp = 96.dp

    /** 600px 变换作用距离：超出此距离的卡片缩到最小档（maxDist） */
    val transformRange: Dp = 600.dp

    /** 缩放峰值：card 样式 1.2 / image 样式 1.25（grid3dCardStyle 分支） */
    const val peakScaleCard = 1.2f
    const val peakScaleImage = 1.25f

    /** 0.5 最远端缩放（minScale） */
    const val minScale = 0.5f

    /** 0.15 最远端透明度（Math.max(0.15, 1 - 0.85t)） */
    const val minOpacity = 0.15f
    const val opacityFalloff = 0.85f

    /** 6px 焦点卡上浮（y = -6 * (1 - t)） */
    val focusLift: Dp = 6.dp

    /** 10 − 9t 的 z 序（10 近端 / 1 远端） */
    const val maxZ = 10f
    const val zFalloff = 9f
}

/** 首页页签胶囊（Grid3DHomeTabs.tsx / GridViewTabs.tsx 逐条提取）。 */
object FoliaTab {    /** 容器 p-1（4px）与 rounded-3xl（24px） */
    val containerPadding: Dp = 4.dp
    val containerRadius: Dp = 24.dp

    /** 一级页签项 px-4 / py-1.5 */
    val itemPaddingH: Dp = 16.dp
    val itemPaddingV: Dp = 6.dp

    /** 一级页签最宽文本截断（max-w-[9rem]） */
    val itemMaxLabelWidth: Dp = 144.dp

    /** 二级 section 胶囊：容器 h-7 p-0.5，项 h-6 px-3 */
    val sectionHeight: Dp = 28.dp
    val sectionPadding: Dp = 2.dp
    val sectionItemHeight: Dp = 24.dp
    val sectionItemPaddingH: Dp = 12.dp

    /** 2px 焦点卡描边（image 样式 ring-2） */
    val focusRing: Dp = 2.dp

    /** M60：选中胶囊滑块 spring(stiffness 460, damping 36, mass 0.9) → dampingRatio = 36/(2·√460·0.9) ≈ 0.885 */
    const val snapDampingRatio = 0.885f
    const val snapStiffness = 460f
}

/**
 * 设置页控件几何（契约 11 号 §8 补齐 kit 时的取值）。
 *
 * 与页面级 Token 分开放：这些值只服务 [dev.folia.player.ui.kit] 里的通用控件，
 * 业务页面不直接引用，避免把「控件长相」散到各处。
 */
object FoliaControl {
    /** 分段控件整高（含内边距） */
    val segmentHeight: Dp = 36.dp

    /** 分段容器内边距（原版 p-0.75 ≈ 3px） */
    val segmentInset: Dp = 3.dp

    /** 分段项左右留白 */
    val segmentItemPaddingH: Dp = 10.dp

    /** 胶囊小标签高度 */
    val chipHeight: Dp = 30.dp

    /** 图片选项的色样高度 */
    val picturePreviewHeight: Dp = 44.dp

    /** 选中描边宽度 */
    val selectionBorder: Dp = 2.dp

    /** 设置分组内的行间距 */
    val groupGap: Dp = 12.dp
}

/**
 * 播放页玻璃面板专用色（契约 20 号 §2.1）。
 *
 * 放在 token 文件里，UI 代码因此不需要出现裸色值。
 * 注意：Android 无 CSS `backdrop-blur`，玻璃底以高不透明度近似（见偏差登记 D9），
 * 所以这里的 alpha 比 sonnet 的 `.8` 略高，保证叠在封面上仍能读清文字。
 */
object FoliaPanelColors {
    /** 暗色玻璃底（rgba(28,28,31,.8) 的基色）。 */
    val glassDark = Color(0xFF1C1C1F)

    /** 日光玻璃底（rgba(244,244,245,.8) 的基色）。 */
    val glassLight = Color(0xFFF4F4F5)

    /** 暗色面板描边 rgba(255,255,255,.09)。 */
    val edgeDark = Color(0x17FFFFFF)

    /** 日光面板描边 rgba(0,0,0,.06)。 */
    val edgeLight = Color(0x0F000000)

    /** 喜欢心（暗）。 */
    val likeDark = Color(0xFFF2607A)

    /** 喜欢心（日光）。 */
    val likeLight = Color(0xFFE0354F)

    /** 面板内抬升层（--st-raise 覆写，暗）。 */
    val raiseDark = Color(0x2EFFFFFF)

    /** 面板玻璃底不透明度：暗色无模糊需略高。 */
    const val GLASS_ALPHA_DARK = 0.92f

    /** 面板玻璃底不透明度：日光。 */
    const val GLASS_ALPHA_LIGHT = 0.95f
}
