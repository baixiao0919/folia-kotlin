package dev.folia.domain.model

/**
 * 一套命名的调音方案。
 *
 * 方案与"出厂预设"（[TonePreset]）是两件事：
 *  - 预设是只读模板，用来快速起步；
 *  - 方案是用户自己的库，可编辑、可命名、可增删，切换只换激活项，各方案参数互不影响。
 */
data class ToneScheme(
    val id: String,
    val name: String,
    val prescription: Prescription = Prescription(),
)

/**
 * 方案库：有序的方案列表 + 当前激活方案。
 *
 * 不变量（由 [normalized] 兜底，UI 与存储读入都要过一遍）：
 *  - 列表永不为空；
 *  - [activeId] 必须命中列表里的一项。
 *
 * 所有变换都返回新实例，不修改原对象——和 [ToneReducer] 一样是纯函数，
 * 因此增删改切换可以全部用 JVM 单测覆盖，不需要 Android 环境。
 */
data class SchemeLibrary(
    val schemes: List<ToneScheme> = listOf(ToneScheme(id = DEFAULT_ID, name = DEFAULT_NAME)),
    val activeId: String = DEFAULT_ID,
) {

    /** 当前激活方案；列表为空时由 [normalized] 保证不会走到 fallback。 */
    val active: ToneScheme
        get() = schemes.firstOrNull { it.id == activeId } ?: schemes.first()

    /** 用新配方替换当前激活方案的配方，其余方案原样保留。 */
    fun withActivePrescription(prescription: Prescription): SchemeLibrary = copy(
        schemes = schemes.map { if (it.id == active.id) it.copy(prescription = prescription) else it },
    )

    /** 切换激活方案；id 不存在时原样返回（不抛异常，UI 误点不该崩）。 */
    fun selecting(id: String): SchemeLibrary =
        if (schemes.any { it.id == id }) copy(activeId = id) else this

    /** 追加一套方案并激活；id 冲突时拒绝，避免覆盖已有方案。 */
    fun adding(scheme: ToneScheme): SchemeLibrary =
        if (schemes.any { it.id == scheme.id }) this
        else copy(schemes = schemes + scheme, activeId = scheme.id)

    /**
     * 删除一套方案。只剩一套时拒绝——调音页永远要有"当前"可编辑。
     * 删掉的若是激活项，则激活它原来的相邻项（优先后一个），避免界面跳到列表首项。
     */
    fun removing(id: String): SchemeLibrary {
        if (schemes.size <= 1) return this
        val index = schemes.indexOfFirst { it.id == id }
        if (index < 0) return this
        val rest = schemes.filterNot { it.id == id }
        val nextActive = if (activeId == id) rest[minOf(index, rest.lastIndex)].id else activeId
        return copy(schemes = rest, activeId = nextActive)
    }

    /** 重命名；空名或未变化时原样返回，避免把方案改成无法辨认的名字。 */
    fun renaming(id: String, name: String): SchemeLibrary {
        val cleaned = sanitizeName(name)
        if (cleaned.isEmpty()) return this
        return copy(schemes = schemes.map { if (it.id == id) it.copy(name = cleaned) else it })
    }

    /** 修复存储/外部输入可能造成的不一致：空列表、重复 id、悬空的 activeId。 */
    fun normalized(): SchemeLibrary {
        val safe = schemes
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
            .map { it.copy(name = sanitizeName(it.name).ifEmpty { DEFAULT_NAME }) }
            .ifEmpty { listOf(ToneScheme(id = DEFAULT_ID, name = DEFAULT_NAME)) }
        val active = if (safe.any { it.id == activeId }) activeId else safe.first().id
        return SchemeLibrary(schemes = safe, activeId = active)
    }

    companion object {
        const val DEFAULT_ID = "default"
        const val DEFAULT_NAME = "默认方案"
        const val MAX_NAME_LENGTH = 24

        /** 单一配方 → 只有一套默认方案；用于旧存储迁移与测试假件。 */
        fun fallback(prescription: Prescription): SchemeLibrary = SchemeLibrary(
            schemes = listOf(ToneScheme(id = DEFAULT_ID, name = DEFAULT_NAME, prescription = prescription)),
            activeId = DEFAULT_ID,
        )

        /** 名称规范化：去掉控制字符（含换行/制表，避免污染存储编码）、裁掉首尾空白、限长。 */
        fun sanitizeName(raw: String): String = raw
            .filterNot { it.isISOControl() }
            .trim()
            .take(MAX_NAME_LENGTH)

        /** 新建方案的默认名，仅用于 UI 预填。 */
        fun defaultSchemeName(index: Int): String = "方案 $index"
    }
}
