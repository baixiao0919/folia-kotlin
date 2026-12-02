package dev.folia.domain.tone

/**
 * 调音参数的合法区间，UI 滑杆与 reducer 夹取共用这一份。
 *
 * 数值必须与 C++ `model/prescription.cc::sanitized()` 完全一致：
 * 两端各写一遍是漂移的起点，这里立成单一真源，改范围只改这里（并同步 C++）。
 */
object ToneLimits {
    /** 与 C++ `model::kMaxPeqBands` 一致。 */
    const val MAX_PEQ_BANDS = 10

    /** 宽度百分比，1.0 = 100%。 */
    val WIDTH_PERCENT = 0..200

    val PREAMP_DB = -24f..12f
    val REPLAY_GAIN_DB = -30f..30f

    val BAND_FREQ_HZ = 20f..20000f
    val BAND_GAIN_DB = -24f..24f
    val BAND_Q = 0.1f..18f
}
