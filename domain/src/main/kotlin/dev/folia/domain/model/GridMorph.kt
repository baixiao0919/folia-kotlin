package dev.folia.domain.model

/**
 * grid 移形换影 / 级联入场数值真源（契约 18 号 §4.5 / 21 号 §3.3）。
 */
object GridMorph {
    /** 覆盖层 z-index。 */
    const val Z_INDEX = 50

    /** 最小矩形宽：小于它不参与飞行。 */
    const val MIN_RECT_WIDTH = 48f

    /** 观察窗口。 */
    const val OBSERVATION_WINDOW_MS = 450

    /** 计划过期。 */
    const val PLAN_TTL_MS = 2400

    /** 级联推进距离上限。 */
    const val MAX_TRAVEL = 260f

    /** 推进距离 = min(w,h) × 0.32，封顶 260。 */
    const val TRAVEL_RATIO = 0.32f

    /** 错峰上限 0.32s。 */
    const val MAX_DELAY_S = 0.32f

    /** 级联不倾斜（rotate = 0）。 */
    const val ROTATE_DEG = 0f

    /**
     * 单卡推进时长（ms）。
     *
     * 契约 18 号 §4.5 只给了错峰与推进距离，没给单卡时长；
     * 取 320ms（= 错峰上限）保证「最后一张起步时，第一张刚好落定」，波次不拖尾。
     */
    const val CASCADE_MS = 320

    /** 推进起点缩放：轻微放大到 1.0，避免「凭空出现」的突兀感。 */
    const val CASCADE_MIN_SCALE = 0.94f

    /** 推进方向的纵向分量（正 = 自下而上浮入）。 */
    const val CASCADE_FROM_BELOW = 1f

    /** 级联推进距离。 */
    fun entranceTravel(width: Float, height: Float): Float =
        minOf(minOf(width, height) * TRAVEL_RATIO, MAX_TRAVEL)

    /**
     * 级联错峰：`delay = min(0.04 + eased × 0.34 + seed × 0.04, 0.32s)`。
     *
     * @param eased 归一化后的级联进度 0..1
     * @param seed 确定性抖动种子 0..1（见 [seedFor]）
     */
    fun cascadeDelayS(eased: Float, seed: Float): Float {
        val d = 0.04f + eased.coerceIn(0f, 1f) * 0.34f + seed.coerceIn(0f, 1f) * 0.04f
        return d.coerceAtMost(MAX_DELAY_S)
    }

    /** 确定性抖动种子：`hash(key) % 1000 / 1000`，跨 render 稳定。 */
    fun seedFor(key: String): Float = (stableHash(key) % 1000) / 1000f

    /** 与 sonnet 一致的稳定字符串散列（正整数）。 */
    fun stableHash(key: String): Int {
        var h = 0
        for (ch in key) {
            h = h * 31 + ch.code
        }
        return h and 0x7FFFFFFF
    }

    /** 是否达到可飞行的最小矩形宽。 */
    fun isMorphEligible(rectWidth: Float): Boolean = rectWidth >= MIN_RECT_WIDTH
}
