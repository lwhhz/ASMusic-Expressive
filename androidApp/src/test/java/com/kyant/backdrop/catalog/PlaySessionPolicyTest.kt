package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaySessionPolicyTest {
    private fun song(
        id: Long = 1L,
        durationMs: Long = 240_000L,
        artist: String = "Artist",
        platform: MusicPlatform = MusicPlatform.Netease,
    ) = Song(
        id = id,
        name = "Song $id",
        artist = artist,
        album = "Album",
        durationMs = durationMs,
        platform = platform,
        sourceId = id.toString(),
    )

    @Test
    fun validThresholdIsShorterOfThirtySecondsOrHalfTheTrack() {
        assertEquals(30_000L, PlaySessionPolicy.validThresholdMs(240_000L))
        assertEquals(10_000L, PlaySessionPolicy.validThresholdMs(20_000L))
        assertEquals(1_000L, PlaySessionPolicy.validThresholdMs(2_000L))
        assertEquals(30_000L, PlaySessionPolicy.validThresholdMs(0L))

        assertTrue(PlaySessionPolicy.isValidPlay(30_000L, 240_000L))
        assertTrue(PlaySessionPolicy.isValidPlay(10_000L, 20_000L))
        assertTrue(!PlaySessionPolicy.isValidPlay(1_999L, 240_000L))
    }

    @Test
    fun skippedOrFailedStartDoesNotProduceARecord() {
        var mono = 0L
        val tracker = PlaySessionTracker({ mono }, { 1_000L }, { "s1" })
        tracker.begin(song())
        mono += 2_000L
        tracker.setPlaying(true)
        mono += 2_000L
        // Switching songs after 2 seconds: old session is below the 30s threshold.
        val previous = tracker.begin(song(2L))
        assertNull(previous)

        // Resolution failure: time passes but isPlaying never becomes true.
        mono += 300_000L
        assertNull(tracker.begin(song(3L)))
        assertTrue(tracker.finish() == null)
    }

    @Test
    fun pauseAndResumeAccumulatesActiveTimeOncePerSession() {
        var mono = 0L
        val tracker = PlaySessionTracker({ mono }, { 5_000L }, { "session-1" })
        tracker.begin(song())
        assertNull(tracker.setPlaying(true))
        mono = 2_000L
        // 2 seconds is not enough; pausing must not create a record.
        assertNull(tracker.setPlaying(false))

        // Paused for 10 minutes: that gap must not be counted.
        mono = 600_000L
        assertNull(tracker.setPlaying(true))
        mono = 630_000L
        val checkpoint = tracker.tick()
        assertNotNull(checkpoint)
        assertEquals("session-1", checkpoint!!.sessionId)
        assertEquals(32_000L, checkpoint.playedMs)

        // Continuing to play does not create another play count.
        mono = 640_000L
        assertNull(tracker.tick())
        mono = 660_000L
        val final = tracker.finish()
        assertNotNull(final)
        assertEquals("session-1", final!!.sessionId)
        assertEquals(62_000L, final.playedMs)
        assertEquals(5_000L, final.startedAtWall)
    }

    @Test
    fun fullTrackCountsItsEffectiveTimeAndRepeatCreatesANewSession() {
        var mono = 0L
        var id = 0
        val tracker = PlaySessionTracker({ mono }, { 10_000L }, { "session-${++id}" })
        tracker.begin(song())
        tracker.setPlaying(true)
        mono = 240_000L
        val first = tracker.finish()
        assertNotNull(first)
        assertEquals(240_000L, first!!.playedMs)

        tracker.begin(song())
        tracker.setPlaying(true)
        mono += 240_000L
        val second = tracker.finish()
        assertNotNull(second)
        assertEquals(240_000L, second!!.playedMs)
        assertNotEquals(first.sessionId, second.sessionId)
    }

    @Test
    fun artistVariantsMergeAndPlatformIdsDoNotCollide() {
        val a = song(id = 1, artist = "周杰伦 / 方文山")
        val b = song(id = 2, artist = "周杰伦 feat. 费玉清")
        val c = song(id = 3, artist = "  周杰伦  ")
        assertEquals("周杰伦", PlaySessionPolicy.primaryArtist(a))
        assertEquals(PlaySessionPolicy.artistKey(a), PlaySessionPolicy.artistKey(b))
        assertEquals(PlaySessionPolicy.artistKey(a), PlaySessionPolicy.artistKey(c))
        assertEquals("jay chou", PlaySessionPolicy.normalizeArtistName("  Jay   Chou "))

        val wy = song(id = 99, platform = MusicPlatform.Netease)
        val tx = song(id = 99, platform = MusicPlatform.QQMusic)
        assertNotEquals(
            PlaySessionPolicy.songGroupKey(wy),
            PlaySessionPolicy.songGroupKey(tx),
        )
    }
}
