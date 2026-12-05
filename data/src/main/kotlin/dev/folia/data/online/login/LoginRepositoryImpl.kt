package dev.folia.data.online.login

import android.content.Context
import dev.folia.domain.login.LoginController
import dev.folia.domain.login.LoginFailure
import dev.folia.domain.login.LoginField
import dev.folia.domain.login.LoginKind
import dev.folia.domain.login.LoginMethod
import dev.folia.domain.login.LoginPhase
import dev.folia.domain.login.LoginProvider
import dev.folia.domain.login.LoginSession
import dev.folia.domain.login.LoginUser
import dev.folia.domain.login.ProviderAccount
import dev.folia.domain.login.RowStatus
import dev.folia.data.online.KugouDeviceIdentity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 登录控制器（sonnet `account.contract.ts` 的 Kotlin 版）。
 *
 * 一个 [CoroutineScope] 里只跑一次登录：开新的先停旧的，关窗立刻停轮询 ——
 * 轮询停不下来是这类界面最常见的「关了窗还在偷偷请求」。
 */
class LoginRepositoryImpl(
    context: Context,
    private val kugouDevice: KugouDeviceIdentity,
) : LoginController {

    private val store = LoginSessionStore(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val kugou = KugouLoginClient(store) {
        val identity = kotlinx.coroutines.runBlocking { kugouDevice.current() }
        identity.mid to identity.dfid
    }
    private val netease = NeteaseLoginClient(store)
    private val qq = QqLoginClient(store)
    private val bodian = BodianLoginClient(store)
    private val feiniu = FeiniuLoginClient(store)

    /** 洛雪不用登录，所以不在扫码客户端里。 */
    override val providers: List<LoginProvider> = listOf(
        LoginProvider(
            id = "kugou", displayName = "酷狗概念版", shortName = "酷狗", letter = "K",
            markColor = 0xFF2563EB, kind = LoginKind.QR,
            note = "用酷狗概念版 App 扫码，扫完在手机上确认。",
        ),
        LoginProvider(
            id = "netease", displayName = "网易云音乐", shortName = "网易云", letter = "云",
            markColor = 0xFFDC2626, kind = LoginKind.QR,
            note = "用网易云音乐 App 扫码，扫完在手机上确认。",
        ),
        LoginProvider(
            id = "qq", displayName = "QQ 音乐", shortName = "QQ", letter = "Q",
            markColor = 0xFF16A34A, kind = LoginKind.QR,
            note = "用手机 QQ 扫码授权，授权后自动回到这里。",
        ),
        LoginProvider(
            id = "bodian", displayName = "波点音乐", shortName = "波点", letter = "波",
            markColor = 0xFF0D9488, kind = LoginKind.QR,
            note = "用波点音乐 App 扫码，扫完在手机上确认。",
        ),
        LoginProvider(
            id = "feiniu", displayName = "飞牛", shortName = "飞牛", letter = "飞",
            markColor = 0xFF0891B2, kind = LoginKind.PASSWORD,
            note = "填 NAS 地址和账号，登录后直接用这台 NAS 上的歌。",
            formFields = listOf(
                LoginField("base", "NAS 地址", "http://192.168.2.57:5666", defaultValue = "http://192.168.2.57:5666"),
                LoginField("username", "账号", "用户名"),
                LoginField("password", "密码", "密码", secret = true),
            ),
        ),
        LoginProvider(
            id = "lx", displayName = "洛雪音乐", shortName = "洛雪", letter = "雪",
            markColor = 0xFFE11D48, kind = LoginKind.NONE,
            note = "洛雪不需要账号，直接用你配的音源。",
        ),
    )

    private val qrClients: Map<String, QrLoginClient> = mapOf(
        "kugou" to kugou, "netease" to netease, "qq" to qq, "bodian" to bodian,
    )

    private val _accounts = MutableStateFlow(
        providers.map { provider ->
            ProviderAccount(
                providerId = provider.id,
                status = when {
                    !provider.canSignIn -> RowStatus.OFF
                    provider.kind == LoginKind.NONE -> RowStatus.ACCOUNTLESS
                    else -> RowStatus.SIGNED_OUT
                },
            )
        },
    )
    override val accounts: StateFlow<List<ProviderAccount>> = _accounts.asStateFlow()

    private val _session = MutableStateFlow<LoginSession?>(null)
    override val session: StateFlow<LoginSession?> = _session.asStateFlow()

    private val _activeProviderId = MutableStateFlow<String?>(null)
    override val activeProviderId: StateFlow<String?> = _activeProviderId.asStateFlow()

    private var pollJob: Job? = null

    override suspend fun hydrate() = withContext(Dispatchers.IO) {
        _accounts.value = _accounts.value.map { account ->
            val saved = store.read(account.providerId)
            if (saved != null) {
                account.copy(status = RowStatus.SIGNED_IN, user = saved.first)
            } else if (account.status == RowStatus.SIGNED_IN) {
                account.copy(status = RowStatus.SIGNED_OUT, user = null)
            } else {
                account
            }
        }
        _activeProviderId.value = _accounts.value.firstOrNull { it.status == RowStatus.SIGNED_IN }?.providerId
    }

    override suspend fun startLogin(providerId: String) {
        val provider = providers.firstOrNull { it.id == providerId } ?: return
        if (!provider.canSignIn) return
        closeLogin()
        _activeProviderId.value = providerId
        if (provider.kind == LoginKind.NONE) {
            _session.value = LoginSession(
                providerId = provider.id,
                phase = LoginPhase.CHECKING,
                title = provider.displayName,
                note = provider.note,
            )
            markSignedIn(provider.id, LoginUser("lx", "洛雪音乐"))
            _session.value = null
            return
        }
        if (provider.kind == LoginKind.PASSWORD) {
            _session.value = LoginSession(
                providerId = provider.id,
                phase = LoginPhase.CHOOSING_METHOD,
                methods = listOf(LoginMethod("account", "账号登录")),
                selectedMethodId = "account",
                title = provider.displayName,
                note = provider.note,
            )
            return
        }
        val client = qrClients[provider.id] ?: return
        _session.value = LoginSession(
            providerId = provider.id,
            phase = LoginPhase.WAITING,
            methods = listOf(LoginMethod(provider.id, "扫码登录")),
            selectedMethodId = provider.id,
            title = provider.displayName,
            note = provider.note,
        )
        pollJob = scope.launch { runQrLogin(provider, client) }
    }

    private suspend fun runQrLogin(provider: LoginProvider, client: QrLoginClient) {
        val code = runCatching { client.requestCode() }.getOrElse { error ->
            fail(provider, LoginFailure(
                kind = "B",
                title = "没能取到二维码",
                note = provider.note,
                message = error.message ?: "网络错误",
            ))
            return
        }
        val current = _session.value ?: return
        _session.value = current.copy(
            phase = LoginPhase.WAITING,
            codePayload = code.payload,
            codeImage = code.imageBytes,
            selectedMethodId = code.methodId,
            methods = listOf(LoginMethod(code.methodId, code.methodLabel)),
        )
        // 二维码有效期给 3 分钟，超时按过期处理（和平台自己给的一致）。
        val deadline = System.currentTimeMillis() + 180_000
        while (System.currentTimeMillis() < deadline) {
            delay(1_200)
            if (_session.value?.providerId != provider.id) return
            val checkKey = code.payload ?: qrKeyOf(provider.id).orEmpty()
            when (val state = runCatching { client.check(checkKey) }.getOrElse {
                QrState.Failed("B", it.message ?: "网络错误")
            }) {
                QrState.Waiting -> Unit
                QrState.Scanned -> {
                    val snapshot = _session.value ?: return
                    _session.value = snapshot.copy(phase = LoginPhase.SCANNED, scannedAt = System.currentTimeMillis())
                }
                QrState.Expired -> {
                    fail(provider, LoginFailure(
                        kind = "A",
                        title = "二维码已过期",
                        note = "重新点一下这个平台，会换一张新的码。",
                        message = "二维码在 3 分钟内没有确认。",
                        action = "retry",
                    ))
                    return
                }
                is QrState.Failed -> {
                    fail(provider, LoginFailure(
                        kind = state.kind,
                        title = "登录没能完成",
                        note = provider.note,
                        message = state.message,
                    ))
                    return
                }
                is QrState.Confirmed -> {
                    val snapshot = _session.value
                    _session.value = snapshot?.copy(phase = LoginPhase.CHECKING, confirmedAt = System.currentTimeMillis())
                    markSignedIn(provider.id, state.user)
                    delay(600)
                    _session.value = null
                    return
                }
            }
        }
        fail(provider, LoginFailure(
            kind = "A",
            title = "二维码已过期",
            note = "重新点一下这个平台，会换一张新的码。",
            message = "二维码在 3 分钟内没有确认。",
        ))
    }

    /** QQ 的码不是文字：轮询只需要知道「问哪一轮」，键由客户端自己记着。 */
    private fun qrKeyOf(providerId: String): String? = if (providerId == "qq") "qq" else null

    private suspend fun fail(provider: LoginProvider, failure: LoginFailure) {
        val snapshot = _session.value ?: return
        _session.value = snapshot.copy(phase = LoginPhase.CHOOSING_METHOD, failure = failure)
        _accounts.value = _accounts.value.map {
            if (it.providerId == provider.id) it.copy(status = RowStatus.RAN_OUT) else it
        }
    }

    private fun markSignedIn(providerId: String, user: LoginUser) {
        _activeProviderId.value = providerId
        _accounts.value = _accounts.value.map {
            if (it.providerId == providerId) it.copy(status = RowStatus.SIGNED_IN, user = user) else it
        }
    }

    override suspend fun selectMethod(methodId: String) {
        val current = _session.value ?: return
        _session.value = current.copy(selectedMethodId = methodId)
    }

    override fun closeLogin() {
        pollJob?.cancel()
        pollJob = null
        _session.value = null
    }

    override suspend fun submitForm(providerId: String, values: Map<String, String>) {
        val provider = providers.firstOrNull { it.id == providerId } ?: return
        val current = _session.value ?: return
        _session.value = current.copy(phase = LoginPhase.CHECKING)
        try {
            val user = when (providerId) {
                "feiniu" -> feiniu.login(
                    base = values["base"].orEmpty(),
                    username = values["username"].orEmpty(),
                    password = values["password"].orEmpty(),
                )
                else -> throw LoginNetworkException("这个平台没有表单登录")
            }
            markSignedIn(providerId, user)
            delay(500)
            _session.value = null
        } catch (error: Exception) {
            fail(provider, LoginFailure(
                kind = "C",
                title = "登录没有成功",
                note = "核对 NAS 地址、账号和密码后再试一次。",
                message = error.message ?: "未知错误",
            ))
        }
    }

    override suspend fun logout(providerId: String) = withContext(Dispatchers.IO) {
        runCatching {
            when (providerId) {
                "kugou" -> kugou.clear()
                "netease" -> netease.clear()
                "qq" -> qq.clear()
                "bodian" -> bodian.clear()
                "feiniu" -> feiniu.clear()
                "lx" -> Unit
            }
        }
        _accounts.value = _accounts.value.map {
            if (it.providerId == providerId && it.status == RowStatus.SIGNED_IN) {
                it.copy(status = RowStatus.SIGNED_OUT, user = null)
            } else {
                it
            }
        }
        if (_activeProviderId.value == providerId) {
            _activeProviderId.value = _accounts.value.firstOrNull { it.status == RowStatus.SIGNED_IN }?.providerId
        }
    }

    override suspend fun switchTo(providerId: String) {
        _activeProviderId.value = providerId
    }

    /** 给别处查「这个平台现在是谁」。 */
    fun userOf(providerId: String): LoginUser? =
        _accounts.value.firstOrNull { it.providerId == providerId }?.user
}