package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialStreamPolicyTest {
    @Test
    fun qualityLadderPrefersRequestedLevelAndHasNoDuplicates() {
        assertEquals(
            listOf("exhigh", "lossless", "standard"),
            OfficialStreamPolicy.levelsFor("exhigh"),
        )
        val lossless = OfficialStreamPolicy.levelsFor("lossless")
        assertEquals("lossless", lossless.first())
        assertTrue("lossless ladder should include hires fallback", "hires" in lossless)
        assertEquals(lossless.size, lossless.distinct().size)
        assertEquals(listOf("standard"), OfficialStreamPolicy.levelsFor("unknown"))
    }

    @Test
    fun onlyNeteaseSongsFallBackToOfficialEndpoint() {
        assertTrue(OfficialStreamPolicy.shouldFallbackToOfficial(MusicPlatform.Netease))
        assertFalse(OfficialStreamPolicy.shouldFallbackToOfficial(MusicPlatform.QQMusic))
        assertFalse(OfficialStreamPolicy.shouldFallbackToOfficial(MusicPlatform.Kugou))
        assertFalse(OfficialStreamPolicy.shouldFallbackToOfficial(MusicPlatform.Local))

        assertTrue(OfficialStreamPolicy.failureMessage(MusicPlatform.Netease).contains("官方接口"))
        val qqNoSource =
            OfficialStreamPolicy.failureMessage(MusicPlatform.QQMusic, StreamFailureReason.SourceRequired)
        assertTrue(qqNoSource.contains("第三方 JS 音源"))
        assertTrue(qqNoSource.contains("启用"))
        val qqFailure = OfficialStreamPolicy.failureMessage(MusicPlatform.QQMusic)
        assertTrue(qqFailure.contains("QQ 音乐"))
        assertTrue(qqFailure.contains("第三方 JS 音源"))
        assertFalse(qqFailure.contains("官方"))
        val kugouFailure =
            OfficialStreamPolicy.failureMessage(MusicPlatform.Kugou, StreamFailureReason.Unavailable)
        assertTrue(kugouFailure.contains("酷狗音乐"))
        assertTrue(kugouFailure.contains("第三方 JS 音源"))
        assertFalse(kugouFailure.contains("官方"))
    }

    @Test
    fun firstSuccessReturnsFastestAttemptWithoutWaitingForSlowOnes() =
        runBlocking {
            val started = System.currentTimeMillis()
            val attempts: List<suspend () -> String?> =
                listOf(
                    suspend {
                        delay(400)
                        "slow"
                    },
                    suspend {
                        delay(30)
                        "fast"
                    },
                    suspend {
                        delay(500)
                        "slower"
                    },
                )
            val result =
                OfficialStreamPolicy.firstSuccess(
                    budgetMs = 1_000,
                    staggerMs = 0,
                    attempts = attempts,
                )
            val elapsed = System.currentTimeMillis() - started
            assertEquals("fast", result)
            assertTrue("should short-circuit, elapsed=$elapsed", elapsed < 300)
        }

    @Test
    fun firstSuccessReturnsNullWhenEveryAttemptFailsOrBudgetExpires() =
        runBlocking {
            val failing: List<suspend () -> String?> =
                listOf(
                    suspend { null },
                    suspend { throw IllegalStateException("boom") },
                )
            assertNull(
                OfficialStreamPolicy.firstSuccess(500, 0, failing),
            )
            val hanging: List<suspend () -> String?> =
                listOf(
                    suspend {
                        delay(1_000)
                        "late"
                    },
                )
            assertNull(
                OfficialStreamPolicy.firstSuccess(60, 0, hanging),
            )
        }

    @Test
    fun officialUrlUpgradesHttpToHttpsWithoutChangingOtherUrls() {
        assertEquals(
            "https://m801.music.126.net/a.mp3?x=1",
            OfficialStreamPolicy.normalizeOfficialUrl("http://m801.music.126.net/a.mp3?x=1"),
        )
        assertEquals(
            "https://m801.music.126.net/a.mp3",
            OfficialStreamPolicy.normalizeOfficialUrl("HTTP://m801.music.126.net/a.mp3"),
        )
        assertEquals(
            "https://m801.music.126.net/a.mp3",
            OfficialStreamPolicy.normalizeOfficialUrl("  https://m801.music.126.net/a.mp3  "),
        )
        assertEquals("", OfficialStreamPolicy.normalizeOfficialUrl(""))
    }
}
