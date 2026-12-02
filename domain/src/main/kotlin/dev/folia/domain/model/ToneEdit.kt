package dev.folia.domain.model

/**
 * 调音编辑意图：UI 只表达"想改什么"，不直接构造/修改 [Prescription]。
 *
 * 这样做的三个理由：
 *  1) 夹取、段数上限、直通联动这些规则只由 `ToneReducer` 一处裁决，两层视图不会各写一套；
 *  2) 简单层与高级层发的是同一种"语言"，因此天然共享同一份状态，不存在第二份模型；
 *  3) 新增一个参数 = 加一个分支 + reducer 一个 case + 一个控件，改动面是线性的。
 */
sealed interface ToneEdit {

    /** 原声直通总开关；这是唯一不会自动解除直通的编辑。 */
    data class SetPassthrough(val enabled: Boolean) : ToneEdit

    /** 简单层用它，高级层也用它：改的是同一个 width，不存在两套值。 */
    data class SetWidthPercent(val percent: Int) : ToneEdit

    data class SetPreampDb(val db: Float) : ToneEdit

    data class SetReplayGainDb(val db: Float) : ToneEdit

    data class SetBandEnabled(val index: Int, val enabled: Boolean) : ToneEdit

    data class SetBandType(val index: Int, val type: FilterType) : ToneEdit

    data class SetBandFrequency(val index: Int, val hz: Float) : ToneEdit

    data class SetBandGain(val index: Int, val db: Float) : ToneEdit

    data class SetBandQ(val index: Int, val q: Float) : ToneEdit

    /** 追加一段新 EQ；超过上限时 reducer 原样返回，不抛异常。 */
    data class AddBand(val type: FilterType = FilterType.PEAK) : ToneEdit

    data class RemoveBand(val index: Int) : ToneEdit

    /** 恢复出厂：直通开、无 EQ、宽度 1.0。 */
    data object Reset : ToneEdit
}
