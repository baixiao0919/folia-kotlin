package dev.folia.domain.playerpanel

/**
 * 播放页面板外壳几何（契约 20 号 §二）——**纯数值，单位 dp**，单一真源。
 *
 * 之所以放在 domain：全部是确定性算术，可在 JVM 上单测覆盖，
 * 不依赖 Compose 的 Dp/Density，避免 app 层再算一遍导致两套真源分叉。
 */
data class PanelLayout(
    /** 面板实际宽度。 */
    val surfaceWidth: Float,
    /** 面板底边到手柄上方的净空（矮屏压缩）。 */
    val handleRoom: Float,
    /** 无手柄时的底距。 */
    val bareGap: Float,
    /** 面板顶到窗口顶的留白（矮屏压缩）。 */
    val topMargin: Float,
    /** 矮而宽：页签走竖轨。 */
    val useRail: Boolean,
    val railWidth: Float,
    val railMinHeight: Float,
    /** 是否矮屏。 */
    val short: Boolean,
    /** 是否紧凑档（窗口 < 960dp，面板挂到胶囊上）。 */
    val docked: Boolean,
    /** 当前是否有底部手柄。 */
    val hasHandle: Boolean,
)

object PanelGeometry {
    // —— 契约 20 号 §二 常量表 ——
    const val HAND_ROOM = 60f
    const val SHORT_HAND_ROOM = 52f
    const val BARE_GAP = 8f
    const val TOP_MARGIN = 56f
    const val SHORT_TOP_MARGIN = 16f
    const val SURFACE = 360f
    const val WIDE_SURFACE = 560f
    const val NARROW_WIDE_SURFACE = 392f
    const val RAIL_WIDTH = 52f
    const val RAIL_MIN_HEIGHT = 168f
    const val PADDING = 12f
    /** 面板两侧到窗口边的最大留白（`2rem`）。 */
    const val EDGE_MARGIN = 16f
    const val DOCK_HEIGHT = 36f
    const val DOCK_GAP = 12f

    // —— 页签内容上方：间隙 + 发丝线 + 线下方 ——
    const val BODY_GAP = 12f
    const val BODY_LINE = 1f
    const val BODY_UNDER = 8f

    /** 播放条基线上再抬（手柄与面板同源，禁止各自抬）。 */
    const val BOTTOM_LIFT = 16f

    /** 矮屏阈值：契约验收以 390dp 高为准。 */
    const val SHORT_MAX_HEIGHT = 480f
    /** 紧凑档阈值（契约 20 号 §3.4：窗口 < 960px）。 */
    const val DOCK_MAX_WIDTH = 960f
    /** 矮而宽判定（竖轨）宽度下限。 */
    const val WIDE_MIN_WIDTH = 720f

    /** 面板圆角（`rounded-[20px]`）。 */
    const val CORNER = 20f

    fun isShort(windowHeight: Float): Boolean = windowHeight < SHORT_MAX_HEIGHT

    fun isDock(windowWidth: Float): Boolean = windowWidth < DOCK_MAX_WIDTH

    /**
     * 解析外壳几何。
     *
     * - 矮而宽 → 摊宽到 560 并改用竖轨；
     * - 紧凑档 → 内容少的页签摊宽上限 392；
     * - 其余 → 360。
     * 三者都被 `窗口宽 − 2×内边距` 夹住，永不溢出屏幕。
     */
    fun resolve(
        windowWidth: Float,
        windowHeight: Float,
        hasHandle: Boolean,
        docked: Boolean = isDock(windowWidth),
        narrowTab: Boolean = false,
    ): PanelLayout {
        val short = isShort(windowHeight)
        val useRail = short && windowWidth >= WIDE_MIN_WIDTH && !docked
        val desired = when {
            // 矮而宽：默认摊宽 560；内容少的页签（cover/account/local/navi/onlineLyrics/aiDirector）封顶 392。
            useRail && narrowTab -> NARROW_WIDE_SURFACE
            useRail -> WIDE_SURFACE
            else -> SURFACE
        }
        val available = (windowWidth - 2 * EDGE_MARGIN).coerceAtLeast(160f)
        return PanelLayout(
            surfaceWidth = minOf(desired, available),
            handleRoom = if (short) SHORT_HAND_ROOM else HAND_ROOM,
            bareGap = BARE_GAP,
            topMargin = if (short) SHORT_TOP_MARGIN else TOP_MARGIN,
            useRail = useRail,
            railWidth = RAIL_WIDTH,
            railMinHeight = RAIL_MIN_HEIGHT,
            short = short,
            docked = docked,
            hasHandle = hasHandle,
        )
    }

    /** 面板可用高度上限：窗口高 − 顶留白 − 底部净空（手柄或裸底距）。 */
    fun maxHeight(windowHeight: Float, layout: PanelLayout): Float =
        (windowHeight - layout.topMargin - (if (layout.hasHandle) layout.handleRoom else layout.bareGap))
            .coerceAtLeast(120f)

    /** 页签内容区起始偏移：间隙 + 发丝线 + 线下方。 */
    fun bodyTopOffset(): Float = BODY_GAP + BODY_LINE + BODY_UNDER
}
