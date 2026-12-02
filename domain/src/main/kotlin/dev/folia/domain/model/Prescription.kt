package dev.folia.domain.model

import kotlin.math.roundToInt

/**
 * 调音配方（单一真源）。
 *
 * 简单层与高级层都读写这一个对象：简单层的"宽度 140%"与高级层的 mid/side 参数
 * 之间不存在第二份状态，因此切视图永不丢失、永不重算引擎。
 */
data class Prescription(
    val passthrough: Boolean = true,
    val replayGainDb: Float = 0f,
    val preampDb: Float = 0f,
    val peq: List<PeqBand> = emptyList(),
    val width: Float = 1f,
    /** 音调：低频 shelf 增益（dB），0 为中性。 */
    val bassDb: Float = 0f,
    /** 音调：高频 shelf 增益（dB），0 为中性。 */
    val trebleDb: Float = 0f,
    /** 交叉馈送强度 0..1，0 为中性。 */
    val crossfeed: Float = 0f,
    /** 真峰限幅：默认关闭，防止 EQ + 前级增益叠加削波。 */
    val limiterEnabled: Boolean = false,
    /** 限幅阈值 dBFS，默认 -1，仅 limiterEnabled 时生效。 */
    val limiterThresholdDb: Float = -1f,
    /** 响度补偿强度 0..1，0 为中性。 */
    val loudnessAmount: Float = 0f,
    /** 声道矩阵模式，STEREO 为中性。 */
    val monoMode: MonoMode = MonoMode.STEREO,
    /** 左右平衡 -1(全左)..+1(全右)，0 为中性。 */
    val balance: Float = 0f,
    /** TPDF 抖动：默认关闭。 */
    val ditherEnabled: Boolean = false,
) {
    /** 简单层视图：宽度的百分比写法（不存储，只投影）。 */
    val widthPercent: Int get() = (width * 100f).roundToInt()

    /** 简单层写入：改的是同一份 width，高级层立刻看到同一个值。 */
    fun withWidthPercent(percent: Int): Prescription =
        copy(width = (percent / 100f).coerceIn(0f, 2f))
}

enum class FilterType { PEAK, LOW_SHELF, HIGH_SHELF, LOW_PASS, HIGH_PASS }

/** 声道矩阵模式；顺序即 proto 数值，不要重排。 */
enum class MonoMode { STEREO, MONO, LEFT, RIGHT }

data class PeqBand(
    val type: FilterType = FilterType.PEAK,
    val enabled: Boolean = false,
    val freqHz: Float = 1000f,
    val gainDb: Float = 0f,
    val q: Float = 0.707f,
)
