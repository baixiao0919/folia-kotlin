package dev.folia.domain.model

/**
 * 出厂调音预设（阶段 3）。
 *
 * 每个预设就是一份 [Prescription] 模板——不是第二套参数结构。套用时由
 * `ToneReducer` 把模板转成配方，走与手动调音完全相同的下发/落盘路径，
 * 因此"预设"与"手动调出来的相同参数"在引擎看来毫无区别。
 *
 * 新增预设 = 在 [entries] 里加一项，UI 列表直接从 entries 派生（单一真源）。
 */
enum class TonePreset(val label: String, val prescription: Prescription) {
    FLAT("原声", Prescription()),

    BASS_BOOST(
        "低频增强",
        Prescription(passthrough = false, bassDb = 4f, trebleDb = 1f),
    ),

    VOCAL(
        "人声",
        // 轻微抬中高频、压低频浑浊：用两段 PEQ + 音调近似
        Prescription(
            passthrough = false,
            bassDb = -2f,
            trebleDb = 2f,
            peq = listOf(PeqBand(type = FilterType.PEAK, enabled = true, freqHz = 3000f, gainDb = 2.5f, q = 1f)),
        ),
    ),

    HEADPHONE(
        "耳机",
        // 交叉馈送缓解头中效应
        Prescription(passthrough = false, crossfeed = 0.6f, width = 1.15f),
    ),

    ROCK(
        "摇滚",
        Prescription(
            passthrough = false,
            bassDb = 3f,
            trebleDb = 3f,
            peq = listOf(PeqBand(type = FilterType.PEAK, enabled = true, freqHz = 400f, gainDb = -2f, q = 0.9f)),
        ),
    ),

    NIGHT(
        "夜间轻听",
        // 小音量场景：响度补偿找回高低频，限幅防止前级抬升削波，抖动打散量化失真。
        Prescription(
            passthrough = false,
            loudnessAmount = 0.6f,
            limiterEnabled = true,
            limiterThresholdDb = -2f,
            ditherEnabled = true,
            preampDb = -3f,
        ),
    ),
    ;

    // UI 列表直接用 TonePreset.entries（Kotlin 枚举自带，声明顺序即展示顺序）。
}
