package dev.folia.domain.model

/**
 * 墙材质数值真源（契约 18 号 §5.1 `wall.css` / §5.2 `bravais.css`）。
 *
 * Android 端没有 CSS 的 `filter: saturate()/brightness()` 与 `feTurbulence`，
 * 这里只固化**契约给定的比例值**，由 UI 层用等价的 Canvas 手段表达：
 * - 光晕半径 / 透明度 → `Brush.radialGradient`；
 * - 暗角 → 先画透明再径向压到 [VIGNETTE_ALPHA]；
 * - 噪点 → 预生成一张灰度噪点图，`BlendMode.SoftLight` 平铺（`feTurbulence` 的静态近似）；
 * - 熄灯 → 非当前卡压一层不透明度 [LIGHTS_OUT_OPACITY] 的纯黑 / 纯白。
 */
object BravaisTexture {
    // —— 根底色光晕（`wall.css` 根节点 background-image）——
    /** 主光晕中心（视图宽高的比例）。 */
    const val HALO_PRIMARY_X = 0.14f
    const val HALO_PRIMARY_Y = 0.12f

    /** 次光晕中心。 */
    const val HALO_SECONDARY_X = 0.86f
    const val HALO_SECONDARY_Y = 0.82f

    /** 径向半径（相对视口最大边）：sonnet `29%` / `32%`。 */
    const val HALO_PRIMARY_RADIUS = 0.29f
    const val HALO_SECONDARY_RADIUS = 0.32f

    /** accent 16% / secondary 20%。 */
    const val HALO_PRIMARY_ALPHA = 0.16f
    const val HALO_SECONDARY_ALPHA = 0.20f

    // —— 噪点（`feTurbulence baseFrequency=.92 numOctaves=2` + `soft-light`）——
    // **当前不渲染**：真机观感差（半透明噪点整屏发灰），已按用户反馈回退。
    // 常量保留作为契约数值记录，将来若要做，应改用低强度 `BlendMode.SoftLight` 而非 SrcOver 叠加。
    /** 噪点图平铺的基准边长（px）：与 baseFrequency=.92 的颗粒尺度同量级。 */
    const val NOISE_TILE_PX = 192

    /** 暗色档 opacity .13。 */
    const val NOISE_ALPHA_DARK = 0.13f

    /** 日光档 opacity .07。 */
    const val NOISE_ALPHA_LIGHT = 0.07f

    // —— 暗角（`radial-gradient(78% → 100%)`）——
    /** 暗角起点：78% 处开始压暗。 */
    const val VIGNETTE_START = 0.78f

    /** 暗色档 0.52。 */
    const val VIGNETTE_ALPHA_DARK = 0.52f

    /** 日光档 0.16。 */
    const val VIGNETTE_ALPHA_LIGHT = 0.16f

    // —— 熄灯（`.is-lights-out`）——
    /** 非当前卡压到 opacity .82。 */
    const val LIGHTS_OUT_OPACITY = 0.82f

    // —— 正在播放描边（`wall.css` `.is-current`）——
    /** 外描边 2px `accent`。 */
    const val CURRENT_STROKE_DP = 2f

    /** 内发光 `inset 15px -7px accent 46%`：从右下角往内 15px、透明度 .46。 */
    const val CURRENT_GLOW_ALPHA = 0.46f
    const val CURRENT_GLOW_INSET_DP = 15f

    // —— 海报底色（`mix(bg 88%, ink)` / 日光 `mix(bg 94%, ink)`）——
    const val POSTER_TINT_DARK = 0.12f
    const val POSTER_TINT_LIGHT = 0.06f

    // —— 缝纸（`mix(bg 90%, text-primary)`，透明档再 `mix(该值 80%, transparent)`）——
    const val SEAM_PAPER_TINT = 0.10f
    const val SEAM_PAPER_CLEAR_ALPHA = 0.80f

    /** 缝投影：`0 24px 64px rgb(0 0 0 / 42%)`，日光 `rgb(42 35 27 / 18%)`。 */
    const val SEAM_SHADOW_RADIUS_DP = 24f
    const val SEAM_SHADOW_ALPHA_DARK = 0.42f
    const val SEAM_SHADOW_ALPHA_LIGHT = 0.18f

    /** 暗角透明度按主题取。 */
    fun vignetteAlpha(isDark: Boolean): Float =
        if (isDark) VIGNETTE_ALPHA_DARK else VIGNETTE_ALPHA_LIGHT

    /** 噪点透明度按主题取。 */
    fun noiseAlpha(isDark: Boolean): Float =
        if (isDark) NOISE_ALPHA_DARK else NOISE_ALPHA_LIGHT

    /** 海报底色与主色混合的比例。 */
    fun posterTint(isDark: Boolean): Float =
        if (isDark) POSTER_TINT_DARK else POSTER_TINT_LIGHT

    /** 缝投影透明度按主题取。 */
    fun seamShadowAlpha(isDark: Boolean): Float =
        if (isDark) SEAM_SHADOW_ALPHA_DARK else SEAM_SHADOW_ALPHA_LIGHT
}
