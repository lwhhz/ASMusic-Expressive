package com.kyant.backdrop.catalog

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * 取流候选的可用性探测（从 [MusicBridgeImpl.probeCode] / [MusicBridgeImpl.probeUrl] /
 * [MusicBridgeImpl.probeFirstPlayable] 抽出）：
 * - [probeCode]：发一次 `Range: bytes=0-0` 的 GET（或 HEAD），返回状态码，失败 / 取消返回 null；
 * - [isPlayable]：2xx/3xx 算可用；416 时退回 HEAD 再探一次（规则见 [StreamCandidatePolicy]）；
 * - [firstPlayable]：多候选并发探测，最先成功者胜出，总等待不超过预算；空列表返回 null。
 */
internal class StreamProber(
    private val http: OkHttpClient,
    private val defaultBudgetMs: Long = DEFAULT_PROBE_BUDGET_MS,
) {
    suspend fun probeCode(
        url: String,
        range: Boolean,
        head: Boolean,
    ): Int? {
        val request =
            runCatching {
                val builder =
                    Request
                        .Builder()
                        .url(url)
                        .header("User-Agent", "Mozilla/5.0")
                if (range) builder.header("Range", "bytes=0-0")
                if (head) builder.head() else builder.get()
                builder.build()
            }.getOrNull() ?: return null
        return suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        if (continuation.isActive) continuation.resume(null)
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        val code = response.use { it.code }
                        if (continuation.isActive) continuation.resume(code)
                    }
                },
            )
        }
    }

    /** Cheap liveness probe: any 2xx/3xx response counts; 416 falls back to HEAD. */
    suspend fun isPlayable(url: String): Boolean {
        val first = probeCode(url, range = true, head = false)
        if (StreamCandidatePolicy.isAcceptableProbeCode(first)) return true
        if (!StreamCandidatePolicy.shouldRetryWithHead(first)) return false
        val head = probeCode(url, range = false, head = true)
        return StreamCandidatePolicy.isAcceptableProbeCode(head)
    }

    suspend fun firstPlayable(
        candidates: List<String>,
        budgetMs: Long = defaultBudgetMs,
    ): String? =
        coroutineScope {
            if (candidates.isEmpty()) return@coroutineScope null
            if (candidates.size == 1) {
                return@coroutineScope withTimeoutOrNull(budgetMs) {
                    candidates.first().takeIf { isPlayable(it) }
                }
            }
            val winner = CompletableDeferred<String?>()
            val remaining = AtomicInteger(candidates.size)
            val jobs =
                candidates.map { candidate ->
                    launch {
                        val ok = isPlayable(candidate)
                        if (ok) {
                            winner.complete(candidate)
                        } else if (remaining.decrementAndGet() == 0) {
                            winner.complete(null)
                        }
                    }
                }
            val result = withTimeoutOrNull(budgetMs) { winner.await() }
            jobs.forEach { it.cancel() }
            result
        }

    companion object {
        const val DEFAULT_PROBE_BUDGET_MS = 5_000L
    }
}
