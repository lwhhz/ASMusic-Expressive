package com.kyant.backdrop.catalog.lyrics

import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.MusicLoadError
import com.kyant.backdrop.catalog.appstore.music.MusicLoadErrorKind
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/** 单个在线歌词源的原始返回。lines 尚未经过覆盖率判定；source 用于日志/缓存元数据。 */
internal data class LyricOffer(
    val lines: List<LyricLine>,
    val exact: Boolean,
    val score: Double,
    val source: String,
)

internal interface LyricProvider {
    val id: String

    suspend fun fetch(query: LyricQuery): LyricOffer?
}

internal data class LyricLoad(
    val bundle: LyricBundle?,
    val error: MusicLoadError? = null,
)

/**
 * 统一在线歌词引擎：
 * 1. 已下载歌曲先读持久歌词库；真实逐字直接命中，离线也能用；
 * 2. 普通在线歌曲读 MusicCache 的 lyric3 缓存（真实逐字 7 天内直接命中；行级结果 6 小时内不重复探测）；
 * 3. 网络阶段并发请求多个来源（同平台精确身份 + 跨平台元数据检索 + AMLL TTML），6 秒总预算、
 *    单源短时熔断、同曲并发去重；排序遵循「真实逐字 > 同平台精确身份 > 匹配分」；
 * 4. 行级结果绝不覆盖已有的真实逐字（缓存与持久库都适用）；下载后预取写入持久库。
 */
internal class OnlineLyricEngine(
    private val cacheStore: LyricCacheStore,
    private val library: LyricLibrary,
    private val providers: List<LyricProvider>,
    private val isDownloaded: (LyricQuery) -> Boolean,
    private val isOnline: () -> Boolean = { true },
    private val clock: () -> Long = System::currentTimeMillis,
    private val networkBudgetMs: Long = NETWORK_BUDGET_MS,
    private val workerScope: CoroutineScope,
    private val breaker: SourceCircuitBreaker = SourceCircuitBreaker(clock = clock),
) {
    private val inFlight = ConcurrentHashMap<String, Deferred<LyricLoad>>()

    suspend fun load(
        query: LyricQuery,
        forceRefresh: Boolean = false,
        persistToLibrary: Boolean = false,
    ): LyricLoad {
        val cacheKey = LyricCacheKey.cacheKey(query)
        if (forceRefresh) {
            return workerScope.async { resolve(query, cacheKey, forceRefresh = true, persistToLibrary = persistToLibrary) }.await()
        }
        while (true) {
            val existing = inFlight[cacheKey]
            if (existing != null) return existing.await()
            val created = workerScope.async { resolve(query, cacheKey, forceRefresh = false, persistToLibrary = persistToLibrary) }
            val previous = inFlight.putIfAbsent(cacheKey, created)
            if (previous != null) {
                created.cancel()
                return previous.await()
            }
            created.invokeOnCompletion { inFlight.remove(cacheKey, created) }
            return created.await()
        }
    }

    suspend fun prefetchForDownload(song: Song) {
        val query = LyricQuery.from(song) ?: return
        try {
            load(query, forceRefresh = true, persistToLibrary = true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // 在线歌词预取失败不影响下载本身，播放时仍会按需重试。
        }
    }

    fun forgetPersistent(song: Song) {
        val query = LyricQuery.from(song) ?: return
        runCatching { library.remove(query.platform.id, query.sourceId) }
    }

    private suspend fun resolve(
        query: LyricQuery,
        cacheKey: String,
        forceRefresh: Boolean,
        persistToLibrary: Boolean,
    ): LyricLoad {
        val now = clock()
        val libraryHit = library.find(query.platform.id, query.sourceId, query.durationMs)
        if (!forceRefresh && libraryHit?.hasRealWordTimings == true) return LyricLoad(libraryHit)
        var fallback: LyricBundle? = libraryHit
        var cachedBundle: LyricBundle? = null

        if (!forceRefresh) {
            val entry = runCatching { cacheStore.read(cacheKey) }.getOrNull()
            val decoded = entry?.let { runCatching { LyricBundleCodec.decode(it.encodedBundle) }.getOrNull() }
            if (entry != null && decoded != null && decoded.lines.isNotEmpty()) {
                cachedBundle = decoded
                val fresh = entry.ageMs in 0L..CACHE_TTL_MS
                if (fresh && decoded.hasRealWordTimings) {
                    if (isDownloaded(query) || persistToLibrary) {
                        library.save(query.platform.id, query.sourceId, query.durationMs, decoded)
                    }
                    return LyricLoad(decoded)
                }
                if (fresh && !decoded.hasRealWordTimings && entry.wordsProbedEmpty && entry.ageMs < WORD_MISS_RETRY_MS) {
                    return LyricLoad(better(fallback, decoded))
                }
                fallback = better(fallback, decoded)
            }
        }

        if (!isOnline()) {
            return fallback?.let { LyricLoad(it) }
                ?: LyricLoad(null, MusicLoadError(MusicLoadErrorKind.Network, "当前离线，暂无歌词"))
        }

        val offer = resolveNetwork(query, now)
        if (offer != null) {
            val finalBundle =
                if (!offer.hasRealWordTimings && fallback?.hasRealWordTimings == true) {
                    fallback
                } else {
                    offer
                }
            writeCacheSafely(cacheKey, finalBundle, wordsProbedEmpty = !offer.hasRealWordTimings)
            if (isDownloaded(query) || persistToLibrary) {
                library.save(query.platform.id, query.sourceId, query.durationMs, finalBundle)
            }
            return LyricLoad(finalBundle)
        }

        val cached = cachedBundle
        if (fallback != null) {
            // 网络失败时仍返回旧歌词；对过期行级缓存刷新探测时间，避免每次播放都等 6 秒。
            if (cached != null && fallback == cached && !forceRefresh) {
                writeCacheSafely(cacheKey, fallback, wordsProbedEmpty = !fallback.hasRealWordTimings)
            }
            return LyricLoad(fallback)
        }
        return LyricLoad(null, MusicLoadError(MusicLoadErrorKind.Network, "歌词加载失败"))
    }

    private suspend fun writeCacheSafely(
        cacheKey: String,
        bundle: LyricBundle,
        wordsProbedEmpty: Boolean,
    ) {
        runCatching {
            val current =
                cacheStore.read(cacheKey)?.let { entry ->
                    runCatching { LyricBundleCodec.decode(entry.encodedBundle) }.getOrNull()
                }
            if (current != null && current.hasRealWordTimings && !bundle.hasRealWordTimings) return
            cacheStore.write(cacheKey, LyricBundleCodec.encode(bundle), wordsProbedEmpty)
        }
    }

    private data class QualifiedOffer(
        val offer: LyricOffer,
        val bundle: LyricBundle,
    )

    private suspend fun resolveNetwork(
        query: LyricQuery,
        now: Long,
    ): LyricBundle? {
        val offers = Collections.synchronizedList(ArrayList<LyricOffer>())
        val active = providers.filter { breaker.isAvailable(it.id) }
        withTimeoutOrNull(networkBudgetMs) {
            coroutineScope {
                for (provider in active) {
                    launch(Dispatchers.IO) {
                        try {
                            val offer = provider.fetch(query)
                            breaker.recordSuccess(provider.id)
                            if (offer != null) offers += offer
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Throwable) {
                            breaker.recordFailure(provider.id)
                        }
                    }
                }
            }
        }
        val qualified =
            synchronized(offers) {
                offers.mapNotNull { offer ->
                    val bundle =
                        LyricTimingPolicy.qualify(
                            rawLines = offer.lines,
                            source = offer.source,
                            fetchedAtMs = now,
                            durationMs = query.durationMs,
                        ) ?: return@mapNotNull null
                    QualifiedOffer(offer, bundle)
                }
            }
        return qualified
            .sortedWith(
                compareByDescending<QualifiedOffer> { it.bundle.hasRealWordTimings }
                    .thenByDescending { it.offer.exact }
                    .thenByDescending { it.offer.score }
                    .thenBy { sourceRank(it.bundle.source) },
            ).firstOrNull()
            ?.bundle
    }

    private fun better(
        a: LyricBundle?,
        b: LyricBundle?,
    ): LyricBundle? {
        if (a == null) return b
        if (b == null) return a
        if (a.hasRealWordTimings != b.hasRealWordTimings) {
            return if (a.hasRealWordTimings) a else b
        }
        return if (b.fetchedAtMs > a.fetchedAtMs) b else a
    }

    private fun sourceRank(source: String): Int =
        when {
            source.startsWith("netease") -> 0
            source.startsWith("qq") -> 1
            source.startsWith("kugou") -> 2
            source.startsWith("amll") -> 3
            else -> 4
        }

    private companion object {
        const val NETWORK_BUDGET_MS = 6_000L
        const val CACHE_TTL_MS = 7L * 24L * 3_600_000L
        const val WORD_MISS_RETRY_MS = 6L * 3_600_000L
    }
}
