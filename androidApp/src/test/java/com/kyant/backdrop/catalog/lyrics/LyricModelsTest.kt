package com.kyant.backdrop.catalog.lyrics

import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.LyricWord
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LyricModelsTest {
    private fun query(
        title: String = "晴天",
        artist: String = "周杰伦",
        durationMs: Long = 269_000L,
        platform: MusicPlatform = MusicPlatform.Netease,
        sourceId: String = "186016",
    ) = LyricQuery(platform, sourceId, 7L, title, artist, "叶惠美", durationMs)

    private fun bundle(
        words: Boolean,
        fetchedAtMs: Long,
        source: String = "netease",
    ): LyricBundle {
        val lineWords =
            if (words) {
                listOf(LyricWord(0L, 400L, "晴"), LyricWord(400L, 400L, "天"))
            } else {
                emptyList()
            }
        return LyricBundle(
            lines = listOf(LyricLine(0L, "晴天", "Sunny day", lineWords), LyricLine(2_000L, "故事\r\n的小黄花")),
            hasRealWordTimings = words,
            source = source,
            fetchedAtMs = fetchedAtMs,
            durationMs = 269_000L,
        )
    }

    @Test
    fun queryFromSongUsesPlatformKeyAndNumericIdRules() {
        val netease = Song(id = 5L, name = "晴天", artist = "周杰伦", platform = MusicPlatform.Netease, sourceId = "186016")
        val q1 = LyricQuery.from(netease)
        assertNotNull(q1)
        assertEquals("wy:186016", q1!!.songKey)
        assertEquals("186016", q1.numericId)

        val qq =
            Song(
                id = 6L,
                name = "晴天",
                artist = "周杰伦",
                platform = MusicPlatform.QQMusic,
                sourceId = "0039MnYb0qxYhV",
                platformExtra = "97773",
            )
        assertEquals("97773", LyricQuery.from(qq)!!.numericId)
        val qqNonNumeric = qq.copy(platformExtra = "002Z8LC22lKxYb")
        assertNull(LyricQuery.from(qqNonNumeric)!!.numericId)
        assertEquals("tx:0039MnYb0qxYhV", LyricQuery.from(qqNonNumeric)!!.songKey)

        val local = Song(id = 9L, name = "晴天", artist = "周杰伦", platform = MusicPlatform.Local, sourceId = "content://a")
        assertNull(LyricQuery.from(local))
        assertNull(LyricQuery.from(Song(id = 10L, name = "", artist = "", platform = MusicPlatform.Netease, sourceId = "")))
    }

    @Test
    fun timingPolicyRequiresEnoughWordLinesOrFallsBackToLineTiming() {
        val enough =
            listOf(
                LyricLine(0L, "A", words = listOf(LyricWord(0L, 100L, "A"))),
                LyricLine(1_000L, "B", words = listOf(LyricWord(1_000L, 100L, "B"))),
                LyricLine(2_000L, "C"),
                LyricLine(3_000L, " "),
            )
        val kept = LyricTimingPolicy.qualify(enough, "qq", fetchedAtMs = 10L)!!
        assertTrue(kept.hasRealWordTimings)
        assertEquals(3, kept.lines.size)
        assertEquals(2, kept.lines[0].words.size + kept.lines[1].words.size)

        val tooFewWordLines =
            (0 until 4).map { LyricLine(it * 1000L, "W$it", words = listOf(LyricWord(it * 1000L, 50L, "W"))) } +
                (4 until 11).map { LyricLine(it * 1000L, "P$it") }
        val stripped = LyricTimingPolicy.qualify(tooFewWordLines, "qq", fetchedAtMs = 10L)!!
        assertFalse(stripped.hasRealWordTimings)
        assertTrue(stripped.lines.all { it.words.isEmpty() })
        assertEquals(11, stripped.lines.size)

        val singleWordLine = listOf(LyricLine(0L, "A", words = listOf(LyricWord(0L, 100L, "A"))), LyricLine(1_000L, "B"))
        assertFalse(LyricTimingPolicy.qualify(singleWordLine, "qq", fetchedAtMs = 1L)!!.hasRealWordTimings)
        assertNull(LyricTimingPolicy.qualify(listOf(LyricLine(0L, " ")), "qq", fetchedAtMs = 1L))
    }

    @Test
    fun translationsMergeOnlyWithinTolerance() {
        val main = listOf(LyricLine(10_000L, "Hello"), LyricLine(20_000L, "World", "已有翻译"), LyricLine(30_000L, "End"))
        val trans = listOf(LyricLine(10_500L, "你好"), LyricLine(20_400L, "世界"), LyricLine(33_000L, "结束"))
        val merged = mergeLyricTranslations(main, trans, toleranceMs = 700L)
        assertEquals("你好", merged[0].translation)
        assertEquals("已有翻译", merged[1].translation)
        assertNull(merged[2].translation)
    }

    @Test
    fun cacheKeyBucketsDurationByFiveSecondsAndVersion() {
        assertEquals(270_000L, LyricCacheKey.durationBucket(269_000L))
        assertEquals(270_000L, LyricCacheKey.durationBucket(271_000L))
        assertEquals(0L, LyricCacheKey.durationBucket(0L))
        assertEquals("lyric3:wy:186016:270000:v1", LyricCacheKey.cacheKey(query()))
        assertEquals("tx|0039MnYb0qxYhV|270000|v1", LyricCacheKey.libraryKey("tx", "0039MnYb0qxYhV", 269_000L))
    }

    @Test
    fun bundleCodecRoundTripsTabsNewlinesAndWords() {
        val original = bundle(words = true, fetchedAtMs = 123_456L, source = "qq\t源")
        val encoded = LyricBundleCodec.encode(original)
        val decoded = LyricBundleCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(original, decoded)
        assertNull(LyricBundleCodec.decode("garbage"))
        assertNull(LyricBundleCodec.decode("LYRICBUNDLE\t1\nL\t0\tA\t\t0\n"))
    }

    @Test
    fun matchPolicyAcceptsSameRecordingAndRejectsVariantsCoversAndLongDeltas() {
        val q = query()
        assertTrue(LyricMatchPolicy.evaluate(q, "晴天", "周杰伦", 269_000L).accepted)
        assertTrue(LyricMatchPolicy.evaluate(q, "晴天 (feat. 某人)", "周杰伦 / 某人", 271_000L).accepted)
        assertFalse(LyricMatchPolicy.evaluate(q, "晴天 (Live)", "周杰伦", 269_000L).accepted)
        assertFalse(LyricMatchPolicy.evaluate(q.copy(title = "晴天 (Live)"), "晴天", "周杰伦", 269_000L).accepted)
        assertFalse(LyricMatchPolicy.evaluate(q, "晴天 (伴奏)", "周杰伦", 269_000L).accepted)
        assertFalse(LyricMatchPolicy.evaluate(q, "晴天", "某翻唱歌手", 269_000L).accepted)
        assertFalse(LyricMatchPolicy.evaluate(q, "晴天", "周杰伦", 280_000L).accepted)
        assertFalse(LyricMatchPolicy.evaluate(q, "晴天娃娃", "周杰伦", 269_000L).accepted)
        assertTrue(LyricMatchPolicy.evaluate(q, "晴天", "周杰伦", 0L).accepted)
        assertEquals(0.0, LyricMatchPolicy.evaluate(q, "晴天 (Live)", "周杰伦", 269_000L).score, 0.0001)
    }

    @Test
    fun circuitBreakerOpensHalfOpensAndRecovers() {
        var now = 1_000L
        val breaker = SourceCircuitBreaker(failureThreshold = 2, cooldownMs = 60_000L, clock = { now })
        assertTrue(breaker.isAvailable("qq"))
        breaker.recordFailure("qq")
        assertTrue(breaker.isAvailable("qq"))
        breaker.recordFailure("qq")
        assertFalse(breaker.isAvailable("qq"))
        now += 60_000L
        assertTrue(breaker.isAvailable("qq"))
        breaker.recordFailure("qq")
        assertFalse(breaker.isAvailable("qq"))
        now += 60_000L
        breaker.recordSuccess("qq")
        assertTrue(breaker.isAvailable("qq"))
        breaker.recordFailure("qq")
        assertTrue(breaker.isAvailable("qq"))
    }

    @Test
    fun lyricLibraryPersistsAcrossDurationBucketsWithoutDowngradingWords() {
        val dir = Files.createTempDirectory("lyric-library-test").toFile()
        try {
            val library = LyricLibrary(File(dir, "library"))
            val words = bundle(words = true, fetchedAtMs = 100L, source = "netease")
            library.save("wy", "186016", 269_000L, words)
            assertEquals(words, library.find("wy", "186016", 270_000L))
            assertEquals(words, library.find("wy", "186016", 260_000L))

            val lineOnlyNewer = bundle(words = false, fetchedAtMs = 999L, source = "qq")
            val kept = library.save("wy", "186016", 269_000L, lineOnlyNewer)
            assertEquals(words, kept)
            assertEquals(words, library.find("wy", "186016", 269_000L))

            val betterWords = bundle(words = true, fetchedAtMs = 500L, source = "amll")
            library.save("wy", "186016", 270_000L, betterWords)
            assertEquals(betterWords, library.find("wy", "186016", 269_000L))
            assertEquals(1, File(dir, "library").listFiles()!!.count { it.name.endsWith(".lyr") })
            assertNull(library.find("wy", "999", 269_000L))

            library.remove("wy", "186016")
            assertNull(library.find("wy", "186016", 269_000L))
        } finally {
            dir.deleteRecursively()
        }
    }
}
