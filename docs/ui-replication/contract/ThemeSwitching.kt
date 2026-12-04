package dev.folia.player.contract.theme

/*
 * ============================================================================
 * 主题切换契约 · Theme Switching Contract（纯 Kotlin，无 Compose / Android 依赖）
 * ============================================================================
 * 复刻参照（folia-sonnet）：
 *   - library/core/suite/suite.contract.ts / librarySuites.ts / useLibrarySuiteStore.ts
 *   - library/app/switchLibrarySuite.ts / librarySuiteChoice.ts
 *   - library/app/bravaisLibraryActive.ts / gridLibraryActive.ts
 *   - utils/libraryWallLook.ts / libraryWallSeamDirection.ts / libraryWallSeamStyle.ts
 *   - stores/useLibraryWallLookStore.ts
 *
 * 本文件是「契约」而非实现：定义数据形状、状态归属、切换编排与纯规则，
 * 以及**哪些耦合允许、哪些耦合禁止**。落地时据此实现，但不得破坏下列不变量。
 * 配套说明见《11-主题切换与bravais主题契约.md》。
 * ============================================================================
 */

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// 第 1 层 · 资料库界面（Library Suite）—— grid / bravais / tui 三套【并列】
// ---------------------------------------------------------------------------

/**
 * 资料库界面（用户口中的「网格主题 / bravais 主题」）。
 *
 * ## 并列关系（本契约的核心不变量，不可破坏）
 * 三套 suite 是**平级**的，不存在「bravais 是 grid 的子模式」这类包含 / 继承关系：
 *  - 每套都独立实现同一组 surface（home / collection / artist / account）；
 *  - 某一套没实现的 surface 由默认 suite（[GRID]）**兜底渲染**——兜底 ≠ 包含，
 *    它是「这一层画面归谁画」的解析规则，不是类型继承；
 *  - 三套共享同一套切换机制，谁也不是谁的父 / 子。
 *
 * ## 与 sonnet 的差异（有意为之，需登记）
 * sonnet 用 `type LibrarySuiteId = string` + 运行时 registry（import.meta.glob）动态发现
 * suite，是为了支持「构建期裁剪 + 第三方 suite 运行时注入」。原生单应用没有这个需求，
 * 这里用 [Enum] 固定全集，换来 when 穷尽（对应 03 号文档「状态可穷尽」红线）与编译期安全。
 * 「当前构建里可用哪几套」由 [LibrarySuiteIndex.available] 表达，不再靠运行时注册。
 */
enum class LibrarySuiteId(val label: String) {
    GRID("网格"),
    BRAVAIS("Bravais 墙面"),

    /** 开发版专用；正式构建的可用集合里不含它（对应 sonnet 的 available=false）。 */
    TUI("文本界面"),
}

/**
 * suite 索引：可用集合、默认 suite、id 解析。
 * 对应 sonnet `buildLibrarySuiteIndex` 的「解析」那一半（发现 half 在 registry，原生无）。
 */
data class LibrarySuiteIndex(
    /** 当前构建可用的 suite，**默认 suite 在最前**（sonnet：默认 suite 排最前，其余按 id 排序）。 */
    val available: List<LibrarySuiteId>,
    val defaultSuite: LibrarySuiteId = LibrarySuiteId.GRID,
) {
    init {
        require(defaultSuite in available) { "默认 suite 必须出现在可用集合内" }
        require(available.distinct().size == available.size) { "可用 suite 不得重复" }
    }

    fun has(id: LibrarySuiteId): Boolean = id in available

    /**
     * 把「存的选择」解析成「实际生效的 suite」。
     * 存的选择可能是当前构建里没有的（旧版本记录、引导里出现过但本构建裁剪掉），
     * 此时生效的是默认 suite。UI 展示「当前 suite」一律走这个解析结果，不读 store 原值。
     */
    fun resolveId(id: LibrarySuiteId): LibrarySuiteId = if (id in available) id else defaultSuite
}

/**
 * suite 选择的持久化契约（对应 sonnet `useLibrarySuiteStore` + localStorage `library_suite`）。
 * UI 只认这个接口，不关心持久化实现（对应 03 号文档「换存储只改 DI 组装点」）。
 */
interface LibrarySuiteRepository {
    /** 用户的选择（可能不可用）；实际生效的经 [LibrarySuiteIndex.resolveId] 解析。 */
    val selection: Flow<LibrarySuiteId>

    /** 用户主动选择：写入持久化。只由切换入口调用。 */
    suspend fun select(id: LibrarySuiteId)
}

/**
 * 切换动作的编排（唯一入口，对应 sonnet `switchLibrarySuite`）。
 *
 * ## 这里是一处【允许的交互耦合】
 * 切 suite 时旧 suite 的转场计划必须清掉、当前浏览会话的焦点要写回，否则切换后画面残留
 * 或焦点错乱（sonnet 明确为此调 `flushLibrarySession` + 遍历 suite 调 `transitions.reset`）。
 * 这两个动作通过注入的 lambda 协作，**不 import 任何具体 suite**，因此是「编排层耦合」而非「suite 间耦合」。
 */
class SwitchLibrarySuite(
    private val index: LibrarySuiteIndex,
    private val repository: LibrarySuiteRepository,
    private val flushSession: (sessionKey: String) -> Unit,
    private val resetTransitions: List<() -> Unit>,
) {
    suspend fun switch(sessionKey: String, target: LibrarySuiteId) {
        // 目标不在本构建里：什么都不做。
        if (!index.has(target)) return
        // 比较的是「实际生效」的 suite：画面不变不算一次选择（sonnet 同款判断）。
        val active = index.resolveId(repository.selection.first())
        if (active == target) return
        flushSession(sessionKey)
        resetTransitions.forEach { it() }
        repository.select(target)
    }
}

/** 当前浏览会话 key：集合页 / 歌手页是那一层的 collectionKey，首页是常量。 */
object LibrarySessionKeys {
    const val HOME = "home"
}

/**
 * 激活判断（对应 sonnet `bravaisLibraryActive.ts` / `gridLibraryActive.ts`）。
 * 只认 id 字符串，不 import 具体 suite——suite 之外只有这一处判断「当前是不是哪套」。
 */
fun isGridActive(activeSuiteId: LibrarySuiteId): Boolean = activeSuiteId == LibrarySuiteId.GRID

fun isBravaisActive(activeSuiteId: LibrarySuiteId): Boolean = activeSuiteId == LibrarySuiteId.BRAVAIS

// ---------------------------------------------------------------------------
// 第 2 层 · Bravais 墙面偏好（Wall Look）—— 只对 BRAVAIS 生效
// ---------------------------------------------------------------------------

/** 三档透光（对应 sonnet `LibraryWallLook`）。 */
enum class LibraryWallLook(val label: String) {
    SOLID("实色"),
    PARTIAL("部分透明"),
    CLEAR("全透明"),
}

/** 信息条（缝）方向（对应 sonnet `LibraryWallSeamDirection`）。 */
enum class LibraryWallSeamDirection(val label: String) {
    AUTO("自动"),
    AUTO_REVERSE("自动（反向）"),
    VERTICAL("竖向"),
    HORIZONTAL("横向"),
}

/** 信息条实色模式的 8 个预设（对应 sonnet `LibraryWallSeamStyle`）。 */
enum class LibraryWallSeamStyle(val label: String) {
    PAPER("主题纸色"),
    WHITE("纯白印刷"),
    BLACK("纯黑印刷"),
    FROST("磨砂主题色"),
    DOTS("细点阵"),
    HATCH("斜线"),
    CONTOUR("等高线"),
    CHECK("格纹"),
}

/**
 * bravais 墙面的完整偏好（对应 sonnet `useLibraryWallLookStore` 的 state）。
 * 这是**bravais 专属**数据：grid / tui 不得读取它（见禁止耦合清单）。
 */
data class LibraryWallLookState(
    val look: LibraryWallLook = LibraryWallLook.SOLID,
    /** 部分透明时每块（12 个 slot）开几扇窗；1..6，档位非 PARTIAL 时保留原值。 */
    val windowsPerBlock: Int = DEFAULT_WINDOWS_PER_BLOCK,
    val collectionStackEdges: Boolean = true,
    val seamClear: Boolean = true,
    val seamStyle: LibraryWallSeamStyle = LibraryWallSeamStyle.PAPER,
    val seamDirection: LibraryWallSeamDirection = LibraryWallSeamDirection.AUTO_REVERSE,
    val backdropLyrics: Boolean = false,
    val backdropBlur: Boolean = false,
) {
    companion object {
        const val DEFAULT_WINDOWS_PER_BLOCK = 3
    }
}

/** 墙面偏好的纯规则（对应 sonnet `utils/libraryWallLook*.ts` 的纯函数，叶子层无 store）。 */
object LibraryWallLookRules {
    /** 一个块里的 slot 数，与 wall 引擎的 SLOTS_PER_BLOCK 一致。 */
    const val SLOTS_PER_BLOCK = 12
    const val MIN_WINDOWS_PER_BLOCK = 1
    const val MAX_WINDOWS_PER_BLOCK = 6

    /** 每块窗数钳到 1..6（越界取边界，与 sonnet 一致：存 9 的人想要「尽量多」，给 6）。 */
    fun clampWindowsPerBlock(value: Int): Int =
        value.coerceIn(MIN_WINDOWS_PER_BLOCK, MAX_WINDOWS_PER_BLOCK)

    /** 窗数占一块的百分比（k/12 四舍五入）：1→8、3→25、6→50，仅用于标注。 */
    fun windowSharePercent(windowsPerBlock: Int): Int =
        (clampWindowsPerBlock(windowsPerBlock) * 100.0 / SLOTS_PER_BLOCK).roundToInt()

    /** 「竖着的屏幕」：高 ≥ 宽 × 1.1（宽高比 ≤ 10/11）。接近方形的窗口拖动时不会来回换方向。 */
    const val PORTRAIT_RATIO = 1.1f

    fun isPortraitWall(width: Float, height: Float): Boolean =
        width > 0f && height > 0f && height >= width * PORTRAIT_RATIO

    /**
     * 此刻信息条该不该横开：AUTO 竖屏横开；AUTO_REVERSE 横屏横开；其余按字面。
     * 注意：用**墙面实测尺寸**问，不用系统方向（分屏 / 内嵌播放器里视口与墙面不是一回事）。
     */
    fun resolveSeamHorizontal(direction: LibraryWallSeamDirection, portrait: Boolean): Boolean =
        when (direction) {
            LibraryWallSeamDirection.AUTO -> portrait
            LibraryWallSeamDirection.AUTO_REVERSE -> !portrait
            LibraryWallSeamDirection.HORIZONTAL -> true
            LibraryWallSeamDirection.VERTICAL -> false
        }
}

/** 墙面偏好的持久化契约（对应 sonnet `useLibraryWallLookStore`）。 */
interface LibraryWallLookRepository {
    val state: Flow<LibraryWallLookState>

    suspend fun setLook(look: LibraryWallLook)
    suspend fun setWindowsPerBlock(count: Int)
    suspend fun setCollectionStackEdges(enabled: Boolean)
    suspend fun setSeamClear(enabled: Boolean)
    suspend fun setSeamStyle(style: LibraryWallSeamStyle)
    suspend fun setSeamDirection(direction: LibraryWallSeamDirection)
    suspend fun setBackdropLyrics(enabled: Boolean)
    suspend fun setBackdropBlur(enabled: Boolean)
}

/*
 * ---------------------------------------------------------------------------
 * 已知迁移陷阱（sonnet 花代码防的 bug，Kotlin 落地必须保留语义）
 * ---------------------------------------------------------------------------
 * 1. 「方向 reverse」迁移：旧版本 `seamDirection` 只有 auto/vertical/horizontal，另有一个独立的
 *    `seam_direction_reverse` 开关（只翻 auto 那一支）。新版把反向折成取值 'auto-reverse'。
 *    迁移必须「只折一次」并写迁移标记，否则用户在新界面明确选「自动」后，下次启动又被折回
 *    「自动（反向）」——就成了「改不动」。旧开关键只读不写、迁完即删。
 * 2. 越界窗数：非法 / 非数字回默认 3；越界（如 9）钳到边界 6，而不是回默认。
 * 3. seamClear 开着时 seamStyle 不生效但保留原值（关掉后回到之前选的预设）。
 * 4. look / windowsPerBlock 是用户决定「不进外观配置导入导出」的视觉偏好，不放进配置编解码。
 * ---------------------------------------------------------------------------
 */

// ---------------------------------------------------------------------------
// 第 3 层 · 颜色主题（FoliaTheme / ThemeMode）—— 已有，与上面两层【正交】
// ---------------------------------------------------------------------------
// 已存在：dev.folia.domain.model.FoliaTheme / ThemeMode / ThemeRepository，
//        dev.folia.player.ui.theme.FoliaThemeRoot / FoliaColors。
// 本契约只补一条不变式（其余不动）：
//
//   「颜色主题」与「资料库界面」是**正交**的两个维度：
//    - FoliaTheme 只含颜色 + 字体 + 动效强度，不含任何 suite 或墙面布局参数；
//    - 换 ThemeMode 不影响 suite 选择，换 suite 不影响 ThemeMode；
//    - WallLook 不得合并进 FoliaTheme（否则 grid 会「包含」bravais 的墙面参数，违反并列不变式）。
// ---------------------------------------------------------------------------
