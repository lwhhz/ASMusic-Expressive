package com.kyant.backdrop.catalog.expressive

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 宿主的真实 HTTP 传输：独立 OkHttpClient（无 CookieJar、不自动跟随重定向），
 * 读取响应体时按字节上限流式截断，避免把大文件或无限流读入内存。
 */
internal class OkHttpPlaylistHttpTransport(
    private val client: OkHttpClient = defaultPlaylistHttpClient(),
    private val maxBodyBytes: Int = DEFAULT_MAX_BODY_BYTES,
) : PlaylistHttpTransport {
    override suspend fun execute(request: PlaylistHttpRequest): PlaylistHttpResponse =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().url(request.url)
            request.headers.forEach { (name, value) ->
                if (name.lowercase(Locale.ROOT) !in FORBIDDEN_HEADERS) {
                    builder.header(name, value)
                }
            }
            val method = request.method.uppercase(Locale.ROOT)
            if (method == "GET" || method == "HEAD") {
                builder.method(method, null)
            } else {
                builder.method(method, request.body?.toRequestBody(null) ?: ByteArray(0).toRequestBody(null))
            }
            client.newCall(builder.build()).execute().use { response ->
                val bodyStream = response.body.byteStream()
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val read = bodyStream.read(buffer)
                    if (read < 0) break
                    if (out.size() + read > maxBodyBytes) {
                        throw PlaylistResponseTooLargeException()
                    }
                    out.write(buffer, 0, read)
                }
                PlaylistHttpResponse(
                    status = response.code,
                    body = out.toByteArray().toString(Charsets.UTF_8),
                    headers =
                        response.headers.toMultimap().mapValues { (_, values) ->
                            values.joinToString(", ")
                        },
                )
            }
        }

    internal companion object {
        const val DEFAULT_MAX_BODY_BYTES: Int = 4 * 1024 * 1024
        private val FORBIDDEN_HEADERS = setOf("cookie", "set-cookie", "authorization", "proxy-authorization")

        fun defaultPlaylistHttpClient(): OkHttpClient =
            OkHttpClient
                .Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .cookieJar(CookieJar.NO_COOKIES)
                .retryOnConnectionFailure(false)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .build()
    }
}
