package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 取流编排（从 [MusicBridgeImpl.resolveStream] 抽出）：
 * 1. 本地歌曲不走脚本解析，直接返回 null；
 * 2. 先查 10 分钟有效的脚本 URL 缓存，命中且探测可用就直接复用；
 * 3. 否则在总预算内并行：网易云歌曲按策略并行请求官方取流（有启用脚本时先让脚本跑一段宽限期），
 *    同时让脚本音源解析候选（受音源解析预算限制）并并发探测，先可用者胜出；
 * 4. 脚本没有可用候选时才采用官方结果（还需探测可用）；成功结果写回缓存。
 */
internal class StreamResolver(
    private val scope: CoroutineScope,
    private val cachedUrl: (String) -> Pair<String, Long>?,
    private val putCachedUrl: (String, Pair<String, Long>) -> Unit,
    private val isPlayable: suspend (String) -> Boolean,
    private val hasEnabledScripts: () -> Boolean,
    private val candidatesFor: suspend (songJson: String, quality: String) -> List<String>,
    private val firstPlayable: suspend (candidates: List<String>, budgetMs: Long) -> String?,
    private val officialUrl: suspend (song: Song, quality: String) -> ResolvedStream?,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun resolve(
        song: Song,
        requestedQuality: String,
    ): ResolvedStream? {
        // 本地歌曲不需要脚本解析；查询 JSON 的字段与各平台 ID 回落都在 StreamCandidatePolicy 里。
        val json = StreamCandidatePolicy.songQuery(song) ?: return null
        val scriptQuality = requestedQuality
        val cacheKey = "${song.id}:$scriptQuality"
        val cached = cachedUrl(cacheKey)?.takeIf { now() - it.second < CACHE_TTL_MS }
        if (cached != null && isPlayable(cached.first)) {
            return ResolvedStream(cached.first, scriptQuality)
        }
        val resolved =
            withTimeoutOrNull<Pair<String, String?>?>(OfficialStreamPolicy.STREAM_TOTAL_BUDGET_MS) {
                val hasScripts = hasEnabledScripts()
                val official =
                    if (OfficialStreamPolicy.shouldFallbackToOfficial(song.platform)) {
                        scope.async(Dispatchers.IO) {
                            if (hasScripts) delay(OfficialStreamPolicy.OFFICIAL_GRACE_MS)
                            try {
                                officialUrl(song, scriptQuality)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        }
                    } else {
                        null
                    }
                try {
                    val candidates =
                        withContext(Dispatchers.IO) {
                            withTimeoutOrNull(OfficialStreamPolicy.NODE_RESOLVE_BUDGET_MS) {
                                runCatching { candidatesFor(json, scriptQuality) }
                                    .getOrDefault(emptyList())
                            } ?: emptyList()
                        }
                    // Sources often return a syntactically valid but dead URL (404/403). Probe
                    // candidates concurrently so one slow/dead candidate cannot serialize the
                    // whole wait; pick the first successful probe within a total budget.
                    val best = firstPlayable(candidates, OfficialStreamPolicy.JS_PROBE_BUDGET_MS)
                    if (best != null) {
                        Pair<String, String?>(best, null)
                    } else {
                        // JS sources are absent, timed out, returned nothing or all died.
                        // Netease songs fall back to the official endpoint; other platforms
                        // still require a working JS source.
                        val stream = official?.await()
                        val officialLink = stream?.url?.takeIf { it.isNotBlank() }
                        if (stream != null && officialLink != null && isPlayable(officialLink)) {
                            Pair<String, String?>(officialLink, stream.effectiveLevel.ifBlank { scriptQuality })
                        } else {
                            null
                        }
                    }
                } finally {
                    official?.cancel()
                }
            }
        if (resolved != null) {
            putCachedUrl(cacheKey, resolved.first to now())
            return ResolvedStream(resolved.first, resolved.second ?: scriptQuality)
        }
        return null
    }

    companion object {
        const val CACHE_TTL_MS = 10 * 60_000L
    }
}
