package dev.folia.data.online.login

import android.content.Context
import dev.folia.domain.login.LoginUser
import org.json.JSONObject

/** 扫码轮询的一次回答。 */
sealed interface QrState {
    data object Waiting : QrState
    data object Scanned : QrState
    data object Expired : QrState
    data class Confirmed(val user: LoginUser) : QrState
    data class Failed(val kind: String, val message: String) : QrState
}

/** 一个扫码登录平台要知道的三件事：要一个码、把码画成什么、问一次扫没扫。 */
interface QrLoginClient {
    val providerId: String

    /** 取码：返回二维码里要写的内容，以及可选的图片地址（QQ 的码是图片）。 */
    suspend fun requestCode(): QrCode

    /** 问一次。 */
    suspend fun check(code: String): QrState

    /** 退出时清掉这个平台的凭据。 */
    suspend fun clear()
}

data class QrCode(
    /** 二维码内容（本地编码成图）。 */
    val payload: String? = null,
    /** 平台直接给的二维码图片地址（本地没法自己编码时用）。 */
    val imageUrl: String? = null,
    /** 平台给的码图（QQ 的 ptqrshow）：必须和这次请求的 qrsig 成对，不能换地址重取。 */
    val imageBytes: ByteArray? = null,
    val methodId: String,
    val methodLabel: String,
)

/**
 * 登录凭据的落盘。
 *
 * 一个平台一条 JSON（token / cookies / 用户资料），和 sonnet 一样按平台隔离：
 * 退出一个平台不碰别的平台。
 */
class LoginSessionStore(context: Context) {

    private val prefs = context.getSharedPreferences("login_sessions", Context.MODE_PRIVATE)

    fun save(providerId: String, user: LoginUser, credentials: Map<String, String>) {
        val json = JSONObject()
            .put("id", user.id)
            .put("nickname", user.nickname)
            .put("avatar", user.avatarUrl ?: "")
            .put("credentials", JSONObject(credentials.toMap()))
        prefs.edit().putString(providerId, json.toString()).apply()
    }

    fun read(providerId: String): Pair<LoginUser, Map<String, String>>? {
        val raw = prefs.getString(providerId, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val user = LoginUser(
                id = json.optString("id"),
                nickname = json.optString("nickname"),
                avatarUrl = json.optString("avatar").takeIf { it.isNotBlank() },
            )
            val credentials = json.optJSONObject("credentials") ?: JSONObject()
            user to credentials.keys().asSequence().associateWith { credentials.optString(it) }
        }.getOrNull()
    }

    fun credentials(providerId: String): Map<String, String> = read(providerId)?.second ?: emptyMap()

    fun clear(providerId: String) {
        prefs.edit().remove(providerId).apply()
    }

    fun has(providerId: String): Boolean = prefs.contains(providerId)
}

// ---------------------------------------------------------------------------
// 酷狗概念版（`kugou.js:4620-4740`，与官方 H5 扫码同一套签名）
// ---------------------------------------------------------------------------

class KugouLoginClient(
    private val store: LoginSessionStore,
    private val device: () -> Pair<String, String>,
) : QrLoginClient {

    override val providerId = "kugou"

    private val salt = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt"
    private val androidAppId = "3116"
    private val srcAppId = "2919"
    private val clientVer = "11440"

    override suspend fun requestCode(): QrCode {
        val key = requestKey()
        if (key.isBlank()) throw LoginNetworkException("酷狗二维码 key 获取失败")
        return QrCode(
            payload = "https://h5.kugou.com/apps/loginQRCode/html/index.html?qrcode=$key",
            methodId = "kugou-app",
            methodLabel = "酷狗 App 扫码",
        )
    }

    private suspend fun requestKey(): String {
        val body = signedGet(
            "https://login-user.kugou.com",
            "/v2/qrcode",
            linkedMapOf(
                "appid" to "1001",
                "type" to "1",
                "plat" to "4",
                "qrcode_txt" to "https://h5.kugou.com/apps/loginQRCode/html/index.html?appid=$androidAppId&",
                "srcappid" to srcAppId,
            ),
        )
        val data = body.optJSONObject("data")
        return data?.optString("qrcode")?.takeIf { it.isNotBlank() }
            ?: data?.optString("qrcode_key")?.takeIf { it.isNotBlank() }
            ?: body.optString("qrcode")
    }

    private suspend fun signedGet(base: String, path: String, extra: LinkedHashMap<String, String>): JSONObject {
        val (mid, dfid) = device()
        val params = linkedMapOf(
            "dfid" to dfid,
            "mid" to mid,
            "uuid" to mid,
            "clientver" to clientVer,
            "clienttime" to (System.currentTimeMillis() / 1000).toString(),
        ).apply { putAll(extra) }
        val signatureSource = params.keys.sorted().joinToString("") { "$it=${params[it]}" }
        params["signature"] = md5Lower("$salt$signatureSource$salt")
        val query = params.entries.joinToString("&") { "${it.key.urlEncode()}=${it.value.urlEncode()}" }
        val reply = LoginHttp.get(
            "$base$path?$query",
            headers = mapOf(
                "Referer" to "https://www.kugou.com/",
                "Accept" to "application/json, text/plain, */*",
            ),
        )
        return JSONObject(reply.body)
    }

    override suspend fun check(code: String): QrState {
        val key = code.substringAfter("qrcode=", "")
        if (key.isBlank()) return QrState.Expired
        val body = runCatching {
            signedGet(
                "https://login-user.kugou.com",
                "/v2/get_userinfo_qrcode",
                linkedMapOf(
                    "plat" to "4",
                    "appid" to androidAppId,
                    "srcappid" to srcAppId,
                    "qrcode" to key,
                ),
            )
        }.getOrElse { return QrState.Failed("B", it.message ?: "网络错误") }
        val data = body.optJSONObject("data") ?: JSONObject()
        return when (data.optInt("status", body.optInt("status", 0))) {
            0 -> QrState.Expired
            1 -> QrState.Waiting
            2 -> QrState.Scanned
            4 -> {
                val userId = data.optString("userid").ifBlank { data.optString("user_id") }
                val token = data.optString("token").ifBlank { data.optString("t") }
                if (userId.isBlank() || token.isBlank()) {
                    QrState.Failed("G", "酷狗没有返回账号凭据")
                } else {
                    val user = LoginUser(userId, data.optString("nickname").ifBlank { "酷狗用户 $userId" },
                        data.optString("pic").takeIf { it.isNotBlank() })
                    store.save(providerId, user, mapOf("userid" to userId, "token" to token))
                    QrState.Confirmed(user)
                }
            }
            else -> QrState.Waiting
        }
    }

    override suspend fun clear() {
        store.clear(providerId)
    }
}

// ---------------------------------------------------------------------------
// 网易云音乐（官方扫码接口 music.163.com/api/login/qrcode）
// ---------------------------------------------------------------------------

class NeteaseLoginClient(private val store: LoginSessionStore) : QrLoginClient {

    override val providerId = "netease"

    private val base = "https://music.163.com"

    override suspend fun requestCode(): QrCode {
        val reply = LoginHttp.postForm(
            "$base/api/login/qrcode/unikey",
            mapOf("type" to "1"),
            headers = mapOf("Referer" to "$base/", "Cookie" to "os=pc; appver=2.9.7"),
        )
        val json = JSONObject(reply.body)
        val key = json.optString("unikey")
        if (key.isBlank()) throw LoginNetworkException("网易云二维码 key 获取失败")
        return QrCode(
            payload = "$base/login?codekey=$key",
            methodId = "netease-app",
            methodLabel = "网易云音乐 App 扫码",
        )
    }

    override suspend fun check(code: String): QrState {
        val key = code.substringAfter("codekey=", "")
        if (key.isBlank()) return QrState.Expired
        val reply = runCatching {
            LoginHttp.postForm(
                "$base/api/login/qrcode/client/login?key=$key&type=1",
                emptyMap(),
                headers = mapOf("Referer" to "$base/", "Cookie" to "os=pc"),
            )
        }.getOrElse { return QrState.Failed("B", it.message ?: "网络错误") }
        val json = JSONObject(reply.body)
        return when (json.optInt("code")) {
            800 -> QrState.Expired
            801 -> QrState.Waiting
            802 -> QrState.Scanned
            803 -> {
                val cookies = reply.cookies()
                val cookieHeader = reply.headers.entries
                    .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                    .flatMap { it.value }
                    .mapNotNull { it.substringBefore(';').takeIf(String::isNotBlank) }
                    .joinToString("; ")
                if (cookieHeader.isBlank()) return QrState.Failed("G", "网易云没有返回登录凭据")
                val userId = cookies["MUSIC_U"]?.take(16) ?: "netease"
                val user = LoginUser(userId, "网易云用户", null)
                store.save(providerId, user, mapOf("cookie" to cookieHeader, "MUSIC_U" to (cookies["MUSIC_U"] ?: "")))
                QrState.Confirmed(user)
            }
            else -> QrState.Waiting
        }
    }

    override suspend fun clear() {
        store.clear(providerId)
    }
}

// ---------------------------------------------------------------------------
// 波点音乐（`bodian.js:505-570`）
// ---------------------------------------------------------------------------

class BodianLoginClient(private val store: LoginSessionStore) : QrLoginClient {

    override val providerId = "bodian"

    private val apiOrigin = "https://bd-api.kuwo.cn"
    private val deviceId = "bodian-android-" + md5Lower(System.currentTimeMillis().toString()).take(16)

    private fun sign(path: String, params: Map<String, String>, body: String = ""): String {
        val query = params.entries.joinToString("&") { "${it.key.urlEncode()}=${it.value.urlEncode()}" }
        var seed = "kuwotest" + query.filter { it.isLetterOrDigit() }.toCharArray().sorted().joinToString("")
        if (body.isNotEmpty()) seed += md5Lower("${body}kuwotest")
        return md5Lower(seed + path)
    }

    private suspend fun call(path: String, params: Map<String, String> = emptyMap(), body: JSONObject? = null): JSONObject {
        val query = linkedMapOf(
            "uid" to store.credentials(providerId)["uid"].orEmpty().ifBlank { "-1" },
            "token" to store.credentials(providerId)["token"].orEmpty(),
        ).apply { putAll(params) }
        query["timestamp"] = System.currentTimeMillis().toString()
        query["sign"] = sign(path, query, body?.toString() ?: "")
        val url = apiOrigin + path + "?" + query.entries.joinToString("&") {
            "${it.key.urlEncode()}=${it.value.urlEncode()}"
        }
        val headers = mapOf(
            "plat" to "win",
            "channel" to "W1",
            "ver" to "1.1.7",
            "svrver" to "13",
            "brand" to "Windows",
            "net" to "wifi",
            "devid" to deviceId,
            "qimei36" to deviceId,
        )
        val reply = if (body != null) {
            LoginHttp.postJson(url, body.toString(), headers)
        } else {
            LoginHttp.get(url, headers)
        }
        return JSONObject(reply.body)
    }

    /** 给歌单读取用：同一个签名与请求头，只是换路径和参数。 */
    internal suspend fun api(path: String, params: Map<String, String> = emptyMap()): JSONObject =
        call("/api/$path", params)

    override suspend fun requestCode(): QrCode {
        val body = call("/api/ucenter/login/qrCode")
        val key = body.optJSONObject("data")?.optString("qrCode").orEmpty()
        if (key.isBlank()) throw LoginNetworkException("波点二维码 key 获取失败")
        return QrCode(
            payload = "https://bodian-oia.kuwo.cn/bodian/download.html?pageName=login_pc&pt=3&id=$key",
            methodId = "bodian-app",
            methodLabel = "波点音乐 App 扫码",
        )
    }

    override suspend fun check(code: String): QrState {
        val key = code.substringAfter("id=", "")
        if (key.isBlank()) return QrState.Expired
        val body = runCatching { call("/api/ucenter/login/qrCodeStatus", mapOf("qrCode" to key)) }
            .getOrElse { return QrState.Failed("B", it.message ?: "网络错误") }
        return when (body.optJSONObject("data")?.optInt("status")) {
            1 -> QrState.Waiting
            2 -> QrState.Expired
            3 -> confirm(key)
            else -> QrState.Waiting
        }
    }

    private suspend fun confirm(key: String): QrState {
        val body = runCatching {
            call("/api/ucenter/users/login", body = JSONObject().put("authType", 10).put("qrCode", key))
        }.getOrElse {
            // 11027：扫了还没确认。
            return QrState.Scanned
        }
        val data = body.optJSONObject("data") ?: return QrState.Failed("G", "波点没有返回账号")
        val info = data.optJSONObject("userInfo") ?: JSONObject()
        val uid = data.optString("uid").ifBlank { info.optString("uid") }
        val token = data.optString("token")
        if (uid.isBlank() || token.isBlank()) return QrState.Failed("G", "波点没有返回账号凭据")
        val user = LoginUser(uid, info.optString("nickname").ifBlank { "波点用户" },
            info.optString("headImg").takeIf { it.isNotBlank() })
        store.save(providerId, user, mapOf("uid" to uid, "token" to token))
        return QrState.Confirmed(user)
    }

    override suspend fun clear() {
        store.clear(providerId)
    }
}

// ---------------------------------------------------------------------------
// 飞牛 NAS（`fnmusicTransport.ts:123` POST /music/api/v1/user/password-login）
// ---------------------------------------------------------------------------

class FeiniuLoginClient(private val store: LoginSessionStore) {

    val providerId = "feiniu"

    /**
     * 飞牛 fnMusic 登录（对照 `electron/fnmusic/fnmusicApiBridge.cjs` 的 login）：
     * POST /music/api/v1/user/password-login，body 里密码是 SHA-256，另带一个持久复用的 deviceId；
     * 回包是 {code,msg,data} 信封，code 0/200 才算成功，120001 是账号或密码错；
     * 令牌字段叫 userToken（不是 token），用户信息在 data.user（guid / name）。
     *
     * 服务器地址两种都收（与桌面端同一条判断）：
     * - 纯 FN ID（一段 DNS 标签）→ FN Connect 中继，依次试 https://<id>.5ddd.com、https://<id>.fnos.net；
     * - IP / 域名 / 带协议端口 → 原样直连（局域网 http 默认，自签名 https 放行）。
     */
    suspend fun login(base: String, username: String, password: String): LoginUser {
        val candidates = serverCandidates(base)
        val saved = store.credentials(providerId)
        val deviceId = saved["deviceId"]?.takeIf { it.isNotBlank() }
            ?: java.util.UUID.randomUUID().toString().replace("-", "")
        val body = JSONObject()
            .put("username", username)
            .put("password", sha256Hex(password))
            .put("deviceId", deviceId)

        val failures = mutableListOf<String>()
        var settled: Pair<String, JSONObject>? = null
        for (candidate in candidates) {
            val host = runCatching { java.net.URI(candidate).host }.getOrNull() ?: candidate
            val reply = runCatching {
                LoginHttp.postJson(
                    "$candidate/music/api/v1/user/password-login",
                    body.toString(),
                    headers = mapOf("Accept" to "application/json"),
                    cookie = if (isFnosRelay(candidate)) RELAY_COOKIE else null,
                    insecureTls = isPrivateHost(host),
                )
            }.getOrNull()
            if (reply == null || reply.status !in 200..299) {
                failures += "$host: 连不上（${reply?.status ?: "网络错误"}）"
                continue
            }
            val json = runCatching { JSONObject(reply.body) }.getOrNull()
            if (json == null || !json.has("code")) {
                // 回的不是 fnOS 的 JSON（网关网页 / 别的服务）：换下一个候选。
                failures += "$host: 返回的不是飞牛接口"
                continue
            }
            settled = candidate to json
            break
        }
        val (origin, json) = settled
            ?: throw LoginNetworkException(failures.joinToString("；").ifBlank { "服务器地址无效" })

        val code = json.optInt("code", 200)
        if (code != 0 && code != 200) {
            val msg = json.optString("msg").ifBlank { "code=$code" }
            throw LoginNetworkException(if (code == 120001) "账号或密码不对（$msg）" else "飞牛拒绝登录：$msg")
        }
        val data = json.optJSONObject("data") ?: JSONObject()
        val token = data.optString("userToken").ifBlank { data.optString("token") }
        if (token.isBlank()) throw LoginNetworkException("飞牛没有返回登录令牌（userToken）")
        val userJson = data.optJSONObject("user") ?: JSONObject()
        val userId = userJson.optString("guid")
            .ifBlank { userJson.optString("id") }
            .ifBlank { userJson.optString("uid") }
            .ifBlank { username }
        val nickname = userJson.optString("name")
            .ifBlank { userJson.optString("nickname") }
            .ifBlank { username }
        val user = LoginUser(id = userId, nickname = nickname, avatarUrl = null)
        store.save(
            providerId,
            user,
            mapOf(
                "base" to origin,
                "token" to token,
                "deviceId" to deviceId,
                "username" to username,
            ),
        )
        return user
    }

    /** 已登录的服务器地址与令牌（歌单、播放等接口都靠它）。 */
    fun session(): Triple<String, String, String>? {
        val creds = store.credentials(providerId)
        val base = creds["base"]?.takeIf { it.isNotBlank() } ?: return null
        val token = creds["token"]?.takeIf { it.isNotBlank() } ?: return null
        return Triple(base, token, creds["deviceId"].orEmpty())
    }

    /** 服务器地址 → 依次尝试的候选（FN ID 两个中继集群，其余一个直连地址）。 */
    internal fun serverCandidates(input: String): List<String> {
        val raw = input.trim()
        if (raw.isEmpty()) throw LoginNetworkException("填一下 NAS 地址或 FN ID")
        if (FN_ID_PATTERN.matches(raw) && !raw.equals("localhost", ignoreCase = true)) {
            return RELAY_CLUSTERS.map { "https://${raw.lowercase()}.$it" }
        }
        return listOf(normalizeBase(raw))
    }

    internal fun normalizeBase(value: String): String {
        var raw = value.trim()
        if (raw.isEmpty()) throw LoginNetworkException("填一下 NAS 地址或 FN ID")
        if (!Regex("^[a-z][a-z\\d+.-]*://", RegexOption.IGNORE_CASE).containsMatchIn(raw)) raw = "http://$raw"
        val uri = runCatching { java.net.URI(raw) }.getOrNull()
            ?: throw LoginNetworkException("服务器地址无效")
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") throw LoginNetworkException("服务器地址要 http 或 https")
        val host = uri.host?.lowercase() ?: throw LoginNetworkException("服务器地址无效")
        // 中继一律 https，且只留主机（复制浏览器地址栏时带的路径会拼坏请求）。
        val relayCluster = RELAY_CLUSTERS.firstOrNull { host.endsWith(".$it") }
        if (relayCluster != null) return "https://$host"
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return "$scheme://$host$port"
    }

    private fun isFnosRelay(base: String): Boolean =
        runCatching { java.net.URI(base).host?.lowercase()?.endsWith(".$RELAY_FNOS") == true }.getOrDefault(false)

    /** 私网 / 本机地址：自签名证书只在这类地址上放行。 */
    private fun isPrivateHost(host: String): Boolean {
        if (host == "localhost" || host == "127.0.0.1") return true
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() != null }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            return a == 10 || a == 127 ||
                (a == 192 && b == 168) ||
                (a == 172 && b in 16..31) ||
                (a == 169 && b == 254)
        }
        return host.endsWith(".local")
    }

    private companion object {
        val FN_ID_PATTERN = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$", RegexOption.IGNORE_CASE)
        const val RELAY_FNOS = "fnos.net"
        val RELAY_CLUSTERS = listOf("5ddd.com", "fnos.net")
        const val RELAY_COOKIE = "mode=relay"
    }

    suspend fun clear() {
        store.clear(providerId)
    }
}

// ---------------------------------------------------------------------------
// QQ 音乐（`qq-login-qr.js`，ptlogin 扫码 + 换票）
// ---------------------------------------------------------------------------

class QqLoginClient(private val store: LoginSessionStore) : QrLoginClient {

    override val providerId = "qq"

    private val userAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    override suspend fun requestCode(): QrCode {
        val timestamp = System.currentTimeMillis()
        val url = "https://ssl.ptlogin2.qq.com/ptqrshow?appid=716027609&e=2&l=M&s=3&d=72&v=4" +
            "&t=$timestamp&daid=383&pt_3rd_aid=100497308&u1=https%3A%2F%2Fgraph.qq.com%2Foauth2.0%2Flogin_jump"
        val (bytes, cookies) = LoginHttp.getBinary(
            url,
            headers = mapOf("User-Agent" to userAgent, "Referer" to "https://xui.ptlogin2.qq.com/"),
        )
        val qrsig = cookies["qrsig"] ?: throw LoginNetworkException("QQ 没有返回 qrsig")
        val token = hash33(qrsig)
        pendingQrSig = qrsig
        qrToken = token
        return QrCode(
            imageBytes = bytes,
            methodId = "qq-app",
            methodLabel = "手机 QQ 扫码",
        )
    }

    private var pendingQrSig: String = ""
    private var qrToken: String = ""

    override suspend fun check(code: String): QrState {
        if (pendingQrSig.isEmpty()) return QrState.Expired
        val url = "https://ssl.ptlogin2.qq.com/ptqrlogin?u1=https%3A%2F%2Fgraph.qq.com%2Foauth2.0%2Flogin_jump" +
            "&ptqrtoken=$qrToken&ptredirect=1&h=1&t=1&g=1&from_ui=1&ptlang=2052" +
            "&action=0-0-${System.currentTimeMillis()}&js_ver=20102616&js_type=1&login_sig=" +
            "&pt_uistyle=40&aid=716027609&daid=383&pt_3rd_aid=100497308&has_onekey=1"
        val reply = runCatching {
            LoginHttp.get(
                url,
                headers = mapOf("User-Agent" to userAgent, "Referer" to "https://xui.ptlogin2.qq.com/"),
                cookie = "qrsig=$pendingQrSig",
            )
        }.getOrElse { return QrState.Failed("B", it.message ?: "网络错误") }
        val text = reply.body
        val codeValue = Regex("ptuiCB\\('(\\d+)'").find(text)?.groupValues?.get(1)
        return when (codeValue) {
            "66" -> { pendingQrSig = ""; QrState.Expired }
            "67" -> QrState.Scanned
            "65" -> QrState.Expired
            "0" -> {
                val checkSig = Regex("'([^']*check_sig[^']*)'").find(text)?.groupValues?.get(1)
                    ?: Regex("ptuiCB\\('0','0','([^']+)'").find(text)?.groupValues?.get(1)
                if (checkSig.isNullOrBlank()) {
                    QrState.Failed("G", "QQ 登录没有给出换票地址")
                } else {
                    completeLogin(checkSig)
                }
            }
            else -> QrState.Waiting
        }
    }

    /** 换票：check_sig → 授权 code → QQ 音乐 QQLogin。这一段任何一步失败都按「没登成」报。 */
    private suspend fun completeLogin(checkSigUrl: String): QrState = runCatching {
        val cookieHeader = "qrsig=$pendingQrSig"
        val sigReply = LoginHttp.get(checkSigUrl, headers = mapOf("User-Agent" to userAgent), cookie = cookieHeader)
        val jar = linkedMapOf<String, String>().apply {
            putAll(sigReply.cookies())
            put("qrsig", pendingQrSig)
        }
        val pSkey = jar["p_skey"] ?: return QrState.Failed("G", "QQ 换票没有拿到 p_skey")
        val uin = jar["uin"] ?: jar["p_uin"] ?: return QrState.Failed("G", "QQ 换票没有拿到 uin")
        val cookie = jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
        val authorize = LoginHttp.get(
            "https://graph.qq.com/oauth2.0/authorize?response_type=code&client_id=100497308" +
                "&redirect_uri=https%3A%2F%2Fy.qq.com%2Fportal%2Fwx_redirect.html%3Flogin_type%3D1%26surl%3Dhttps%3A%2F%2Fy.qq.com%2F" +
                "&scope=get_user_info&state=state",
            headers = mapOf("User-Agent" to userAgent),
            cookie = cookie,
        )
        val location = authorize.headers.entries.firstOrNull { it.key.equals("Location", ignoreCase = true) }
            ?.value?.firstOrNull()
        val code = location?.substringAfter("code=", "")?.substringBefore("&")
            ?: Regex("code=([0-9A-Za-z]+)").find(authorize.body)?.groupValues?.get(1)
        if (code.isNullOrBlank()) return QrState.Failed("G", "QQ 授权没有拿到 code")
        val music = LoginHttp.postJson(
            "https://u.y.qq.com/cgi-bin/musicu.fcg",
            JSONObject()
                .put("comm", JSONObject().put("ct", 24).put("cv", 0))
                .put(
                    "req_0",
                    JSONObject()
                        .put("module", "QQConnectLogin.LoginServer")
                        .put("method", "QQLogin")
                        .put("param", JSONObject().put("code", code)),
                ).toString(),
            headers = mapOf("User-Agent" to userAgent, "Referer" to "https://y.qq.com/"),
            cookie = cookie,
        )
        val musicKey = music.cookies()["qm_keyst"] ?: music.cookies()["qqmusic_key"]
        val uinValue = music.cookies()["uin"] ?: uin.trimStart('o')
        if (musicKey.isNullOrBlank()) return QrState.Failed("G", "QQ 音乐没有给登录凭据")
        val user = LoginUser(uinValue, "QQ 音乐用户", null)
        store.save(providerId, user, mapOf("cookie" to music.cookies().entries.joinToString("; ") { "${it.key}=${it.value}" }))
        pendingQrSig = ""
        QrState.Confirmed(user)
    }.getOrElse { QrState.Failed("B", it.message ?: "QQ 登录失败") }

    override suspend fun clear() {
        pendingQrSig = ""
        store.clear(providerId)
    }

    /** ptqrtoken = hash33(qrsig)（ptlogin 的固定算法）。 */
    private fun hash33(value: String): String {
        var hash = 0L
        value.forEach { char ->
            hash = (hash shl 5) + hash + char.code
        }
        return (hash and 0x7FFFFFFFL).toString()
    }
}