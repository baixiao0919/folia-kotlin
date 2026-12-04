package dev.folia.domain.model

/**
 * bravais 动态层数值真源（契约 18 号 §4.1–§4.4）。
 *
 * UI 层禁止再写这些数字：翻牌 / 缝 / 相机 / 倾斜 / 降级的时长与缓动都从这里取。
 */
object BravaisMotion {
    // —— D1 磁贴翻牌 ——
    /** 前半段转到 90°。 */
    const val FLIP_OUT_MS = 150

    /** 后半段转回。 */
    const val FLIP_IN_MS = 210

    /** 两段合计 = wall 引擎 `FLIP_DURATION_MS`。 */
    const val FLIP_TOTAL_MS = FLIP_OUT_MS + FLIP_IN_MS

    // —— D2 缝开合 + 相机让位 ——
    const val SEAM_TWEEN_MS = 360
    const val CAMERA_TWEEN_MS = 420

    // —— D4 缝内容翻转 ——
    const val SEAM_FLIP_OUT_MS = 160
    const val SEAM_FLIP_IN_MS = 240

    // —— D3 倾斜 ——
    /** 裂缝先走一小段再转，比开口与相机慢，三者一起落定。 */
    const val TILT_IN_DELAY_MS = 120
    const val TILT_IN_MS = 950

    /** 回正跟着缝合上走。 */
    const val TILT_OUT_MS = 500

    /** ease-in-out，两端都平 `[.45, 0, .2, 1]`。 */
    val TILT_EASING = floatArrayOf(0.45f, 0f, 0.2f, 1f)

    // —— D7 聚焦卡展开（块内让位）——
    /** 让位弹簧：mass 1 / stiffness 300 / damping 34（阻尼比 ≈0.98，几乎临界阻尼，不过冲）。 */
    const val REFLOW_STIFFNESS = 300f
    const val REFLOW_DAMPING = 34f

    /** 块内最大位移（一块宽）走到静止的时长（弹簧包络 e^(−17t) 降到 0.5/816 的时刻）。 */
    const val REFLOW_MS = 440

    /** 让位曲线：临界阻尼的收尾形（快起、长尾、无回弹）。 */
    val REFLOW_EASING = floatArrayOf(0.16f, 1f, 0.3f, 1f)

    /** 展开卡控件行的出现：起步后 140ms 起、240ms 内自下方 12dp 淡入。 */
    const val REFLOW_CONTROLS_DELAY_MS = 140
    const val REFLOW_CONTROLS_MS = 240
    const val REFLOW_CONTROLS_RISE_DP = 12

    // —— D6 进/出层交接（本期以整层淡入淡出代替完整 handoff）——
    const val HANDOFF_IN_MS = 260
    const val HANDOFF_OUT_MS = 180

    // —— D5 降低动态 ——
    /** 翻牌与整墙波次换成 0.18s 淡入淡出。 */
    const val REDUCED_FADE_MS = 180

    /** 正常档逐磁贴错开的步长。 */
    const val WAVE_STEP_MS = 24

    /** 磁贴波次延迟：降级档同拍（0），正常档逐磁贴错开。 */
    fun waveDelayMs(index: Int, reducedMotion: Boolean): Int =
        if (reducedMotion) 0 else (index.coerceAtLeast(0)) * WAVE_STEP_MS

    /** 翻牌时长：降级走 180ms 淡化，正常走两段合计 360ms。 */
    fun flipDurationMs(reducedMotion: Boolean): Int =
        if (reducedMotion) REDUCED_FADE_MS else FLIP_TOTAL_MS

    /**
     * 倾斜是否生效。
     *
     * 横条在场 / 有限拼贴（过滤、批量、只看隐藏）/ 降级动效 → 不倾斜。
     */
    fun tiltApplies(reducedMotion: Boolean, hasBanner: Boolean, finiteCollage: Boolean): Boolean =
        !reducedMotion && !hasBanner && !finiteCollage

    /** 目标倾斜角；不生效时为 0。 */
    fun resolveTiltDeg(
        baseDeg: Float,
        reducedMotion: Boolean,
        hasBanner: Boolean = false,
        finiteCollage: Boolean = false,
    ): Float = if (tiltApplies(reducedMotion, hasBanner, finiteCollage)) baseDeg else 0f

    /** 倾斜补间时长：入用 TILT_IN，出用 TILT_OUT。 */
    fun tiltDurationMs(toDeg: Float): Int = if (toDeg == 0f) TILT_OUT_MS else TILT_IN_MS

    /** 倾斜补间延迟：只有入场延迟 0.12s，回正不等。 */
    fun tiltDelayMs(toDeg: Float): Int = if (toDeg == 0f) 0 else TILT_IN_DELAY_MS
}
