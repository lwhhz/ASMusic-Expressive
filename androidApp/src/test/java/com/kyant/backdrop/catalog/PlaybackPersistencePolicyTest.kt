package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.PlaybackPersistencePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPersistencePolicyTest {
    @Test
    fun progressIsOnlyPersistedWhilePlayingAndAtInterval() {
        assertFalse(PlaybackPersistencePolicy.shouldPersistProgress(100_000L, 0L, false))
        assertTrue(PlaybackPersistencePolicy.shouldPersistProgress(100_000L, 0L, true))
        assertFalse(
            PlaybackPersistencePolicy.shouldPersistProgress(
                119_999L,
                100_000L,
                true,
            ),
        )
        assertTrue(
            PlaybackPersistencePolicy.shouldPersistProgress(
                120_000L,
                100_000L,
                true,
            ),
        )
    }

    @Test
    fun endOfTrackIsNormalizedToZero() {
        assertEquals(0L, PlaybackPersistencePolicy.normalizedPosition(-1L, 10_000L))
        assertEquals(8_999L, PlaybackPersistencePolicy.normalizedPosition(8_999L, 10_000L))
        assertEquals(0L, PlaybackPersistencePolicy.normalizedPosition(9_000L, 10_000L))
        assertEquals(0L, PlaybackPersistencePolicy.normalizedPosition(15_000L, 10_000L))
        assertEquals(1_500L, PlaybackPersistencePolicy.normalizedPosition(1_500L, 0L))
    }
}
