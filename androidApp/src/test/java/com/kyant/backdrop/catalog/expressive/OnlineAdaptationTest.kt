package com.kyant.backdrop.catalog.expressive

import com.kyant.backdrop.catalog.appstore.music.AudioQuality
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.SongQuality
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineAdaptationTest {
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

    @Test
    fun localCoverUrlRoundTripsSpecialCharacters() {
        val url = LocalOnlineCover.urlFor("夜航/信号 (Live)|A&B", "歌手 甲 & 乙", 213_000L)
        val parsed = LocalOnlineCover.parse(url)
        assertEquals("夜航/信号 (Live)|A&B", parsed?.first)
        assertEquals("歌手 甲 & 乙", parsed?.second)
        assertEquals(213_000L, parsed?.third)
        assertNull(LocalOnlineCover.parse("https://example.com/cover.jpg"))
    }

    @Test
    fun localCoverUrlKeepsTheSourceUriAvailableForEmbeddedArtwork() {
        val sourceUri = "content://media/external/audio/media/42?name=曲|track"
        val url = LocalOnlineCover.urlFor("歌曲", "歌手", 213_000L, sourceUri)

        assertEquals("歌曲", LocalOnlineCover.parse(url)?.first)
        assertEquals("歌手", LocalOnlineCover.parse(url)?.second)
        assertEquals(213_000L, LocalOnlineCover.parse(url)?.third)
        assertEquals(sourceUri, LocalOnlineCover.sourceUri(url))
        assertNull(LocalOnlineCover.sourceUri(LocalOnlineCover.urlFor("歌曲", "歌手", 213_000L)))
    }

    @Test
    fun matcherPicksExactTitleArtistAndDuration() {
        val candidates =
            listOf(
                song(1, "夜航信号", "别的歌手", duration = 210_000),
                song(2, "夜航信号", "林雾", duration = 212_000),
                song(3, "夜航信号 (Live)", "林雾", duration = 260_000),
            )
        val best = LocalTrackMatcher.pickBest(candidates, "夜航信号", "林雾", 211_000)
        assertEquals(2L, best?.id)
    }

    @Test
    fun matcherRejectsLiveVersionWithLongDurationGap() {
        val live = song(3, "夜航信号", "林雾", duration = 260_000)
        assertNull(LocalTrackMatcher.pickBest(listOf(live), "夜航信号", "林雾", 210_000))
    }

    @Test
    fun matcherMatchesUnknownArtistByTitleAndDuration() {
        val candidates = listOf(song(1, "夜航信号", "林雾", duration = 211_000))
        assertEquals(1L, LocalTrackMatcher.pickBest(candidates, "夜航信号", "未知艺人", 210_000)?.id)
    }

    @Test
    fun matchIsCachedAndRestoredFromStorageWithoutSearchingAgain() =
        runBlocking {
            var searchCalls = 0
            val storage = MemoryStorage()
            val matcher =
                LocalTrackMatcher(
                    storage = storage,
                    search = {
                        searchCalls++
                        SearchResults(
                            songs = listOf(song(42, "夜航信号", "林雾", duration = 210_000, coverUrl = "https://img/42.jpg")),
                        )
                    },
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                )
            val first = matcher.match("夜航信号", "林雾", 211_000)
            val second = matcher.match("夜航信号", "林雾", 211_000)
            assertNotNull(first)
            assertEquals("https://img/42.jpg", second?.coverUrl)
            assertEquals("wy", first?.platform?.id)
            assertEquals("42", first?.sourceId)
            assertEquals(1, searchCalls)
            assertEquals("https://img/42.jpg", matcher.cached("夜航信号", "林雾", 211_000)?.coverUrl)

            var restoredCalls = 0
            val restored =
                LocalTrackMatcher(
                    storage = storage,
                    search = {
                        restoredCalls++
                        SearchResults()
                    },
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                )
            assertEquals("https://img/42.jpg", restored.cached("夜航信号", "林雾", 211_000)?.coverUrl)
            assertEquals(0, restoredCalls)
        }

    @Test
    fun unmatchedSongIsNegativeCachedUntilTtlExpires() =
        runBlocking {
            var searchCalls = 0
            var clock = 1_000L
            val matcher =
                LocalTrackMatcher(
                    storage = MemoryStorage(),
                    search = {
                        searchCalls++
                        SearchResults()
                    },
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                    now = { clock },
                )
            assertNull(matcher.match("没有这首歌", "某人", 200_000))
            val callsAfterFirst = searchCalls
            assertTrue("first search should try query and title fallback", callsAfterFirst >= 1)
            assertNull(matcher.match("没有这首歌", "某人", 201_000))
            assertEquals("negative cache should suppress repeat searches", callsAfterFirst, searchCalls)
            clock += 11 * 60_000L
            assertNull(matcher.match("没有这首歌", "某人", 200_000))
            assertTrue(searchCalls > callsAfterFirst)
        }

    @Test
    fun buildDownloadQualitiesFiltersHigherAndDisablesLockedTiers() {
        val qualities =
            listOf(
                SongQuality(AudioQuality.Standard, bitrate = 128_000, sizeBytes = 3_400_000, playable = true),
                SongQuality(AudioQuality.Higher, bitrate = 192_000, sizeBytes = 5_000_000, playable = true),
                SongQuality(AudioQuality.Exhigh, bitrate = 320_000, sizeBytes = 8_500_000, playable = true),
                SongQuality(AudioQuality.Lossless, bitrate = 999_000, sizeBytes = 26_000_000, playable = false),
            )
        val options = buildDownloadQualities(qualities, durationMs = 210_000, singleTrack = true)
        assertEquals(listOf("lossless", "exhigh", "standard"), options.map { it.level })
        assertFalse(options.first().available)
        assertTrue(options.first().detail.contains("需要会员"))
        assertTrue(options[1].detail.contains("320 kbps"))
        assertTrue(options[1].detail.contains("8.1 MB"))
    }

    @Test
    fun buildDownloadQualitiesFallsBackToDefaultTiersForBatches() {
        val options = buildDownloadQualities(emptyList(), durationMs = 210_000, singleTrack = false)
        assertEquals(listOf("hires", "lossless", "exhigh", "standard"), options.map { it.level })
        assertTrue(options.all { it.available })
        assertTrue(options.first().detail.contains("kbps"))
        assertTrue(options.first().detail.contains("MB"))
    }

    private fun song(
        id: Long,
        name: String,
        artist: String,
        duration: Long,
        coverUrl: String? = null,
    ) = Song(id = id, name = name, artist = artist, durationMs = duration, coverUrl = coverUrl)
}
