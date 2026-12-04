package dev.folia.player.ui.gesture

/**
 * 墙面拖动 / 捏合的精确运动参数（契约 22 号 §4.1，真源 `wallPanMotion.ts`）。
 * 纯常量，供 BravaisStage 的手势状态机与惯性动画引用；UI 层禁止再写魔法数。
 */
object WallPanMotion {
    /** 惯性：低于此速度不滑行（px/s）。 */
    const val MIN_INERTIA_SPEED_PX_S = 40f

    /** 惯性：速度上限（px/s）。 */
    const val MAX_INERTIA_SPEED_PX_S = 4000f

    /** 惯性衰减幂次。 */
    const val INERTIA_POWER = 0.3f

    /** 惯性时间常数（ms）。 */
    const val INERTIA_TIME_CONSTANT_MS = 280f

    /** 惯性静止阈值。 */
    const val INERTIA_REST_DELTA = 0.5f

    /** 最后一次移动距松手超过此值则不计入惯性（ms）。 */
    const val STALE_RELEASE_MS = 80L

    /** 缩放相对基准档的下限倍率。 */
    const val MIN_ZOOM_FACTOR = 0.45f

    /** 缩放相对基准档的上限倍率。 */
    const val MAX_ZOOM_FACTOR = 2.6f

    /** 两指距离小于它不捏合（px）。 */
    const val MIN_PINCH_DISTANCE_PX = 24f

    /** 手势停下后多久把倍率交回宿主持久化（ms）。 */
    const val ZOOM_SETTLE_MS = 180L

    /** 拖动阈值（px）：超过才算拖动。 */
    const val DRAG_THRESHOLD_PX = 7f

    /** 裁剪边缘余量（px）。 */
    const val CULL_EDGE_MARGIN_PX = 180f

    /** 松手速度（px/s）是否够滑行。 */
    fun canCoast(speedPxS: Float): Boolean = speedPxS >= MIN_INERTIA_SPEED_PX_S

    /**
     * 一次惯性总共滑多远（px）：速度先夹到上限，再按指数衰减的投影距离
     * `v·τ / (1 − power)` 换算（τ 用秒）。`power=0.3` 时约等于 `1.43·v·τ`，
     * 与 framer `inertia` 的「越界投射」一致。
     */
    fun projectedDistance(speedPxS: Float): Float {
        if (!canCoast(speedPxS)) return 0f
        val v = speedPxS.coerceAtMost(MAX_INERTIA_SPEED_PX_S)
        return v * (INERTIA_TIME_CONSTANT_MS / 1000f) / (1f - INERTIA_POWER)
    }

    /**
     * 指数衰减下、经过 [elapsedMs] 后已经走过的比例（0..1）：
     * `1 − e^(−t/τ)`。剩余距离小于 [INERTIA_REST_DELTA] 时由调用方收尾。
     */
    fun distanceFraction(elapsedMs: Float): Float {
        if (elapsedMs <= 0f) return 0f
        return 1f - kotlin.math.exp(-elapsedMs / INERTIA_TIME_CONSTANT_MS)
    }
}
