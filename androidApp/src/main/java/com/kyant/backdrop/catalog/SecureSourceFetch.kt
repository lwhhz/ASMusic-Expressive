package com.kyant.backdrop.catalog

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class SourceFetchException(
    message: String,
) : Exception(message)

internal data class SourceHttpRequest(
    val url: String,
    val method: String,
    val headers: List<Pair<String, String>>,
    val body: ByteArray?,
    val redirectMode: String,
)

internal data class SourceHttpResponse(
    val status: Int,
    val statusText: String,
    val url: String,
    val headers: List<Pair<String, String>>,
    val body: ByteArray,
)

/** 供 JS 侧 `AbortController` 取消正在进行的请求；也用于解析结束时的兜底清理。 */
internal class SourceFetchHandle {
    @Volatile private var cancelled: Boolean = false

    @Volatile private var cancelAction: (() -> Unit)? = null

    val isCancelled: Boolean get() = cancelled

    fun bind(action: () -> Unit) {
        if (cancelled) {
            runCatching(action)
        } else {
            cancelAction = action
            if (cancelled) {
                cancelAction = null
                runCatching(action)
            }
        }
    }

    fun cancel() {
        if (cancelled) return
        cancelled = true
        val action = cancelAction
        cancelAction = null
        runCatching { action?.invoke() }
    }
}

internal fun interface SourceHttpFetcher {
    suspend fun fetch(
        request: SourceHttpRequest,
        handle: SourceFetchHandle,
        timeoutMs: Long,
    ): SourceHttpResponse
}

/**
 * QuickJS 用户脚本唯一可用的网络出口：仅 HTTPS，重定向逐跳复检目标，
 * DNS 解析结果全部必须为公网地址（防 DNS rebinding 到内网），并限制响应大小与总超时。
 */
internal class SecureSourceFetch(
    private val client: OkHttpClient = defaultClient(),
) : SourceHttpFetcher {
    override suspend fun fetch(
        request: SourceHttpRequest,
        handle: SourceFetchHandle,
        timeoutMs: Long,
    ): SourceHttpResponse {
        if (handle.isCancelled) throw SourceFetchException("request canceled in source sandbox")
        val result =
            try {
                withTimeoutOrNull(timeoutMs.coerceAtLeast(1L)) {
                    fetchInternal(request, handle, timeoutMs.coerceAtLeast(1L))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SourceFetchException) {
                throw e
            } catch (e: IOException) {
                if (handle.isCancelled) throw SourceFetchException("request canceled in source sandbox")
                throw SourceFetchException(sanitizeIOException(e, request.url))
            } catch (e: Exception) {
                if (handle.isCancelled) throw SourceFetchException("request canceled in source sandbox")
                throw SourceFetchException("network error in source sandbox: ${e.javaClass.simpleName}")
            }
        return result ?: throw SourceFetchException("request timeout in source sandbox")
    }

    private suspend fun fetchInternal(
        request: SourceHttpRequest,
        handle: SourceFetchHandle,
        timeoutMs: Long,
    ): SourceHttpResponse {
        var currentUrl = request.url
        var method = request.method.uppercase().ifBlank { "GET" }
        if (!SourceFetchPolicy.isValidMethod(method)) {
            throw SourceFetchException("invalid HTTP method in source sandbox")
        }
        var body = request.body
        val headers = LinkedHashMap<String, String>()
        for ((rawName, rawValue) in request.headers) {
            val name = rawName.lowercase()
            // OkHttp 会根据 URL 与请求体自行计算 Host / Content-Length，拒绝脚本覆盖。
            if (name == "host" || name == "content-length") continue
            headers[name] = rawValue
        }
        val redirectMode = request.redirectMode.lowercase().ifBlank { "follow" }
        if (redirectMode !in setOf("follow", "error", "manual")) {
            throw SourceFetchException("invalid redirect mode in source sandbox")
        }
        val deadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L
        var hop = 0
        while (true) {
            if (handle.isCancelled) throw SourceFetchException("request canceled in source sandbox")
            val remainingMs = (deadlineNanos - System.nanoTime()) / 1_000_000L
            if (remainingMs <= 0L) throw SourceFetchException("request timeout in source sandbox")
            val target = validateTarget(currentUrl)
            val builder = Request.Builder().url(target)
            headers.forEach { (name, value) -> builder.header(name, value) }
            val requestBody = buildRequestBody(method, body)
            val call =
                try {
                    client.newCall(builder.method(method, requestBody).build())
                } catch (e: IllegalArgumentException) {
                    throw SourceFetchException(e.message?.take(160) ?: "invalid request in source sandbox")
                }
            handle.bind { runCatching { call.cancel() } }
            runCatching { call.timeout().timeout(remainingMs, TimeUnit.MILLISECONDS) }
            val response =
                try {
                    awaitCall(call)
                } catch (e: IOException) {
                    if (handle.isCancelled) throw SourceFetchException("request canceled in source sandbox")
                    throw SourceFetchException(sanitizeIOException(e, currentUrl))
                }
            try {
                val location = response.header("Location")
                if (response.code in 300..399 && location != null) {
                    if (redirectMode == "error") {
                        throw SourceFetchException("redirect blocked in source sandbox")
                    }
                    if (redirectMode == "follow") {
                        if (hop >= MAX_REDIRECTS) {
                            throw SourceFetchException("too many redirects in source sandbox")
                        }
                        val next =
                            target.resolve(location)
                                ?: throw SourceFetchException("invalid redirect in source sandbox")
                        if (next.scheme != "https") {
                            throw SourceFetchException("only https URLs are allowed in source sandbox")
                        }
                        if (next.scheme != target.scheme || next.host != target.host || next.port != target.port) {
                            headers.remove("authorization")
                            headers.remove("cookie")
                        }
                        headers.remove("host")
                        if (response.code == 303 ||
                            ((response.code == 301 || response.code == 302) && method == "POST")
                        ) {
                            method = "GET"
                            body = null
                        }
                        currentUrl = next.toString()
                        hop++
                        continue
                    }
                }
                val noBody =
                    method == "HEAD" ||
                        response.code == 204 ||
                        response.code == 205 ||
                        response.code == 304
                val bytes = if (noBody) ByteArray(0) else readLimited(response.body)
                val responseHeaders = ArrayList<Pair<String, String>>()
                val names = response.headers.names()
                for (name in names) {
                    val values = response.headers.values(name)
                    for (value in values) responseHeaders.add(name.lowercase() to value)
                }
                return SourceHttpResponse(
                    status = response.code,
                    statusText = response.message,
                    url = response.request.url.toString(),
                    headers = responseHeaders,
                    body = bytes,
                )
            } finally {
                runCatching { response.close() }
            }
        }
    }

    private fun validateTarget(rawUrl: String): HttpUrl {
        val trimmed = rawUrl.trim()
        val colon = trimmed.indexOf(':')
        if (colon > 0) {
            val scheme = trimmed.substring(0, colon).lowercase()
            if (scheme.matches(Regex("^[a-z][a-z0-9+.-]*$")) && scheme != "https") {
                throw SourceFetchException("only https URLs are allowed in source sandbox")
            }
        }
        val url =
            rawUrl.toHttpUrlOrNull()
                ?: throw SourceFetchException("invalid URL in source sandbox")
        if (url.scheme != "https") {
            throw SourceFetchException("only https URLs are allowed in source sandbox")
        }
        val host = SourceFetchPolicy.normalizeHostname(url.host)
        if (SourceFetchPolicy.isBlockedHostname(host)) {
            throw SourceFetchException("blocked private host in source sandbox: $host")
        }
        if (SourceFetchPolicy.isIpLiteral(host) && SourceFetchPolicy.isBlockedAddress(host)) {
            throw SourceFetchException("blocked private address in source sandbox: $host")
        }
        return url
    }

    private fun buildRequestBody(
        method: String,
        body: ByteArray?,
    ) = when {
        method == "GET" || method == "HEAD" -> null

        body != null -> body.toRequestBody(null)

        // OkHttp 要求可能带请求体的方法必须传 RequestBody（即使长度为 0）。
        method in METHODS_REQUIRING_BODY -> ByteArray(0).toRequestBody(null)

        else -> null
    }

    private suspend fun awaitCall(call: Call): Response =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        if (continuation.isActive) {
                            continuation.resume(response)
                        } else {
                            runCatching { response.close() }
                        }
                    }
                },
            )
        }

    private fun readLimited(body: ResponseBody?): ByteArray {
        if (body == null) return ByteArray(0)
        val declared = body.contentLength()
        if (declared > MAX_RESPONSE_BYTES) {
            throw SourceFetchException("response too large in source sandbox")
        }
        val initial = if (declared in 1..MAX_RESPONSE_BYTES) declared.toInt() else 8192
        val out = ByteArrayOutputStream(initial)
        val buffer = ByteArray(8192)
        val source = body.source()
        var total = 0L
        while (true) {
            val read = source.read(buffer)
            if (read == -1) break
            total += read
            if (total > MAX_RESPONSE_BYTES) {
                throw SourceFetchException("response too large in source sandbox")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun sanitizeIOException(
        error: IOException,
        target: String,
    ): String {
        val raw =
            error.message
                ?.lineSequence()
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
        val host =
            runCatching {
                target.toHttpUrlOrNull()?.host
            }.getOrNull().orEmpty()
        return when {
            raw.contains("blocked private", ignoreCase = true) ||
                raw.contains("DNS lookup failed", ignoreCase = true) -> raw.take(200)

            error is UnknownHostException -> "DNS lookup failed in source sandbox: ${host.ifBlank { "unknown" }}"

            raw.contains("timeout", ignoreCase = true) -> "request timeout in source sandbox"

            raw.isBlank() -> "network error in source sandbox: ${error.javaClass.simpleName}"

            else -> raw.take(200)
        }
    }

    internal companion object {
        const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024L
        const val MAX_REDIRECTS = 5
        private val METHODS_REQUIRING_BODY = setOf("POST", "PUT", "PATCH", "PROPPATCH", "REPORT")

        private fun defaultClient(): OkHttpClient =
            OkHttpClient
                .Builder()
                .dns(SafeDns)
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .callTimeout(20, TimeUnit.SECONDS)
                .build()

        val shared: SecureSourceFetch by lazy { SecureSourceFetch() }
    }
}

/** 解析结果全部校验为公网地址；OkHttp 直接连接到这里返回的地址，避免二次解析被重绑定。 */
internal object SafeDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val host = SourceFetchPolicy.normalizeHostname(hostname)
        if (SourceFetchPolicy.isBlockedHostname(host)) {
            throw UnknownHostException("blocked private host in source sandbox: $host")
        }
        if (SourceFetchPolicy.isIpLiteral(host)) {
            if (SourceFetchPolicy.isBlockedAddress(host)) {
                throw UnknownHostException("blocked private address in source sandbox: $host")
            }
            return try {
                listOf(InetAddress.getByName(host))
            } catch (e: UnknownHostException) {
                throw UnknownHostException("DNS lookup failed in source sandbox: $host")
            }
        }
        val resolved =
            try {
                Dns.SYSTEM.lookup(host)
            } catch (e: UnknownHostException) {
                throw UnknownHostException("DNS lookup failed in source sandbox: $host")
            }
        if (resolved.isEmpty()) throw UnknownHostException("DNS lookup failed in source sandbox: $host")
        for (address in resolved) {
            val ip = address.hostAddress?.substringBefore('%') ?: continue
            if (SourceFetchPolicy.isBlockedAddress(ip)) {
                throw UnknownHostException("blocked private address in source sandbox: $host")
            }
        }
        return resolved
    }
}
