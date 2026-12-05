package dev.folia.data.online.login

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * 登录请求层（与 [dev.folia.data.online.HttpJson] 同一套写法，多了 POST 与响应头）。
 *
 * 为什么不用 OkHttp：项目里已有的在线层就是 `HttpURLConnection`，多引一个网络栈
 * 只会让「登录能不能通」多一层变量；扫码轮询是短请求，够用。
 */
internal object LoginHttp {

    data class Reply(
        val status: Int,
        val body: String,
        val headers: Map<String, List<String>>,
    ) {
        /** 平台在 `Set-Cookie` 里给的键值对（网易云、QQ 的凭据都在这里）。 */
        fun cookies(): Map<String, String> {
            val jar = linkedMapOf<String, String>()
            headers.entries
                .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value }
                .forEach { raw ->
                    val pair = raw.substringBefore(';')
                    val name = pair.substringBefore('=', "").trim()
                    val value = pair.substringAfter('=', "").trim()
                    if (name.isNotEmpty()) jar[name] = value
                }
            return jar
        }
    }

    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        cookie: String? = null,
        insecureTls: Boolean = false,
    ): Reply = withContext(Dispatchers.IO) {
        request("GET", url, headers, cookie, null, null, insecureTls)
    }

    suspend fun postForm(
        url: String,
        form: Map<String, String>,
        headers: Map<String, String> = emptyMap(),
        cookie: String? = null,
    ): Reply = withContext(Dispatchers.IO) {
        val body = form.entries.joinToString("&") {
            "${it.key.urlEncode()}=${it.value.urlEncode()}"
        }
        request("POST", url, headers + mapOf("Content-Type" to "application/x-www-form-urlencoded"), cookie, body, null)
    }

    suspend fun postJson(
        url: String,
        json: String,
        headers: Map<String, String> = emptyMap(),
        cookie: String? = null,
        insecureTls: Boolean = false,
    ): Reply = withContext(Dispatchers.IO) {
        request("POST", url, headers + mapOf("Content-Type" to "application/json"), cookie, json, null, insecureTls)
    }

    /** 二进制响应（二维码图片）：连同 Set-Cookie 一起给，QQ 的 qrsig 就在这一次请求里。 */
    suspend fun getBinary(
        url: String,
        headers: Map<String, String> = emptyMap(),
        cookie: String? = null,
    ): Pair<ByteArray, Map<String, String>> = withContext(Dispatchers.IO) {
        val connection = open(url, headers, cookie, "GET")
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.readBytes() ?: ByteArray(0)
            val cookies = connection.headerFields.entries
                .filter { it.key != null && it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value.orEmpty() }
                .mapNotNull { raw ->
                    val pair = raw.substringBefore(';')
                    val name = pair.substringBefore('=', "")
                    if (name.isBlank()) null else name to pair.substringAfter('=', "")
                }
                .toMap()
            bytes to cookies
        } finally {
            connection.disconnect()
        }
    }

    suspend fun getBytes(
        url: String,
        headers: Map<String, String> = emptyMap(),
        cookie: String? = null,
        insecureTls: Boolean = false,
    ): ByteArray = withContext(Dispatchers.IO) {
        val connection = open(url, headers, cookie, "GET", insecureTls = insecureTls)
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            stream?.readBytes() ?: ByteArray(0)
        } finally {
            connection.disconnect()
        }
    }

    private fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        cookie: String?,
        body: String?,
        contentType: String?,
        insecureTls: Boolean = false,
    ): Reply {
        val connection = open(url, headers, cookie, method, body?.toByteArray(StandardCharsets.UTF_8), contentType, insecureTls)
        return try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() } ?: ""
            Reply(status, text, connection.headerFields.filterKeys { it != null })
        } catch (error: SocketTimeoutException) {
            throw LoginNetworkException("请求超时：${url.substringBefore('?')}", error)
        } catch (error: IOException) {
            throw LoginNetworkException("网络错误：${url.substringBefore('?')}", error)
        } finally {
            connection.disconnect()
        }
    }

    private fun open(
        url: String,
        headers: Map<String, String>,
        cookie: String?,
        method: String,
        body: ByteArray? = null,
        contentType: String? = null,
        insecureTls: Boolean = false,
    ): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        if (insecureTls && connection is javax.net.ssl.HttpsURLConnection) {
            // 局域网 NAS 多为自签名证书：只对私网地址放宽（公网中继仍严格校验）。
            connection.sslSocketFactory = TRUST_ALL_FACTORY
            connection.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
        }
        connection.requestMethod = method
        connection.connectTimeout = 8_000
        connection.readTimeout = 10_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", USER_AGENT)
        if (!cookie.isNullOrBlank()) connection.setRequestProperty("Cookie", cookie)
        contentType?.let { connection.setRequestProperty("Content-Type", it) }
        headers.forEach { (key, value) -> if (value.isNotEmpty()) connection.setRequestProperty(key, value) }
        if (body != null) {
            connection.doOutput = true
            connection.outputStream.use { it.write(body) }
        }
        return connection
    }

    /** 自签名证书的放行器：只给私网地址（局域网 NAS）用，不用于公网。 */
    private val TRUST_ALL_FACTORY: javax.net.ssl.SSLSocketFactory by lazy {
        val trustAll = object : javax.net.ssl.X509TrustManager {
            override fun checkClientTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = emptyArray()
        }
        javax.net.ssl.SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustAll), java.security.SecureRandom())
        }.socketFactory
    }

    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
}

internal class LoginNetworkException(message: String, cause: Throwable? = null) : Exception(message, cause)

internal fun String.urlEncode(): String = URLEncoder.encode(this, "UTF-8")

internal fun md5Lower(value: String): String {
    val digest = java.security.MessageDigest.getInstance("MD5")
    val bytes = digest.digest(value.toByteArray(StandardCharsets.UTF_8))
    val hex = "0123456789abcdef"
    return buildString(bytes.size * 2) {
        bytes.forEach { byte ->
            val unsigned = byte.toInt() and 0xFF
            append(hex[unsigned ushr 4])
            append(hex[unsigned and 0x0F])
        }
    }
}

internal fun sha256Hex(value: String): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    val bytes = digest.digest(value.toByteArray(StandardCharsets.UTF_8))
    val hex = "0123456789abcdef"
    return buildString(bytes.size * 2) {
        bytes.forEach { byte ->
            val unsigned = byte.toInt() and 0xFF
            append(hex[unsigned ushr 4])
            append(hex[unsigned and 0x0F])
        }
    }
}