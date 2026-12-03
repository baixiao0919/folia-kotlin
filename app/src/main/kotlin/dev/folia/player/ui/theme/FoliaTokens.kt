package dev.folia.player.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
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
