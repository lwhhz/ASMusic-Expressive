package com.kyant.backdrop.catalog.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

internal class LyricHttpException(
    message: String,
) : Exception(message)

internal interface LyricHttp {
    suspend fun getText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): String

    suspend fun postJson(
        url: String,
        body: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): String

    companion object {
        const val DEFAULT_TIMEOUT_MS = 2_600L
        const val MAX_RESPONSE_CHARS = 2_000_000
    }
}

/** 轻量 OkHttp 实现：每次调用独立 callTimeout，超时/非 2xx 统一抛 [LyricHttpException] 供熔断统计。 */
internal class OkHttpLyricHttp(
    baseClient: OkHttpClient? = null,
) : LyricHttp {
    private val base =
        baseClient ?: OkHttpClient
            .Builder()
            .connectTimeout(1_200, TimeUnit.MILLISECONDS)
            .readTimeout(2_200, TimeUnit.MILLISECONDS)
            .writeTimeout(1_200, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

    private suspend fun execute(
        request: Request,
        timeoutMs: Long,
    ): String =
        withContext(Dispatchers.IO) {
            val client = base.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw LyricHttpException("HTTP ${response.code}")
                    val text = response.body.string()
                    if (text.length > LyricHttp.MAX_RESPONSE_CHARS) throw LyricHttpException("response too large")
                    text
                }
            } catch (error: LyricHttpException) {
                throw error
            } catch (error: Exception) {
                throw LyricHttpException(error.javaClass.simpleName + ": " + (error.message ?: ""))
            }
        }

    override suspend fun getText(
        url: String,
        headers: Map<String, String>,
        timeoutMs: Long,
    ): String {
        val builder = Request.Builder().url(url).get()
        if ("User-Agent" !in headers) builder.header("User-Agent", "Mozilla/5.0")
        headers.forEach { (key, value) -> builder.header(key, value) }
        return execute(builder.build(), timeoutMs)
    }

    override suspend fun postJson(
        url: String,
        body: String,
        headers: Map<String, String>,
        timeoutMs: Long,
    ): String {
        val builder =
            Request
                .Builder()
                .url(url)
                .post(body.toRequestBody(JSON_MEDIA_TYPE))
        if ("User-Agent" !in headers) builder.header("User-Agent", "Mozilla/5.0")
        headers.forEach { (key, value) -> builder.header(key, value) }
        return execute(builder.build(), timeoutMs)
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

internal fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
