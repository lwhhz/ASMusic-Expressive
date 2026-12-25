package com.kyant.backdrop.catalog.expressive

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackMetadataMatchingTest {
    private class MemoryStorage : OnlineMatchStorage {
        val values = mutableMapOf<String, String>()

        override fun read(key: String): String? = values[key]

        override fun write(
            key: String,
            value: String,
        ) {
            values[key] = value
        }
    }

    private class FakeSource(
        override val platform: MusicPlatform,
        private val failure: Throwable? = null,
        private val results: List<TrackMetadataCandidate> = emptyList(),
    ) : MetadataSource {
        var queries = mutableListOf<String>()

        override suspend fun search(query: String): List<TrackMetadataCandidate> {
            queries += query
            failure?.let { throw it }
            return results
        }
    }

    @Test
    fun scoreCombinesTitleArtistDurationAndRejectsConflicts() {
        assertEquals(
            115.0,
            TrackMetadataMatcher.matchScore("夜航信号", "林雾", 211_000, "夜航信号", "林雾", 210_000),
            0.001,
        )
        assertEquals(
            85.0,
            TrackMetadataMatcher.matchScore("夜航信号", "未知艺人", 210_000, "夜航信号", "林雾", 211_000),
            0.001,
        )
        assertTrue(TrackMetadataMatcher.hasVersionConflict("夜航信号", "夜航信号 (Live)"))
        assertTrue(TrackMetadataMatcher.hasVersionConflict("夜航信号", "夜航信号（伴奏）"))
        assertTrue(TrackMetadataMatcher.hasVersionConflict("夜航信号", "夜航信号 Remix"))
        assertFalse(TrackMetadataMatcher.hasVersionConflict("夜航信号 (Live)", "夜航信号（现场）"))
        assertEquals(0.0, TrackMetadataMatcher.matchScore("夜航信号", "林雾", 210_000, "夜航信号 (Live)", "林雾", 211_000), 0.0)
        assertEquals(0.0, TrackMetadataMatcher.matchScore("夜航信号", "林雾", 210_000, "夜航信号 伴奏", "林雾", 211_000), 0.0)
        assertEquals(0.0, TrackMetadataMatcher.matchScore("夜航信号", "林雾", 210_000, "夜航信号", "林雾", 235_000), 0.0)
    }

    @Test
    fun registryAggregatesSourcesAndToleratesSingleFailure() =
        runBlocking {
            val first = FakeSource(MusicPlatform.QQMusic, failure = IllegalStateException("qq down"))
            val second =
                FakeSource(
                    platform = MusicPlatform.Netease,
                    results = listOf(candidate("wy", "1", "夜航信号", "林雾", 210_000)),
                )
            val registry = MetadataSourceRegistry(listOf(first, second))
            assertEquals(listOf(MusicPlatform.QQMusic, MusicPlatform.Netease), registry.platforms)
            assertFalse(registry.isEmpty())
            val results = registry.search("夜航信号 林雾")
            assertEquals(1, results.size)
            assertEquals("1", results.single().sourceId)

            val failing = MetadataSourceRegistry(listOf(FakeSource(MusicPlatform.QQMusic, failure = IllegalStateException("全部失败"))))
            val outcome = runCatching { failing.search("夜航信号") }
            assertTrue(outcome.isFailure)
            assertEquals("全部失败", outcome.exceptionOrNull()?.message)
            assertTrue(MetadataSourceRegistry(emptyList()).isEmpty())
            assertNull(TrackMetadataMatcher(MetadataSourceRegistry(emptyList())).match(TrackMetadataQuery("夜航信号", "林雾")))
        }

    @Test
    fun matcherPicksBestCandidateAndRejectsUnmatchableTitles() =
        runBlocking {
            val second =
                FakeSource(
                    platform = MusicPlatform.Netease,
                    results =
                        listOf(
                            candidate("wy", "1", "别的歌", "林雾", 210_000),
                            candidate("wy", "2", "夜航信号", "林雾", 212_000, coverUrl = "https://img/2.jpg"),
                            candidate("wy", "3", "夜航信号 (Live)", "林雾", 260_000),
                        ),
                )
            val matcher = TrackMetadataMatcher(MetadataSourceRegistry(listOf(second)))
            val best = matcher.match(TrackMetadataQuery("夜航信号", "林雾", "夜航", 211_000))
            assertEquals("2", best?.candidate?.sourceId)
            assertEquals("https://img/2.jpg", best?.candidate?.coverUrl)
            assertNull(matcher.match(TrackMetadataQuery("纯音乐", "", durationMs = 120_000)))
            assertNull(matcher.match(TrackMetadataQuery("", "林雾")))
        }

    @Test
    fun fingerprintChangesWithUriSizeAndModifiedAndCachePersists() {
        val base = TrackFileFingerprint.of("content://tree/a.mp3", 1024L, 1000L)
        assertEquals(base, TrackFileFingerprint.of("content://tree/a.mp3", 1024L, 1000L))
        assertNotEquals(base, TrackFileFingerprint.of("content://tree/b.mp3", 1024L, 1000L))
        assertNotEquals(base, TrackFileFingerprint.of("content://tree/a.mp3", 2048L, 1000L))
        assertNotEquals(base, TrackFileFingerprint.of("content://tree/a.mp3", 1024L, 2000L))

        val storage = MemoryStorage()
        var clock = 1_000L
        val first = AdaptationMatchCache(storage) { clock }
        first.storeMatch(base, TrackMetadataMatch(candidate("wy", "2", "夜航信号", "林雾", 210_000), 112.5))

        val restored = AdaptationMatchCache(storage) { clock }
        val matched = restored.lookup(base) as AdaptationCacheLookup.Matched
        assertEquals("2", matched.match.candidate.sourceId)
        assertEquals(112.5, matched.match.score, 0.001)

        val missFingerprint = TrackFileFingerprint.of("content://tree/miss.mp3", 10L, 20L)
        first.storeNegative(missFingerprint, ttlMs = 100L)
        assertTrue(restored.lookup(missFingerprint) is AdaptationCacheLookup.Negative)
        clock = 1_100L
        assertEquals(AdaptationCacheLookup.Missing, AdaptationMatchCache(storage) { clock }.lookup(missFingerprint))
    }

    @Test
    fun stampsRoundTripAndIgnoreMalformedInput() {
        val stamps = mapOf("content://tree/a.mp3" to 111L, "content://tree/b.mp3" to 222L)
        assertEquals(stamps, TrackFileStamps.decode(TrackFileStamps.encode(stamps)))
        assertEquals(emptyMap<String, Long>(), TrackFileStamps.decode("not-json"))
        assertEquals(emptyMap<String, Long>(), TrackFileStamps.decode(null))
    }

    @Test
    fun neteaseSourceConvertsSearchResults() =
        runBlocking {
            val source =
                NeteaseMetadataSource {
                    SearchResults(
                        songs =
                            listOf(
                                Song(
                                    id = 42L,
                                    name = "夜航信号",
                                    artist = "林雾",
                                    album = "夜航",
                                    durationMs = 210_000L,
                                    coverUrl = "https://img/42.jpg",
                                    platform = MusicPlatform.Netease,
                                    sourceId = "",
                                ),
                            ),
                    )
                }
            val results = source.search("夜航信号 林雾")
            assertEquals(1, results.size)
            assertEquals("42", results.single().sourceId)
            assertEquals(MusicPlatform.Netease, results.single().platform)
            assertEquals("https://img/42.jpg", results.single().coverUrl)
        }

    private fun candidate(
        platformId: String,
        sourceId: String,
        name: String,
        artist: String,
        durationMs: Long,
        coverUrl: String? = null,
    ): TrackMetadataCandidate =
        TrackMetadataCandidate(
            platform = MusicPlatform.fromId(platformId) ?: MusicPlatform.Netease,
            sourceId = sourceId,
            name = name,
            artist = artist,
            album = "",
            durationMs = durationMs,
            coverUrl = coverUrl,
        )
}
