package dev.folia.domain.model

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 音频链的十节，**顺序即信号流顺序**，与 C++ `dsp::registry()` 一字不差：
 *
 * ```
 * rg → preamp → peq → crossfeed → width → tone → loudness → matrix → limiter → dither
 * ```
 *
 * 这张表是「混音台」页签的唯一数据源：界面按它画行、按它读状态、按它发旁路/接入。
 * 加一节 DSP 模块时，只要在这里加一项 + `AudioChain.stateOf` 加一个分支，
 * 界面不需要改一行——这是把「链路形状」当成数据而不是当成 UI 代码的好处。
 *
 * [adjustable] 表示这一节能否由用户直接开关：
 *  - 响度增益需要曲目响度扫描，本期没有数据源，恒为中性，不给假开关；
 *  - 参数均衡与声道矩阵是「多参数」的，开关语义模糊，交给均衡器页签与高级面板。
 */
enum class ChainStage(
    val label: String,
    val supporting: String,
    val adjustable: Boolean,
) {
    REPLAY_GAIN(
        label = "响度增益",
        supporting = "ReplayGain 需要先扫描每首曲子的响度；没有数据时保持中性，不伪造增益。",
        adjustable = false,
    ),
    PREAMP(
        label = "前级",
        supporting = "整链之前的一次电平微调，正增益可能削波，通常配合限幅使用。",
        adjustable = true,
    ),
    PEQ(
        label = "参数均衡",
        supporting = "最多 10 段 biquad；曲线即引擎实际频响，在均衡器页签里逐段调。",
        adjustable = false,
    ),
    CROSSFEED(
        label = "交叉馈送",
        supporting = "把对侧中低频少量混入本侧，缓解耳机听感的头中效应。",
        adjustable = true,
    ),
    WIDTH(
        label = "立体声宽度",
        supporting = "mid/side 缩放：100% 为原始声场，0% 收成单声道，200% 更宽。",
        adjustable = true,
    ),
    TONE(
        label = "音调",
        supporting = "低/高架 shelf，±12 dB；与简单层是同一组字段。",
        adjustable = true,
    ),
    LOUDNESS(
        label = "响度补偿",
        supporting = "小音量下补高低频，补偿人耳等响曲线的听感塌陷。",
        adjustable = true,
    ),
    MATRIX(
        label = "声道矩阵",
        supporting = "单声道 / 仅左 / 仅右 / 左右平衡，用于特定听音场景。",
        adjustable = false,
    ),
    LIMITER(
        label = "真峰限幅",
        supporting = "峰值超过阈值时自动衰减，避免 EQ + 前级叠加后削波爆音。",
        adjustable = true,
    ),
    DITHER(
        label = "抖动",
        supporting = "链尾注入极微弱 TPDF 噪声，打散 16-bit 量化失真。",
        adjustable = true,
    ),
}

/**
 * 某一节在这一刻的实况。
 *
 * [detail] 是给用户看的一行读数（"35%"、"+3.0 dB"、"3/5 段启用"），由本层生成，
 * 不依赖任何 Android 资源——这样它能在单测里被逐条断言。
 */
data class ChainStageState(
    val stage: ChainStage,
    val active: Boolean,
    val detail: String,
) {
    val adjustable: Boolean get() = stage.adjustable
}

/**
 * 配方 → 链路视图，以及「旁路 / 接入」两种编辑。
 *
 * 链路没有独立的开关位（proto 里也只有参数），所以这里的语义是：
 *  - 旁路 = 把这一节的参数写回中性值（引擎的 `is_neutral` 会据此跳过该模块）；
 *  - 接入 = 写入一个**能听出差别**的保守默认值（不是最大值，避免一开就爆）。
 * 两种操作都走 `ToneEdit.SetStageEnabled`，因此仍然只有一个 reducer 在裁决。
 */
object AudioChain {

    val order: List<ChainStage> = ChainStage.entries

    /** 中性值的判定阈值：浮点参数不能用 `== 0f` 判断"用户动过"。 */
    const val EPSILON = 0.005f

    fun stateOf(prescription: Prescription): List<ChainStageState> =
        order.map { stage ->
            ChainStageState(
                stage = stage,
                active = isActive(prescription, stage),
                detail = detailOf(prescription, stage),
            )
        }

    fun isActive(prescription: Prescription, stage: ChainStage): Boolean = when (stage) {
        ChainStage.REPLAY_GAIN -> abs(prescription.replayGainDb) > EPSILON
        ChainStage.PREAMP -> abs(prescription.preampDb) > EPSILON
        ChainStage.PEQ -> prescription.peq.any { it.enabled }
        ChainStage.CROSSFEED -> prescription.crossfeed > EPSILON
        ChainStage.WIDTH -> abs(prescription.width - 1f) > EPSILON
        ChainStage.TONE -> abs(prescription.bassDb) > EPSILON || abs(prescription.trebleDb) > EPSILON
        ChainStage.LOUDNESS -> prescription.loudnessAmount > EPSILON
        ChainStage.MATRIX -> prescription.monoMode != MonoMode.STEREO || abs(prescription.balance) > EPSILON
        ChainStage.LIMITER -> prescription.limiterEnabled
        ChainStage.DITHER -> prescription.ditherEnabled
    }

    /** 正在参与处理（非中性）的节数，混音台顶部的读数用它。 */
    fun activeCount(prescription: Prescription): Int =
        order.count { isActive(prescription, it) }

    /** 旁路：把这一节归中性；不可调的一节原样返回。 */
    fun bypass(prescription: Prescription, stage: ChainStage): Prescription = when (stage) {
        ChainStage.REPLAY_GAIN, ChainStage.PEQ, ChainStage.MATRIX -> prescription
        ChainStage.PREAMP -> prescription.copy(preampDb = 0f)
        ChainStage.CROSSFEED -> prescription.copy(crossfeed = 0f)
        ChainStage.WIDTH -> prescription.copy(width = 1f)
        ChainStage.TONE -> prescription.copy(bassDb = 0f, trebleDb = 0f)
        ChainStage.LOUDNESS -> prescription.copy(loudnessAmount = 0f)
        ChainStage.LIMITER -> prescription.copy(limiterEnabled = false)
        ChainStage.DITHER -> prescription.copy(ditherEnabled = false)
    }

    /** 接入：写一组保守的可听默认值；已经生效的一节不动（避免每次点开关都重置用户的调整）。 */
    fun engage(prescription: Prescription, stage: ChainStage): Prescription {
        if (isActive(prescription, stage)) return prescription
        return when (stage) {
            ChainStage.REPLAY_GAIN, ChainStage.PEQ, ChainStage.MATRIX -> prescription
            ChainStage.PREAMP -> prescription.copy(preampDb = ENGAGE_PREAMP_DB)
            ChainStage.CROSSFEED -> prescription.copy(crossfeed = ENGAGE_CROSSFEED)
            ChainStage.WIDTH -> prescription.copy(width = ENGAGE_WIDTH)
            ChainStage.TONE -> prescription.copy(bassDb = ENGAGE_BASS_DB, trebleDb = ENGAGE_TREBLE_DB)
            ChainStage.LOUDNESS -> prescription.copy(loudnessAmount = ENGAGE_LOUDNESS)
            // 限幅只翻转开关，阈值沿用用户上一次的选择（默认 -1 dBFS）。
            ChainStage.LIMITER -> prescription.copy(limiterEnabled = true)
            ChainStage.DITHER -> prescription.copy(ditherEnabled = true)
        }
    }

    fun setEnabled(prescription: Prescription, stage: ChainStage, enabled: Boolean): Prescription =
        if (enabled) engage(prescription, stage) else bypass(prescription, stage)

    private fun detailOf(prescription: Prescription, stage: ChainStage): String = when (stage) {
        ChainStage.REPLAY_GAIN ->
            if (abs(prescription.replayGainDb) <= EPSILON) "中性 · 无扫描数据"
            else db(prescription.replayGainDb)
        ChainStage.PREAMP -> db(prescription.preampDb)
        ChainStage.PEQ -> {
            val on = prescription.peq.count { it.enabled }
            if (prescription.peq.isEmpty()) "空 · 0 段" else "$on/${prescription.peq.size} 段启用"
        }
        ChainStage.CROSSFEED -> percent(prescription.crossfeed)
        ChainStage.WIDTH -> percent(prescription.width)
        ChainStage.TONE -> "低 ${db(prescription.bassDb)} · 高 ${db(prescription.trebleDb)}"
        ChainStage.LOUDNESS -> percent(prescription.loudnessAmount)
        ChainStage.MATRIX -> when (prescription.monoMode) {
            MonoMode.STEREO -> if (abs(prescription.balance) <= EPSILON) "立体声" else balance(prescription.balance)
            MonoMode.MONO -> "单声道"
            MonoMode.LEFT -> "仅左"
            MonoMode.RIGHT -> "仅右"
        }
        ChainStage.LIMITER ->
            if (prescription.limiterEnabled) "开 · ${db(prescription.limiterThresholdDb)} FS" else "关"
        ChainStage.DITHER -> if (prescription.ditherEnabled) "开 · TPDF" else "关"
    }

    private fun db(value: Float): String {
        val sign = if (value > 0f) "+" else ""
        return "$sign${"%.1f".format(value)} dB"
    }

    private fun percent(value: Float): String = "${(value * 100f).roundToInt()}%"

    private fun balance(value: Float): String {
        val amount = (abs(value) * 100f).roundToInt()
        return if (value < 0f) "左 $amount%" else "右 $amount%"
    }

    // 接入时用的保守默认值：能听出差别，但不会让人一开就被音量或相位变化吓到。
    private const val ENGAGE_PREAMP_DB = 3f
    private const val ENGAGE_CROSSFEED = 0.3f
    private const val ENGAGE_WIDTH = 1.2f
    private const val ENGAGE_BASS_DB = 3f
    private const val ENGAGE_TREBLE_DB = 2f
    private const val ENGAGE_LOUDNESS = 0.5f
}
