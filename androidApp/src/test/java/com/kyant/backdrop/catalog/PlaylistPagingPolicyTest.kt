package com.kyant.backdrop.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistPagingPolicyTest {
    @Test
    fun eightHundredTrackIdsAreSplitIntoThreeDetailBatches() {
        val ids = (1L..800L).toList()
        val batches = PlaylistPagingPolicy.chunks(ids)
        assertEquals(listOf(300, 300, 200), batches.map { it.size })
        assertEquals(ids, batches.flatten())
        assertEquals(800, batches.flatten().distinct().size)
    }

    @Test
    fun emptyTrackListProducesNoBatches() {
        assertTrue(PlaylistPagingPolicy.chunks(emptyList<Long>()).isEmpty())
    }

    @Test
    fun pagingStopsOnShortPageOrWhenServerRepeatsTheSamePage() {
        assertTrue(PlaylistPagingPolicy.shouldContinue(100, 100, 100))
        assertFalse("short page is the last page", PlaylistPagingPolicy.shouldContinue(37, 37, 100))
        assertFalse("server ignoring offset repeats ids", PlaylistPagingPolicy.shouldContinue(100, 0, 100))
    }
}
