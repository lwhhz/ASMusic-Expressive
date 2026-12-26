package com.kyant.backdrop.catalog.lyrics

import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.LyricWord
import com.kyant.backdrop.catalog.appstore.music.MusicLoadErrorKind
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.system.measureTimeMillis

class OnlineLyricEngineTest {
    private val query = LyricQuery(MusicPlatform.Netease, "186016", 7L, "晴天", "周杰伦", "叶惠美", 269_000L)
    private val song =
        Song(id = 7L, name = "晴天", artist = "周杰伦", platform = MusicPlatform.Netease, sourceId = "186016", durationMs = 269_000L)

    private class FakeStore(
        private val clock: () -> Long,
    ) : LyricCacheStore {
        data class Entry(
            val encoded: String,
            val wordsProbedEmpty: Boolean,
            val writtenAt: Long,
        )

        val entries = LinkedHashMap<String, Entry>()

        override suspend fun read(key: String): CachedLyricPayload? =
            entries[key]?.let {
                CachedLyricPayload(it.encoded, it.wordsProbedEmpty, (clock() - it.writtenAt).coerceAtLeast(0L))
            }

        override suspend fun write(
            key: String,
            encodedBundle: String,
            wordsProbedEmpty: Boolean,
        ) {
            entries[key] = Entry(encodedBundle, wordsProbedEmpty, clock())
        }
    }

    private class FakeProvider(
        override val id: String,
        private val block: suspend (LyricQuery) -> LyricOffer?,
    ) : LyricProvider {
        var calls = 0

        override suspend fun fetch(query: LyricQuery): LyricOffer? {
            calls++
            return block(query)
        }
    }

    private fun lines(
        words: Boolean,
        label: String = "line",
    ): List<LyricLine> =
        (0 until 4).map { index ->
            val start = index * 1_000L
            LyricLine(
                timeMs = start,
                text = "$label$index",
                words = if (words) listOf(LyricWord(start, 500L, "$label$index")) else emptyList(),
            )
        }

    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private suspend fun <T> withLibrary(block: suspend (File) -> T): T {
        val dir = Files.createTempDirectory("lyric-engine-test").toFile()
        try {
            return block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun prefersRealWordTimingsOverExactLineOfferAndCaches() =
        runBlocking {
            withLibrary { dir ->
                val store = FakeStore { 1_000L }
                val lineProvider =
                    FakeProvider("netease") {
                        delay(30L)
                        LyricOffer(lines(false, "line"), exact = true, score = 1.0, source = "netease")
                    }
                val wordProvider =
                    FakeProvider("qq") {
                        delay(10L)
                        LyricOffer(lines(true, "word"), exact = false, score = 0.9, source = "qq")
                    }
                val engine =
                    OnlineLyricEngine(
                        cacheStore = store,
                        library = LyricLibrary(dir),
                        providers = listOf(lineProvider, wordProvider),
                        isDownloaded = { false },
                        clock = { 1_000L },
                        networkBudgetMs = 1_000L,
                        workerScope = scope(),
                    )
                val first = engine.load(query)
                assertTrue(first.bundle!!.hasRealWordTimings)
                assertEquals("qq", first.bundle!!.source)
                assertEquals(1, lineProvider.calls)
                assertEquals(1, wordProvider.calls)

                val second = engine.load(query)
                assertEquals("qq", second.bundle!!.source)
                assertTrue(second.bundle!!.hasRealWordTimings)
                assertEquals(1, lineProvider.calls)
                assertEquals(1, wordProvider.calls)
                val entry = store.entries[LyricCacheKey.cacheKey(query)]
                assertNotNull(entry)
                assertEquals(false, entry!!.wordsProbedEmpty)
                assertTrue(LyricBundleCodec.decode(entry.encoded)!!.hasRealWordTimings)
            }
        }

    @Test
    fun cachedLineOnlyResultSkipsNetworkForSixHoursThenUpgradesToWords() =
        runBlocking {
            withLibrary { dir ->
                var now = 0L
                var wordMode = false
                val store = FakeStore { now }
                val provider =
                    FakeProvider("qq") {
                        LyricOffer(lines(wordMode, "l"), exact = false, score = 0.9, source = "qq")
                    }
                val engine =
                    OnlineLyricEngine(
                        cacheStore = store,
                        library = LyricLibrary(dir),
                        providers = listOf(provider),
                        isDownloaded = { false },
                        clock = { now },
                        networkBudgetMs = 300L,
                        workerScope = scope(),
                    )
                val first = engine.load(query)
                assertTrue(!first.bundle!!.hasRealWordTimings)
                assertEquals(1, provider.calls)
                val key = LyricCacheKey.cacheKey(query)
                assertEquals(true, store.entries[key]!!.wordsProbedEmpty)

                now += 3_600_000L
                wordMode = true
                val withinWindow = engine.load(query)
                assertTrue(!withinWindow.bundle!!.hasRealWordTimings)
                assertEquals(1, provider.calls)

                now += 6L * 3_600_000L
                val afterWindow = engine.load(query)
                assertTrue(afterWindow.bundle!!.hasRealWordTimings)
                assertEquals(2, provider.calls)
                assertEquals(false, store.entries[key]!!.wordsProbedEmpty)
                assertTrue(LyricBundleCodec.decode(store.entries[key]!!.encoded)!!.hasRealWordTimings)
            }
        }

    @Test
    fun downloadedSongPersistsToLibraryAndWorksOfflineUntilForgotten() =
        runBlocking {
            withLibrary { dir ->
                val library = LyricLibrary(dir)
                val onlineProvider =
                    FakeProvider("netease") {
                        LyricOffer(lines(true, "word"), exact = true, score = 1.0, source = "netease")
                    }
                val onlineEngine =
                    OnlineLyricEngine(
                        cacheStore = FakeStore { 1_000L },
                        library = library,
                        providers = listOf(onlineProvider),
                        isDownloaded = { it.songKey == query.songKey },
                        clock = { 1_000L },
                        networkBudgetMs = 300L,
                        workerScope = scope(),
                    )
                val loaded = onlineEngine.load(query)
                assertTrue(loaded.bundle!!.hasRealWordTimings)
                assertNotNull(library.find("wy", "186016", 269_000L))

                val offlineProvider =
                    FakeProvider("netease") { error("offline engine must not call providers") }
                val offlineEngine =
                    OnlineLyricEngine(
                        cacheStore = FakeStore { 2_000L },
                        library = library,
                        providers = listOf(offlineProvider),
                        isDownloaded = { true },
                        isOnline = { false },
                        clock = { 2_000L },
                        networkBudgetMs = 300L,
                        workerScope = scope(),
                    )
                val offline = offlineEngine.load(query)
                assertTrue(offline.bundle!!.hasRealWordTimings)
                assertEquals("netease", offline.bundle!!.source)
                assertEquals(0, offlineProvider.calls)

                val freshLibrary = LyricLibrary(File(dir, "prefetch"))
                val downloadProvider =
                    FakeProvider("netease") {
                        LyricOffer(lines(true, "prefetch"), exact = true, score = 1.0, source = "netease")
                    }
                val downloadEngine =
                    OnlineLyricEngine(
                        cacheStore = FakeStore { 3_000L },
                        library = freshLibrary,
                        providers = listOf(downloadProvider),
                        isDownloaded = { true },
                        clock = { 3_000L },
                        networkBudgetMs = 300L,
                        workerScope = scope(),
                    )
                downloadEngine.prefetchForDownload(song)
                assertTrue(freshLibrary.find("wy", "186016", 269_000L)!!.hasRealWordTimings)
                downloadEngine.forgetPersistent(song)
                assertNull(freshLibrary.find("wy", "186016", 269_000L))
            }
        }

    @Test
    fun deduplicatesConcurrentLoadsForSameSong() =
        runBlocking {
            withLibrary { dir ->
                val provider =
                    FakeProvider("netease") {
                        delay(200L)
                        LyricOffer(lines(true, "word"), exact = true, score = 1.0, source = "netease")
                    }
                val engine =
                    OnlineLyricEngine(
                        cacheStore = FakeStore { 1_000L },
                        library = LyricLibrary(dir),
                        providers = listOf(provider),
                        isDownloaded = { false },
                        clock = { 1_000L },
                        networkBudgetMs = 1_000L,
                        workerScope = scope(),
                    )
                val results =
                    coroutineScope {
                        (1..4).map { async(Dispatchers.Default) { engine.load(query) } }.awaitAll()
                    }
                assertEquals(1, provider.calls)
                assertTrue(results.all { it.bundle?.hasRealWordTimings == true })
            }
        }

    @Test
    fun returnsFastPartialOfferWhenSlowProviderExceedsBudget() =
        runBlocking {
            withLibrary { dir ->
                val fast =
                    FakeProvider("netease") {
                        delay(20L)
                        LyricOffer(lines(true, "fast"), exact = true, score = 1.0, source = "netease")
                    }
                val slow =
                    FakeProvider("amll") {
                        delay(10_000L)
                        LyricOffer(lines(true, "slow"), exact = false, score = 1.0, source = "amll")
                    }
                val engine =
                    OnlineLyricEngine(
                        cacheStore = FakeStore { 1_000L },
                        library = LyricLibrary(dir),
                        providers = listOf(fast, slow),
                        isDownloaded = { false },
                        clock = { 1_000L },
                        networkBudgetMs = 250L,
                        workerScope = scope(),
                    )
                lateinit var result: LyricLoad
                val elapsed = measureTimeMillis { result = engine.load(query) }
                assertTrue(elapsed < 2_000L)
                assertEquals("netease", result.bundle!!.source)
                assertTrue(result.bundle!!.hasRealWordTimings)
            }
        }

    @Test
    fun circuitBreakerSkipsRepeatedlyFailingProviderAndHalfOpensAfterCooldown() =
        runBlocking {
            withLibrary { dir ->
                var now = 1_000_000L
                var failing = true
                val provider =
                    FakeProvider("qq") {
                        if (failing) throw IllegalStateException("boom")
                        LyricOffer(lines(true, "word"), exact = true, score = 1.0, source = "qq")
                    }
                val breaker = SourceCircuitBreaker(failureThreshold = 2, cooldownMs = 60_000L, clock = { now })
                val engine =
                    OnlineLyricEngine(
                        cacheStore = FakeStore { now },
                        library = LyricLibrary(dir),
                        providers = listOf(provider),
                        isDownloaded = { false },
                        clock = { now },
                        networkBudgetMs = 200L,
                        workerScope = scope(),
                        breaker = breaker,
                    )
                val first = engine.load(query)
                assertNull(first.bundle)
                assertEquals(MusicLoadErrorKind.Network, first.error?.kind)
                assertEquals(1, provider.calls)
                engine.load(query)
                assertEquals(2, provider.calls)

                val skipped = engine.load(query)
                assertNull(skipped.bundle)
                assertEquals(2, provider.calls)

                now += 60_001L
                failing = false
                val recovered = engine.load(query)
                assertTrue(recovered.bundle!!.hasRealWordTimings)
                assertEquals(3, provider.calls)
            }
        }

    @Test
    fun staleWordCacheIsNeverDowngradedByLaterLineOnlyOffer() =
        runBlocking {
            withLibrary { dir ->
                var now = 0L
                var wordMode = true
                val store = FakeStore { now }
                val provider =
                    FakeProvider("netease") {
                        LyricOffer(lines(wordMode, "l"), exact = true, score = 1.0, source = "netease")
                    }
                val engine =
                    OnlineLyricEngine(
                        cacheStore = store,
                        library = LyricLibrary(dir),
                        providers = listOf(provider),
                        isDownloaded = { false },
                        clock = { now },
                        networkBudgetMs = 300L,
                        workerScope = scope(),
                    )
                assertTrue(engine.load(query).bundle!!.hasRealWordTimings)
                assertEquals(1, provider.calls)

                now += 8L * 24L * 3_600_000L
                wordMode = false
                val second = engine.load(query)
                assertTrue(second.bundle!!.hasRealWordTimings)
                assertEquals(2, provider.calls)

                val decoded = LyricBundleCodec.decode(store.entries[LyricCacheKey.cacheKey(query)]!!.encoded)!!
                assertTrue(decoded.hasRealWordTimings)

                val third = engine.load(query)
                assertTrue(third.bundle!!.hasRealWordTimings)
                assertEquals(2, provider.calls)
            }
        }

    @Test
    fun offlineWithoutLibraryOrCacheReturnsNetworkError() =
        runBlocking {
            withLibrary { dir ->
                val provider = FakeProvider("netease") { error("must not be called when offline") }
                val engine =
                    OnlineLyricEngine(
                        cacheStore = FakeStore { 1_000L },
                        library = LyricLibrary(dir),
                        providers = listOf(provider),
                        isDownloaded = { false },
                        isOnline = { false },
                        clock = { 1_000L },
                        networkBudgetMs = 200L,
                        workerScope = scope(),
                    )
                val result = engine.load(query)
                assertNull(result.bundle)
                assertEquals(MusicLoadErrorKind.Network, result.error?.kind)
                assertEquals(0, provider.calls)
            }
        }
}
