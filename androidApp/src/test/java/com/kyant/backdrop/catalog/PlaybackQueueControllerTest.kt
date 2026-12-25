package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.PlayMode
import com.kyant.backdrop.catalog.appstore.music.PlaybackQueueController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackQueueControllerTest {
    private fun controller(
        size: Int,
        index: Int,
        mode: PlayMode,
        random: (Int) -> Int = { 0 },
    ) = PlaybackQueueController(random).apply { reset(size, index, mode) }

    @Test fun emptyQueueNeverMovesOrThrows() {
        for (mode in PlayMode.entries) {
            val c = controller(0, 99, mode)
            assertNull(c.onTrackEnded())
            assertNull(c.skipNext())
            assertNull(c.skipPrevious())
            assertNull(c.peekNextIndex())
            assertFalse(c.select(0))
            assertEquals(0, c.currentIndex)
        }
    }

    @Test fun singleTrackLoopAllAndShuffleReplayDirectly() {
        val loop = controller(1, 0, PlayMode.LoopAll)
        assertEquals(0, loop.onTrackEnded())
        assertEquals(0, loop.onTrackEnded())
        assertEquals(0, loop.currentIndex)

        val shuffle = controller(1, 0, PlayMode.Shuffle)
        assertEquals(0, shuffle.onTrackEnded())
        assertEquals(0, shuffle.currentIndex)
        assertNull(shuffle.peekNextIndex())
    }

    @Test fun singleTrackSequentialStopsAtEnd() {
        val c = controller(1, 0, PlayMode.Sequential)
        assertNull(c.onTrackEnded())
        assertEquals(0, c.currentIndex)
        assertEquals(0, c.skipPrevious())
        assertNull(c.skipNext())
    }

    @Test fun sequentialWalksForwardAndStopsOnLastWithoutWrappingEnd() {
        val c = controller(3, 0, PlayMode.Sequential)
        assertEquals(1, c.onTrackEnded())
        assertEquals(2, c.onTrackEnded())
        assertNull(c.onTrackEnded())
        assertEquals(2, c.currentIndex)
        assertNull(c.skipNext())
        assertEquals(1, c.skipPrevious())
        assertEquals(0, c.skipPrevious())
        assertEquals(2, c.skipPrevious()) // manual previous wraps safely
    }

    @Test fun repeatOneReplaysOnTrackEndButManualNextStillAdvances() {
        val c = controller(3, 1, PlayMode.RepeatOne)
        assertEquals(1, c.onTrackEnded())
        assertEquals(1, c.currentIndex)
        assertEquals(2, c.skipNext())
        assertEquals(0, c.skipNext())
        assertNull(c.peekNextIndex())
    }

    @Test fun loopAllWrapsAtLastAndBoundaryNeverExceedsRange() {
        val c = controller(3, 2, PlayMode.LoopAll)
        assertEquals(0, c.onTrackEnded())
        assertEquals(1, c.onTrackEnded())
        assertEquals(2, c.onTrackEnded())
        assertEquals(0, c.peekNextIndex())
        assertEquals(0, c.skipNext())
        assertEquals(0, c.currentIndex)
        assertEquals(2, c.skipPrevious())
        assertFalse(c.select(-1))
        assertFalse(c.select(3))
        assertEquals(2, c.currentIndex)
    }

    @Test fun shuffleFollowsStableOrderAndPreviousBacktracksActualHistory() {
        // random=0 gives order [0, 2, 3, 1] for size 4 starting at 0.
        val c = controller(4, 0, PlayMode.Shuffle)
        assertEquals(2, c.peekNextIndex())
        assertEquals(2, c.onTrackEnded())
        assertEquals(3, c.onTrackEnded())
        assertEquals(1, c.onTrackEnded())
        assertEquals(0, c.onTrackEnded())
        assertEquals(1, c.skipPrevious())
        assertEquals(3, c.skipPrevious())
        assertEquals(2, c.skipPrevious())
        assertEquals(0, c.skipPrevious())
    }

    @Test fun shuffleManualSelectAlignsCursorAndKeepsHistory() {
        val c = controller(4, 0, PlayMode.Shuffle) // order [0, 2, 3, 1]
        assertTrue(c.select(3))
        assertEquals(3, c.currentIndex)
        assertEquals(1, c.peekNextIndex()) // moves to position after 3 in shuffled order
        assertEquals(1, c.skipNext())
        assertEquals(3, c.skipPrevious())
        assertEquals(0, c.skipPrevious()) // initial play is still in history
        assertEquals(2, c.skipNext()) // moving forward follows the shuffled order from 0
    }

    @Test fun modeSwitchRebuildsShuffleOrderFromCurrentTrack() {
        val c = controller(4, 2, PlayMode.Sequential)
        c.setMode(PlayMode.Shuffle)
        assertEquals(2, c.currentIndex)
        assertEquals(1, c.skipNext())
        c.setMode(PlayMode.LoopAll)
        assertEquals(2, c.skipNext())
        assertEquals(3, c.skipNext())
        assertEquals(0, c.skipNext())
    }

    @Test fun resetClampsIndexAndClearsShuffleHistory() {
        val c = controller(4, 99, PlayMode.Shuffle)
        // reset clamps and rebuilds, with start=3 and rest shuffled by random=0: [3,1,0,2]
        assertEquals(3, c.currentIndex)
        assertEquals(1, c.skipNext())
        c.reset(2, -5, PlayMode.Sequential)
        assertEquals(0, c.currentIndex)
        assertEquals(1, c.onTrackEnded())
        assertNull(c.onTrackEnded())
        c.reset(3, 2, PlayMode.LoopAll)
        assertEquals(0, c.skipNext())
    }
}
