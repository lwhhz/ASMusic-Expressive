package com.kyant.backdrop.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPlaybackRecoveryTest {
    @Test
    fun skipsOnlyWhileQueueStillHasUntriedSongs() {
        val tracker = LocalUnavailableSkipTracker()
        val queue = listOf(1L, 2L, 3L)
        assertTrue(tracker.recordAndShouldSkip(1L, queue))
        assertTrue(tracker.recordAndShouldSkip(2L, queue))
        assertFalse(tracker.recordAndShouldSkip(3L, queue))
    }

    @Test
    fun singleSongOrEmptyQueueStopsImmediately() {
        val tracker = LocalUnavailableSkipTracker()
        assertFalse(tracker.recordAndShouldSkip(1L, listOf(1L)))
        assertFalse(LocalUnavailableSkipTracker().recordAndShouldSkip(2L, emptyList()))
    }

    @Test
    fun repeatedSongInSameSkipRunStopsEvenWhenOthersUntried() {
        val tracker = LocalUnavailableSkipTracker()
        val queue = listOf(1L, 2L, 3L)
        assertTrue(tracker.recordAndShouldSkip(1L, queue))
        assertFalse(tracker.recordAndShouldSkip(1L, queue))
    }

    @Test
    fun duplicateQueueIdsDoNotKeepSkipping() {
        val tracker = LocalUnavailableSkipTracker()
        assertTrue(tracker.recordAndShouldSkip(7L, listOf(7L, 7L, 8L)))
        assertFalse(tracker.recordAndShouldSkip(8L, listOf(7L, 7L, 8L)))
    }

    @Test
    fun resetStartsANewSkipRun() {
        val tracker = LocalUnavailableSkipTracker()
        assertFalse(tracker.recordAndShouldSkip(1L, listOf(1L)))
        tracker.reset()
        assertTrue(tracker.recordAndShouldSkip(1L, listOf(1L, 2L)))
    }

    @Test
    fun promptsAskToRescanOrReauthorize() {
        assertEquals("文件不可用，请重新扫描或重新授权", LocalPlaybackMessages.UNAVAILABLE)
        assertEquals("《夜曲》文件不可用，已自动跳过", LocalPlaybackMessages.skipped("夜曲"))
    }
}
