package com.kyant.backdrop.catalog

import android.util.Log
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import com.dokar.quickjs.binding.asyncFunction
import com.dokar.quickjs.binding.function
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

internal data class QuickJsSandboxConfig(
    val timeoutMs: Long = 4_200L,
    val evalTimeoutMs: Long = 4_000L,
    val fetchTimeoutMs: Long = 4_000L,
    val memoryLimitBytes: Long = 64L * 1024 * 1024,
    val maxStackBytes: Long = 1L * 1024 * 1024,
)

/**
 * 用户音源脚本的 QuickJS 沙箱执行器。
 *
 * 与旧 Node `vm` 方案的区别：
 * - 每个脚本一次解析使用独立 QuickJS 运行时，只暴露 LX 协议与受限 Web API；
 * - 不注入 `process` / `fs` / `child_process` / 环境变量，`require` 只允许 crypto/buffer/url；
 * - 内存上限 64MB、JS 求值超时中断，宿主侧另有总预算兜底；
 * - 网络出口只有 Kotlin 的 [SecureSourceFetch]，继承原 Node 侧 HTTPS + 阻断内网 + 响应限长策略。
 */
internal object QuickJsSourceResolver {
    private const val TAG = "QuickJsSource"
    private const val BOOTSTRAP_RESOURCE = "com/asmusic/source/quickjs_source_bootstrap.js"
    private const val MAX_LOG_LINES = 200
    private const val MAX_PENDING_CANCEL_IDS = 1024
    private const val MAX_REQUEST_BODY_BYTES = 2 * 1024 * 1024
    private const val MAX_REQUEST_BODY_B64_CHARS = 3 * 1024 * 1024
    private const val MAX_HEADER_COUNT = 64
    private const val MAX_HEADER_VALUE_CHARS = 8192
    private const val MAX_URL_CHARS = 8192

    private val bootstrapText: String by lazy { loadBootstrap() }
    private val secureRandom: SecureRandom by lazy { SecureRandom() }
    private val safeIdPattern = Regex("[^A-Za-z0-9_-]")

    /** 供自检页展示的最近一次 QuickJS 解析结果摘要（不含 URL / 脚本内容）。 */
    @Volatile var lastRunSummary: String? = null
        private set

    suspend fun resolve(
        sources: List<Pair<String, String>>,
        songJson: String,
        quality: String,
        fetcher: SourceHttpFetcher = SecureSourceFetch.shared,
        config: QuickJsSandboxConfig = QuickJsSandboxConfig(),
    ): List<NodeScriptResult>? {
        if (sources.isEmpty()) return emptyList()
        val bootstrap = bootstrapText
        return try {
            coroutineScope {
                sources
                    .map { (id, content) ->
                        async(Dispatchers.IO) {
                            resolveOne(bootstrap, id, content, songJson, quality, fetcher, config)
                        }
                    }.awaitAll()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "sandbox failure: ${e.javaClass.simpleName}")
            null
        }
    }

    private suspend fun resolveOne(
        bootstrap: String,
        rawId: String,
        scriptContent: String,
        songJson: String,
        quality: String,
        fetcher: SourceHttpFetcher,
        config: QuickJsSandboxConfig,
    ): NodeScriptResult {
        val started = System.currentTimeMillis()
        val safeId = rawId.replace(safeIdPattern, "_").take(40).ifBlank { "source" }
        val timerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val activeTimers = ConcurrentHashMap<Long, CompletableDeferred<Boolean>>()
        val canceledTimerIds = Collections.newSetFromMap(ConcurrentHashMap<Long, Boolean>())
        val activeFetches = ConcurrentHashMap<Long, SourceFetchHandle>()
        val canceledFetchIds: MutableSet<Long> = Collections.newSetFromMap(ConcurrentHashMap<Long, Boolean>())
        val limiter = NodeLogLimiter(maxLinesPerWindow = 20, windowMs = 1000L, maxLineChars = 512)
        val logLines = AtomicInteger(0)
        var quickJs: QuickJs? = null

        fun logResult(result: NodeScriptResult): NodeScriptResult {
            if (result.url != null) {
                lastRunSummary = "QuickJS 已返回地址 · ${result.latencyMs}ms"
                Log.i(TAG, "[src:$safeId] resolved in ${result.latencyMs}ms")
            } else {
                val reason = SecretRedactor.redact(result.error ?: "unknown").take(160)
                lastRunSummary = "QuickJS 未取到地址：${reason.take(60)}"
                Log.w(TAG, "[src:$safeId] failed: $reason")
            }
            return result
        }

        try {
            val result =
                withTimeoutOrNull(config.timeoutMs.coerceAtLeast(100L)) {
                    val js = QuickJs.create(Dispatchers.IO)
                    quickJs = js
                    js.memoryLimit = config.memoryLimitBytes
                    js.maxStackSize = config.maxStackBytes
                    js.evaluationTimeoutMillis =
                        config.evalTimeoutMs.coerceIn(50L, config.timeoutMs.coerceAtLeast(100L))

                    js.function<String>("__asmusicLog") { args ->
                        val text = args.firstOrNull() as? String ?: ""
                        if (logLines.getAndIncrement() < MAX_LOG_LINES) {
                            val nowMs = System.nanoTime() / 1_000_000L
                            limiter.accept(text, nowMs).forEach { line ->
                                Log.i(TAG, "[src:$safeId] ${SecretRedactor.redact(line)}")
                            }
                        }
                        ""
                    }
                    js.function<String>("__asmusicCrypto") { args ->
                        val op = args.getOrNull(0) as? String ?: ""
                        val payload = args.getOrNull(1) as? String ?: "{}"
                        handleCrypto(op, payload)
                    }
                    js.function<String>("__asmusicResolveUrl") { args ->
                        val input = args.getOrNull(0) as? String ?: ""
                        val base = args.getOrNull(1) as? String
                        handleResolveUrl(input, base)
                    }
                    js.function<Boolean>("__asmusicCancelDelay") { args ->
                        val id = (args.firstOrNull() as? Number)?.toLong() ?: 0L
                        val deferred = activeTimers.remove(id)
                        if (deferred != null) {
                            deferred.complete(false)
                            true
                        } else {
                            if (canceledTimerIds.size < MAX_PENDING_CANCEL_IDS) canceledTimerIds.add(id)
                            false
                        }
                    }
                    js.function<Boolean>("__asmusicAbortFetch") { args ->
                        val id = (args.firstOrNull() as? Number)?.toLong() ?: 0L
                        val handle = activeFetches.remove(id)
                        if (handle != null) {
                            handle.cancel()
                            true
                        } else {
                            if (canceledFetchIds.size < MAX_PENDING_CANCEL_IDS) canceledFetchIds.add(id)
                            false
                        }
                    }
                    js.asyncFunction<Boolean>("__asmusicDelay") { args ->
                        val id = (args.getOrNull(0) as? Number)?.toLong() ?: 0L
                        if (canceledTimerIds.remove(id)) return@asyncFunction false
                        val rawMs = (args.getOrNull(1) as? Number)?.toDouble() ?: 0.0
                        val ms = if (rawMs.isFinite()) rawMs.toLong().coerceIn(0L, 60_000L) else 0L
                        if (ms <= 0L) return@asyncFunction true
                        val deferred = CompletableDeferred<Boolean>()
                        activeTimers[id] = deferred
                        if (canceledTimerIds.remove(id)) {
                            activeTimers.remove(id)
                            return@asyncFunction false
                        }
                        val timerJob =
                            timerScope.launch {
                                try {
                                    delay(ms)
                                    deferred.complete(true)
                                } catch (e: CancellationException) {
                                    deferred.complete(false)
                                    throw e
                                }
                            }
                        try {
                            deferred.await()
                        } finally {
                            timerJob.cancel()
                            activeTimers.remove(id)
                        }
                    }
                    js.asyncFunction<String>("__asmusicFetch") { args ->
                        val id = (args.getOrNull(0) as? Number)?.toLong() ?: 0L
                        val requestJson = args.getOrNull(1) as? String
                        if (canceledFetchIds.remove(id)) return@asyncFunction canceledFetchJson()
                        if (requestJson == null) return@asyncFunction fetchErrorJson("invalid fetch request in source sandbox")
                        handleFetch(id, requestJson, fetcher, config, activeFetches, canceledFetchIds)
                    }

                    js.evaluate<Any?>(bootstrap, "asmusic-bootstrap.js", false)
                    // LX 协议要求脚本在初始化阶段即可读取 lx.currentScriptInfo（包括原始脚本内容）。
                    js.evaluate<Any?>(scriptInfoAssignment(scriptContent), "asmusic-script-info.js", false)
                    try {
                        js.evaluate<Any?>(scriptContent, "$safeId.js", false)
                    } catch (e: QuickJsException) {
                        return@withTimeoutOrNull logResult(
                            NodeScriptResult(
                                rawId,
                                null,
                                formatQuickJsError(e),
                                elapsedSince(started),
                            ),
                        )
                    }
                    val runnerCode =
                        "await __asmusicRunSource(${JSONObject.quote(rawId)}, " +
                            "${JSONObject.quote(songJson)}, ${JSONObject.quote(quality)})"
                    val output = js.evaluate<String?>(runnerCode, "asmusic-run.js", false)
                    logResult(normalizeResult(rawId, output, started))
                }
            if (result != null) return result
            return logResult(NodeScriptResult(rawId, null, "script timeout", elapsedSince(started)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: QuickJsException) {
            return logResult(NodeScriptResult(rawId, null, formatQuickJsError(e), elapsedSince(started)))
        } catch (e: Exception) {
            return logResult(NodeScriptResult(rawId, null, "source error: ${e.javaClass.simpleName}", elapsedSince(started)))
        } finally {
            timerScope.cancel()
            activeTimers.values.forEach { it.complete(false) }
            activeTimers.clear()
            activeFetches.values.forEach { it.cancel() }
            activeFetches.clear()
            runCatching { quickJs?.close() }
        }
    }

    private suspend fun handleFetch(
        requestId: Long,
        requestJson: String,
        fetcher: SourceHttpFetcher,
        config: QuickJsSandboxConfig,
        activeFetches: ConcurrentHashMap<Long, SourceFetchHandle>,
        canceledFetchIds: MutableSet<Long>,
    ): String {
        val request =
            try {
                parseFetchRequest(requestJson)
            } catch (e: SourceFetchException) {
                return fetchErrorJson(e.message ?: "invalid fetch request in source sandbox")
            } catch (_: Exception) {
                return fetchErrorJson("invalid fetch request in source sandbox")
            }
        val handle = SourceFetchHandle()
        activeFetches[requestId] = handle
        if (canceledFetchIds.remove(requestId)) {
            handle.cancel()
            activeFetches.remove(requestId)
            return canceledFetchJson()
        }
        return try {
            val response = fetcher.fetch(request, handle, config.fetchTimeoutMs.coerceAtLeast(1L))
            encodeFetchResponse(response)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SourceFetchException) {
            if (handle.isCancelled) canceledFetchJson() else fetchErrorJson(e.message ?: "fetch failed in source sandbox")
        } catch (e: Exception) {
            if (handle.isCancelled) {
                canceledFetchJson()
            } else {
                fetchErrorJson("network error in source sandbox: ${e.javaClass.simpleName}: ${e.message?.take(120)}")
            }
        } finally {
            if (activeFetches[requestId] === handle) activeFetches.remove(requestId)
        }
    }

    private fun parseFetchRequest(requestJson: String): SourceHttpRequest {
        val json = JSONObject(requestJson)
        val url = json.optString("url").trim()
        if (url.isEmpty() || url.length > MAX_URL_CHARS) {
            throw SourceFetchException("invalid URL in source sandbox")
        }
        val method = json.optString("method", "GET").uppercase().ifBlank { "GET" }
        if (!SourceFetchPolicy.isValidMethod(method)) {
            throw SourceFetchException("invalid HTTP method in source sandbox")
        }
        val headers = ArrayList<Pair<String, String>>()
        val headerArray = json.optJSONArray("headers")
        if (headerArray != null) {
            if (headerArray.length() > MAX_HEADER_COUNT) {
                throw SourceFetchException("too many headers in source sandbox")
            }
            for (i in 0 until headerArray.length()) {
                val pair = headerArray.optJSONArray(i) ?: continue
                val name = pair.optString(0)
                val value = pair.optString(1)
                if (!SourceFetchPolicy.isValidHeaderName(name)) {
                    throw SourceFetchException("invalid request header in source sandbox")
                }
                if (value.length > MAX_HEADER_VALUE_CHARS) {
                    throw SourceFetchException("request header too large in source sandbox")
                }
                headers.add(name to value)
            }
        }
        var body: ByteArray? = null
        if (json.optBoolean("hasBody", false)) {
            val encoded = json.optString("bodyBase64", "")
            if (encoded.length > MAX_REQUEST_BODY_B64_CHARS) {
                throw SourceFetchException("request body too large in source sandbox")
            }
            body = decodeBase64(encoded, "request body")
            if (body.size > MAX_REQUEST_BODY_BYTES) {
                throw SourceFetchException("request body too large in source sandbox")
            }
        }
        val redirect = json.optString("redirect", "follow").lowercase().ifBlank { "follow" }
        if (redirect !in setOf("follow", "error", "manual")) {
            throw SourceFetchException("invalid redirect mode in source sandbox")
        }
        return SourceHttpRequest(url, method, headers, body, redirect)
    }

    private fun encodeFetchResponse(response: SourceHttpResponse): String {
        val headers = JSONArray()
        for ((name, value) in response.headers) {
            headers.put(JSONArray().put(name).put(value))
        }
        return JSONObject()
            .put("ok", true)
            .put("status", response.status)
            .put("statusText", response.statusText)
            .put("url", response.url)
            .put("headers", headers)
            .put("bodyBase64", encodeBase64(response.body))
            .toString()
    }

    private fun normalizeResult(
        rawId: String,
        output: String?,
        started: Long,
    ): NodeScriptResult {
        if (output.isNullOrBlank()) {
            return NodeScriptResult(rawId, null, "empty resolve result", elapsedSince(started))
        }
        val json =
            try {
                JSONObject(output)
            } catch (_: Exception) {
                return NodeScriptResult(rawId, null, "invalid resolve result", elapsedSince(started))
            }
        val url =
            if (json.has("url") && !json.isNull("url")) {
                json.optString("url").takeIf { it.isNotBlank() }
            } else {
                null
            }
        val error =
            if (url != null) {
                null
            } else {
                val rawError =
                    if (json.has("error") && !json.isNull("error")) json.optString("error") else ""
                rawError.takeIf { it.isNotBlank() } ?: "empty resolve result"
            }
        val latency =
            if (json.has("latencyMs")) {
                json.optLong("latencyMs", elapsedSince(started)).coerceAtLeast(0L)
            } else {
                elapsedSince(started)
            }
        return NodeScriptResult(rawId, url, error, latency)
    }

    private fun handleCrypto(
        op: String,
        payloadRaw: String,
    ): String =
        try {
            val payload = JSONObject(payloadRaw)
            when (op) {
                "digest" -> {
                    val algorithm = digestJcaName(payload.optString("algo"))
                    val data = decodeBase64(payload.optString("data"), "crypto data")
                    val digest = MessageDigest.getInstance(algorithm).digest(data)
                    cryptoOk(encodeBase64(digest))
                }

                "hmac" -> {
                    val algorithm = hmacJcaName(payload.optString("algo"))
                    val key = decodeBase64(payload.optString("key"), "crypto key")
                    if (key.isEmpty()) throw IllegalArgumentException("Zero-length key is not allowed")
                    val data = decodeBase64(payload.optString("data"), "crypto data")
                    val mac = Mac.getInstance(algorithm)
                    mac.init(SecretKeySpec(key, algorithm))
                    cryptoOk(encodeBase64(mac.doFinal(data)))
                }

                "random" -> {
                    val size = payload.optInt("size", -1)
                    if (size !in 0..65536) throw IllegalArgumentException("Invalid random byte size")
                    val bytes = ByteArray(size)
                    secureRandom.nextBytes(bytes)
                    cryptoOk(encodeBase64(bytes))
                }

                "uuid" -> {
                    val uuid = UUID.randomUUID().toString().toByteArray(Charsets.UTF_8)
                    cryptoOk(encodeBase64(uuid))
                }

                "aesEncrypt" -> {
                    val data = decodeBase64(payload.optString("data"), "crypto data")
                    val key = decodeBase64(payload.optString("key"), "crypto key")
                    val iv = decodeBase64(payload.optString("iv"), "crypto iv")
                    val mode = payload.optString("mode", "aes-128-ecb").lowercase()
                    val isCbc = mode.contains("cbc")
                    val transformation = if (isCbc) "AES/CBC/PKCS5Padding" else "AES/ECB/PKCS5Padding"
                    val cipher = Cipher.getInstance(transformation)
                    val keySpec = SecretKeySpec(key, "AES")
                    if (isCbc) {
                        cipher.init(Cipher.ENCRYPT_MODE, keySpec, IvParameterSpec(iv.copyOf(16)))
                    } else {
                        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
                    }
                    cryptoOk(encodeBase64(cipher.doFinal(data)))
                }

                "rsaEncrypt" -> {
                    val data = decodeBase64(payload.optString("data"), "crypto data")
                    val keyText = payload.optString("key")
                    val pem =
                        keyText
                            .replace("-----BEGIN PUBLIC KEY-----", "")
                            .replace("-----END PUBLIC KEY-----", "")
                            .replace("-----BEGIN RSA PUBLIC KEY-----", "")
                            .replace("-----END RSA PUBLIC KEY-----", "")
                            .replace(Regex("\\s+"), "")
                    val keyBytes = Base64.getDecoder().decode(pem)
                    val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
                    val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
                    cipher.init(Cipher.ENCRYPT_MODE, publicKey)
                    cryptoOk(encodeBase64(cipher.doFinal(data)))
                }

                "inflate", "deflate" -> {
                    val data = decodeBase64(payload.optString("data"), "crypto data")
                    cryptoOk(encodeBase64(zlibTransform("inflate" == op, data)))
                }

                else -> {
                    throw IllegalArgumentException("unsupported crypto operation: $op")
                }
            }
        } catch (e: Exception) {
            cryptoError(e.message?.take(160) ?: "crypto operation failed")
        }

    private fun handleResolveUrl(
        input: String,
        base: String?,
    ): String {
        val out = JSONObject()
        return try {
            if (input.length > MAX_URL_CHARS || (base?.length ?: 0) > MAX_URL_CHARS) {
                out.put("ok", false).put("error", "URL too long").toString()
            } else {
                val href = resolveUrlHref(input, base)
                if (href != null) {
                    out.put("ok", true).put("href", href).toString()
                } else {
                    out.put("ok", false).put("error", "invalid URL").toString()
                }
            }
        } catch (e: Exception) {
            out.put("ok", false).put("error", e.message?.take(120) ?: "invalid URL").toString()
        }
    }

    private fun resolveUrlHref(
        input: String,
        base: String?,
    ): String? {
        if (input.isEmpty()) return null
        val baseUrl = base?.takeIf { it.isNotBlank() }?.toHttpUrlOrNull()
        if (baseUrl != null) {
            val resolved = baseUrl.resolve(input)
            if (resolved != null) return resolved.toString()
        }
        val direct = input.toHttpUrlOrNull()
        if (direct != null) return direct.toString()
        if (!base.isNullOrBlank()) {
            val viaUri =
                runCatching {
                    val baseUri = URI(base)
                    if (baseUri.isAbsolute) baseUri.resolve(input).takeIf { it.isAbsolute }?.toString() else null
                }.getOrNull()
            if (!viaUri.isNullOrBlank()) return viaUri
        }
        return runCatching {
            val uri = URI(input)
            if (uri.isAbsolute) uri.toString() else null
        }.getOrNull()
    }

    private fun digestJcaName(raw: String): String {
        val normalized =
            raw
                .trim()
                .lowercase()
                .replace("-", "")
                .replace("_", "")
        return when (normalized) {
            "md5" -> "MD5"
            "sha1" -> "SHA-1"
            "sha224" -> "SHA-224"
            "sha256" -> "SHA-256"
            "sha384" -> "SHA-384"
            "sha512" -> "SHA-512"
            "sha3256" -> "SHA3-256"
            "sha3384" -> "SHA3-384"
            "sha3512" -> "SHA3-512"
            else -> throw IllegalArgumentException("Digest method not supported: $raw")
        }
    }

    private fun hmacJcaName(raw: String): String {
        val digest = digestJcaName(raw)
        return "Hmac" + digest.replace("-", "")
    }

    private fun cryptoOk(dataBase64: String): String = JSONObject().put("ok", true).put("data", dataBase64).toString()

    private fun cryptoError(message: String): String = JSONObject().put("ok", false).put("error", message).toString()

    private fun fetchErrorJson(message: String): String = JSONObject().put("ok", false).put("error", message).toString()

    private fun canceledFetchJson(): String =
        JSONObject()
            .put("ok", false)
            .put("canceled", true)
            .put("error", "request canceled in source sandbox")
            .toString()

    private fun encodeBase64(bytes: ByteArray): String = bytes.toByteString().base64()

    private fun decodeBase64(
        text: String,
        label: String,
    ): ByteArray =
        text.decodeBase64()?.toByteArray()
            ?: throw SourceFetchException("invalid $label in source sandbox")

    private fun zlibTransform(
        inflate: Boolean,
        input: ByteArray,
    ): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        if (inflate) {
            val inflater = Inflater()
            try {
                inflater.setInput(input)
                while (!inflater.finished()) {
                    val count = inflater.inflate(buffer)
                    if (count > 0) {
                        output.write(buffer, 0, count)
                    } else {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    }
                }
            } finally {
                inflater.end()
            }
        } else {
            val deflater = Deflater()
            try {
                deflater.setInput(input)
                deflater.finish()
                while (!deflater.finished()) {
                    val count = deflater.deflate(buffer)
                    if (count > 0) output.write(buffer, 0, count) else break
                }
            } finally {
                deflater.end()
            }
        }
        return output.toByteArray()
    }

    private fun scriptInfoAssignment(scriptContent: String): String {
        val header = scriptContent.take(8 * 1024)

        fun field(name: String): String =
            Regex("@$name\\s+([^\\r\\n*]+)")
                .find(header)
                ?.groupValues
                ?.getOrNull(1)
                ?.trim()
                .orEmpty()
        val info =
            JSONObject()
                .put("name", field("name"))
                .put("description", field("description"))
                .put("version", field("version"))
                .put("author", field("author"))
                .put("homepage", field("homepage"))
                .put("rawScript", scriptContent)
        return "globalThis.lx && (globalThis.lx.currentScriptInfo = $info); 0"
    }

    private fun formatQuickJsError(error: QuickJsException): String {
        if (error is QuickJsInterruptedException) return "script timeout"
        val raw =
            (error.message ?: error.javaClass.simpleName)
                .lineSequence()
                .firstOrNull()
                ?.trim()
                .orEmpty()
        val lower = raw.lowercase()
        return when {
            "out of memory" in lower || "memory limit" in lower || "allocation failed" in lower -> {
                "script memory limit exceeded"
            }

            "interrupted" in lower || "timeout" in lower || "timed out" in lower -> {
                "script timeout"
            }

            else -> {
                raw.take(240).ifBlank { "script error" }
            }
        }
    }

    private fun elapsedSince(started: Long): Long = (System.currentTimeMillis() - started).coerceAtLeast(0L)

    private fun loadBootstrap(): String {
        val stream =
            QuickJsSourceResolver::class.java.classLoader
                ?.getResourceAsStream(BOOTSTRAP_RESOURCE)
                ?: throw IllegalStateException("QuickJS bootstrap resource missing")
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
}
