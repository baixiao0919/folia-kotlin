package dev.folia.domain.login

import kotlinx.coroutines.flow.StateFlow

/**
 * 账号与登录的领域契约。
 *
 * 形状逐条对应 sonnet `src/components/login/window/loginView.ts` 与
 * `src/library/core/account/account.contract.ts`：窗口里的每一种样子（[LoginScene]）、
 * 登录走到哪一步（[LoginPhase]）、一行平台此刻是什么状态（[RowStatus]），
 * 都由这几个枚举表达，UI 只按它们画，不自己推断。
 */

/** 登录走到哪一步（`account.contract.ts` 的 `LibraryLoginPhase`）。 */
enum class LoginPhase {
    /** 等用的人选登录方式（一个平台有多种扫码通道时）。 */
    CHOOSING_METHOD,

    /** 浏览器登录，等用的人点「打开浏览器」。 */
    READY,

    /** 二维码等着扫，或者浏览器等着确认。 */
    WAITING,

    /** 扫了，等手机上确认。 */
    SCANNED,

    /** 确认了，正在读账号。 */
    CONFIRMED,

    /** 账号读到了，正在做平台自己的登录后检查。 */
    CHECKING,
}

/** 窗口右边此刻的样子（`loginView.ts` `LoginScene`）。 */
enum class LoginScene {
    NONE,
    ACCOUNT,
    ACCOUNTLESS,
    METHODS,
    FORM,
    BROWSER_READY,
    PREPARING,
    CODE,
    BROWSER,
    SCANNED,
    READING,
    CHECKING,
    FAILED,
}

/** 选中一行之后右边是什么（`loginView.ts` `RowLead`）。 */
enum class RowLead { ACCOUNT, ACCOUNTLESS, SIGN_IN }

/** 一行平台此刻的状态（`platformRows.ts` `RowStatus`）。 */
enum class RowStatus { SIGNED_IN, RAN_OUT, SIGNED_OUT, ACCOUNTLESS, OFF, CHECKING }

/** 平台用什么方式登录。 */
enum class LoginKind {
    /** 扫码（酷狗概念版、网易云、QQ、波点）。 */
    QR,

    /** 账号密码表单（飞牛 NAS）。 */
    PASSWORD,

    /** 不用登录（洛雪）：选中即用。 */
    NONE,
}

/** 一个平台在登录窗口里需要的全部静态信息。 */
data class LoginProvider(
    val id: String,
    val displayName: String,
    val shortName: String,
    /** 没有应用图标时画的字（`PlatformMark`）。 */
    val letter: String,
    /** 记号的底色，ARGB。 */
    val markColor: Long,
    val kind: LoginKind,
    /** 这个版本接没接（够不着、或者路没走全就是 false）。 */
    val canSignIn: Boolean = true,
    /** 说明了这个平台怎么登录（表单标题旁边那句）。 */
    val note: String = "",
    /** 表单式登录的字段：键 → 标签。 */
    val formFields: List<LoginField> = emptyList(),
)

data class LoginField(
    val key: String,
    /** 飞牛的地址不是固定值，登录前要填。 */
    val label: String,
    val placeholder: String = "",
    val secret: Boolean = false,
    val defaultValue: String = "",
)

data class LoginMethod(
    val id: String,
    val label: String,
)

data class LoginUser(
    val id: String,
    val nickname: String,
    val avatarUrl: String? = null,
)

/** 一次登录的失败（`types/loginFailure.ts` 的 `LoginCaseKind` 五种在上层的投影）。 */
data class LoginFailure(
    /** A 超时 / B 网络 / C 被拒绝 / D 本地服务 / E 浏览器 / F 账号 / G 未知。 */
    val kind: String,
    val title: String,
    val note: String? = null,
    val code: String? = null,
    val message: String? = null,
    /** `retry` / `reopen-browser` / `restart-service` / `wait-then-retry`。 */
    val action: String = "retry",
    val at: Long = System.currentTimeMillis(),
)

/** 一次登录会话的快照（`LibraryLoginSessionSnapshot`）。 */
data class LoginSession(
    val providerId: String,
    val phase: LoginPhase,
    val methods: List<LoginMethod> = emptyList(),
    val selectedMethodId: String? = null,
    /** 二维码里的内容；UI 自己编码成图（sonnet 里是后端给的 dataURL）。 */
    val codePayload: String? = null,
    /** 平台直接给的码图（QQ）：和这一轮的会话绑定，不能重取。 */
    val codeImage: ByteArray? = null,
    val inBrowser: Boolean = false,
    val failure: LoginFailure? = null,
    val scannedAt: Long? = null,
    val confirmedAt: Long? = null,
    /** 平台标题与说明（`getLoginTexts`）。 */
    val title: String,
    val note: String,
)

/** 一个平台的一行（`ProviderAccountSummary`）。 */
data class ProviderAccount(
    val providerId: String,
    val status: RowStatus,
    val user: LoginUser? = null,
)

/**
 * 登录控制器：窗口唯一的后端。
 *
 * 所有动作都是挂起函数：调用方（ViewModel）把它放进 `viewModelScope`，
 * 界面永远不直接发请求。
 */
interface LoginController {

    /** 平台清单（名字、记号、登录方式、表单字段）。 */
    val providers: List<LoginProvider>

    /** 每个平台一行，顺序即展示顺序。 */
    val accounts: StateFlow<List<ProviderAccount>>

    /** 正在进行的那一次登录；没有就是 null。 */
    val session: StateFlow<LoginSession?>

    /** 读一次已保存的会话（启动时调一次）。 */
    suspend fun hydrate()

    /** 开始这个平台的登录（会先停下正在进行的那一次）。 */
    suspend fun startLogin(providerId: String)

    /** 换一种登录方式。 */
    suspend fun selectMethod(methodId: String)

    /** 停下正在进行的登录（关窗时调）。 */
    fun closeLogin()

    /** 表单式登录：提交 → 读账号 → 报完成。 */
    suspend fun submitForm(providerId: String, values: Map<String, String>)

    /** 退出这个平台。 */
    suspend fun logout(providerId: String)

    /** 正在用（上次登录）的平台。 */
    val activeProviderId: StateFlow<String?>

    /** 切换正在用的平台。 */
    suspend fun switchTo(providerId: String)
}