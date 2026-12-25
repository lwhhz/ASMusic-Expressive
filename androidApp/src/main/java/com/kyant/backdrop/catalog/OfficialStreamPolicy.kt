package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

/**
 * Shared policy for stream resolution priority and Netease official fallback.
 *
 * JS sources stay the first choice for Netease; when they are absent or fail,
 * Netease songs fall back to the official player/url endpoints. QQ / Kugou use
 * built-in platform resolution first and only fall back to JS sources when the
 * user has enabled them; failure copy is reason-aware (see [PlatformStreamPolicy]).
 */
internal object OfficialStreamPolicy {
    /** Total budget for one official stream resolution (all levels + legacy API). */
    const val TOTAL_BUDGET_MS = 5_000L

    /** Stagger between quality-level attempts so the preferred level gets a head start. */
    const val ATTEMPT_STAGGER_MS = 120L

    /** How long JS resolution/probing runs before the official fallback is allowed to win. */
    const val OFFICIAL_GRACE_MS = 500L

    /** Cap for one QuickJS source-resolution batch. */
    const val NODE_RESOLVE_BUDGET_MS = 4_500L

    /** Cap for probing JS candidate URLs before falling back. */
    const val JS_PROBE_BUDGET_MS = 3_500L

    /** End-to-end cap for resolving one playable URL. */
    const val STREAM_TOTAL_BUDGET_MS = 8_000L

    fun levelsFor(level: String): List<String> =
        when (level) {
            "jymaster" -> listOf("jymaster", "sky", "jyeffect", "hires", "lossless", "exhigh", "standard")
            "sky" -> listOf("sky", "jyeffect", "hires", "lossless", "exhigh", "standard")
            "jyeffect" -> listOf("jyeffect", "hires", "lossless", "exhigh", "standard")
            "hires" -> listOf("hires", "jyeffect", "lossless", "exhigh", "standard")
            "lossless" -> listOf("lossless", "hires", "jyeffect", "exhigh", "standard")
            "exhigh" -> listOf("exhigh", "lossless", "standard")
            else -> listOf("standard")
        }.distinct()

    fun shouldFallbackToOfficial(platform: MusicPlatform): Boolean = platform == MusicPlatform.Netease

    /**
     * 官方取流返回的 CDN 地址可能是 http://，而 App 禁止全局明文流量；
     * 网易云媒体 CDN 同时支持 HTTPS，所以统一升级协议，不放开 cleartext 策略。
     */
    fun normalizeOfficialUrl(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true)) {
            "https://" + trimmed.substring("http://".length)
        } else {
            trimmed
        }
    }

    fun failureMessage(
        platform: MusicPlatform,
        reason: StreamFailureReason? = null,
    ): String =
        when (platform) {
            MusicPlatform.Netease -> {
                "无法播放：JS 音源与网易云官方接口均未返回可用地址"
            }

            MusicPlatform.QQMusic, MusicPlatform.Kugou -> {
                PlatformStreamPolicy.failureMessage(platform, reason, switchingQuality = false)
            }

            MusicPlatform.Local -> {
                "无法播放：本地文件不可用"
            }
        }

    fun qualityFailureMessage(
        platform: MusicPlatform,
        reason: StreamFailureReason? = null,
    ): String =
        when (platform) {
            MusicPlatform.Netease -> {
                "无法解析当前音质：JS 音源与网易云官方接口均未返回可用地址"
            }

            MusicPlatform.QQMusic, MusicPlatform.Kugou -> {
                PlatformStreamPolicy.failureMessage(platform, reason, switchingQuality = true)
            }

            MusicPlatform.Local -> {
                "无法解析当前音质：本地文件使用保存时的音质"
            }
        }

    /**
     * Runs all [attempts], starting them one after another with [staggerMs]
     * delay, and returns the first non-null result. All remaining attempts are
     * cancelled as soon as a result arrives or [budgetMs] elapses.
     */
    suspend fun <T : Any> firstSuccess(
        budgetMs: Long,
        staggerMs: Long,
        attempts: List<suspend () -> T?>,
    ): T? =
        coroutineScope {
            if (attempts.isEmpty()) return@coroutineScope null
            val winner = CompletableDeferred<T?>()
            val remaining = AtomicInteger(attempts.size)
            val jobs =
                attempts.mapIndexed { index, attempt ->
                    launch(Dispatchers.IO) {
                        if (index > 0) delay(index * staggerMs)
                        val value =
                            try {
                                attempt()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        if (value != null) {
                            winner.complete(value)
                        } else if (remaining.decrementAndGet() == 0) {
                            winner.complete(null)
                        }
                    }
                }
            val result = withTimeoutOrNull(budgetMs) { winner.await() }
            jobs.forEach { it.cancel() }
            result
        }
}
