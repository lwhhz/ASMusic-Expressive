package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 取流 URL 缓存项：除地址外同时保存实际生效档位，缓存命中时不能误报成请求档位。 */
internal data class CachedStream(
    val url: String,
    val effectiveLevel: String,
    val savedAtMs: Long,
)

/**
 * 取流编排（从 [MusicBridgeImpl.resolveStream] 抽出）：
 * 1. 本地歌曲不走取流解析，直接失败；
 * 2. 先查 10 分钟有效的 URL 缓存，命中且探测可用就直接复用（保留实际生效档位）；
 * 3. 网易云：在总预算内并行请求官方取流（有启用脚本时先让脚本跑一段宽限期），
 *    同时让脚本音源解析候选并并发探测，先可用者胜出，脚本失败才采用官方结果；
 * 4. QQ / 酷狗：先走内置 [PlatformStreamResolver]（只向下回退档位、仅 HTTPS），
 *    失败且用户启用了脚本时才让脚本兜底；
 * 5. 成功结果按 歌曲 + 请求档位 + 有效期 写回缓存；失败携带具体原因返回。
 */
internal class StreamResolver(
    private val scope: CoroutineScope,
    private val cachedUrl: (String) -> CachedStream?,
    private val putCachedUrl: (String, CachedStream) -> Unit,
    private val isPlayable: suspend (String) -> Boolean,
    private val hasEnabledScripts: () -> Boolean,
    private val candidatesFor: suspend (songJson: String, quality: String) -> List<String>,
    private val firstPlayable: suspend (candidates: List<String>, budgetMs: Long) -> String?,
    private val officialUrl: suspend (song: Song, quality: String) -> ResolvedStream?,
    private val platformStream: suspend (Song, String) -> StreamOutcome = { _, _ ->
        StreamOutcome.failure(StreamFailureReason.Unavailable)
    },
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun resolve(
        song: Song,
        requestedQuality: String,
    ): ResolvedStream? = resolveOutcome(song, requestedQuality).stream

    suspend fun resolveOutcome(
        song: Song,
        requestedQuality: String,
    ): StreamOutcome {
        // 本地歌曲不需要取流解析；查询 JSON 的字段与各平台 ID 回落都在 StreamCandidatePolicy 里。
        val json =
            StreamCandidatePolicy.songQuery(song)
                ?: return StreamOutcome.failure(StreamFailureReason.Unavailable)
        val cacheKey = "${song.id}:$requestedQuality"
        val cached = cachedUrl(cacheKey)?.takeIf { now() - it.savedAtMs < CACHE_TTL_MS }
        if (cached != null && isPlayable(cached.url)) {
            return StreamOutcome.success(cached.url, cached.effectiveLevel.ifBlank { requestedQuality })
        }
        val outcome =
            withTimeoutOrNull<StreamOutcome>(OfficialStreamPolicy.STREAM_TOTAL_BUDGET_MS) {
                when (song.platform) {
                    MusicPlatform.Netease -> resolveNetease(song, json, requestedQuality)
                    MusicPlatform.QQMusic, MusicPlatform.Kugou -> resolvePlatform(song, json, requestedQuality)
                    else -> StreamOutcome.failure(StreamFailureReason.Unavailable)
                }
            } ?: StreamOutcome.failure(StreamFailureReason.Unavailable)
        val stream = outcome.stream
        if (stream != null) {
            putCachedUrl(
                cacheKey,
                CachedStream(
                    url = stream.url,
                    effectiveLevel = stream.effectiveLevel.ifBlank { requestedQuality },
                    savedAtMs = now(),
                ),
            )
        }
        return outcome
    }

    private suspend fun resolveNetease(
        song: Song,
        json: String,
        requestedQuality: String,
    ): StreamOutcome {
        val hasScripts = hasEnabledScripts()
        val official =
            scope.async(Dispatchers.IO) {
                if (hasScripts) delay(OfficialStreamPolicy.OFFICIAL_GRACE_MS)
                try {
                    officialUrl(song, requestedQuality)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        try {
            val candidates =
                withContext(Dispatchers.IO) {
                    withTimeoutOrNull(OfficialStreamPolicy.NODE_RESOLVE_BUDGET_MS) {
                        runCatching { candidatesFor(json, requestedQuality) }
                            .getOrDefault(emptyList())
                    } ?: emptyList()
                }
            // Sources often return a syntactically valid but dead URL (404/403). Probe
            // candidates concurrently so one slow/dead candidate cannot serialize the
            // whole wait; pick the first successful probe within a total budget.
            val best = firstPlayable(candidates, OfficialStreamPolicy.JS_PROBE_BUDGET_MS)
            if (best != null) {
                return StreamOutcome.success(best, requestedQuality)
            }
            // JS sources are absent, timed out, returned nothing or all died.
            // Netease songs fall back to the official endpoint.
            val stream = official.await()
            val officialLink = stream?.url?.takeIf { it.isNotBlank() }
            if (stream != null && officialLink != null && isPlayable(officialLink)) {
                return StreamOutcome.success(
                    officialLink,
                    stream.effectiveLevel.ifBlank { requestedQuality },
                )
            }
            return StreamOutcome.failure(StreamFailureReason.Unavailable)
        } finally {
            official.cancel()
        }
    }

    /** QQ / 酷狗：内置取流优先；仅当内置失败且用户启用了脚本时才用脚本兜底。 */
    private suspend fun resolvePlatform(
        song: Song,
        json: String,
        requestedQuality: String,
    ): StreamOutcome {
        val platformOutcome =
            try {
                platformStream(song, requestedQuality)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                StreamOutcome.failure(StreamFailureReason.Unavailable)
            }
        if (platformOutcome.stream != null) return platformOutcome
        if (!hasEnabledScripts()) return platformOutcome
        val candidates =
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(OfficialStreamPolicy.NODE_RESOLVE_BUDGET_MS) {
                    runCatching { candidatesFor(json, requestedQuality) }
                        .getOrDefault(emptyList())
                } ?: emptyList()
            }
        val best = firstPlayable(candidates, OfficialStreamPolicy.JS_PROBE_BUDGET_MS)
        return if (best != null) {
            StreamOutcome.success(best, requestedQuality)
        } else {
            platformOutcome
        }
    }

    companion object {
        const val CACHE_TTL_MS = 10 * 60_000L
    }
}
