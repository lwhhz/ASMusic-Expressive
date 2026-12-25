package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.PlayMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrefetchPolicyTest {
    @Test
    fun sequentialLastTrackHasNoPrefetch() {
        assertNull(PrefetchPolicy.nextIndex(PlayMode.Sequential, 3, 2, null))
        assertEquals(1, PrefetchPolicy.nextIndex(PlayMode.Sequential, 3, 0, null))
    }

    @Test
    fun loopAllWrapsButRepeatOneDoesNotPrefetch() {
        assertEquals(0, PrefetchPolicy.nextIndex(PlayMode.LoopAll, 3, 2, null))
        assertNull(PrefetchPolicy.nextIndex(PlayMode.RepeatOne, 3, 1, null))
        assertNull(PrefetchPolicy.nextIndex(PlayMode.Sequential, 1, 0, null))
    }

    @Test
    fun shufflePrefetchUsesPlannedIndex() {
        assertEquals(2, PrefetchPolicy.nextIndex(PlayMode.Shuffle, 4, 1, 2))
        assertNull("planned index equal to current is ignored", PrefetchPolicy.nextIndex(PlayMode.Shuffle, 4, 1, 1))
        assertNull("out-of-range planned index is ignored", PrefetchPolicy.nextIndex(PlayMode.Shuffle, 4, 1, 9))
    }

    @Test
    fun shufflePickNeverReturnsCurrent() {
        assertEquals(0, PrefetchPolicy.pickShuffleIndex(4, 1) { 0 })
        // If the random source keeps returning the current index, fall back to the next one.
        assertEquals(2, PrefetchPolicy.pickShuffleIndex(4, 1) { 1 })
        assertNotEquals(1, PrefetchPolicy.pickShuffleIndex(4, 1) { 1 })
        assertEquals(2, PrefetchPolicy.pickShuffleIndex(3, 1) { 1 })
        assertNull(PrefetchPolicy.pickShuffleIndex(1, 0) { 0 })
    }
}
