package com.kyant.backdrop.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackEndHandlerTest {
    private class Recorder {
        var finished = 0
        var queueEmpty = 0
        var sequentialEnd = 0
        var replay = 0
        val advanced = mutableListOf<Int>()
    }

    private fun handler(
        recorder: Recorder,
        queueSize: Int = 3,
        queueIndex: Int = 1,
        nextIndex: Int? = 2,
        heartMode: Boolean = false,
        advanceHeart: () -> Boolean = { false },
        onNextIndex: () -> Unit = {},
    ): TrackEndHandler =
        TrackEndHandler(
            queueSize = { queueSize },
            queueIndex = { queueIndex },
            nextIndex = {
                onNextIndex()
                nextIndex
            },
            onTrackFinished = { recorder.finished++ },
            onQueueEmpty = { recorder.queueEmpty++ },
            onSequentialEnd = { recorder.sequentialEnd++ },
            onReplaySameTrack = { recorder.replay++ },
            onAdvance = { recorder.advanced += it },
            heartMode = { heartMode },
            advanceHeart = advanceHeart,
        )

    @Test
    fun heartModeAdvancesStreamBeforeTouchingNormalQueue() {
        val recorder = Recorder()
        var heartAdvanced = 0
        var touchedQueue = false
        val handler =
            handler(
                recorder = recorder,
                heartMode = true,
                advanceHeart = {
                    heartAdvanced++
                    true
                },
                onNextIndex = { touchedQueue = true },
            )

        handler.onTrackEnded()

        assertEquals(1, recorder.finished)
        assertEquals(1, heartAdvanced)
        assertFalse(touchedQueue)
        assertTrue(recorder.advanced.isEmpty())
        assertEquals(0, recorder.replay)
        assertEquals(0, recorder.sequentialEnd)
    }

    @Test
    fun heartModeFallsBackToNormalQueueWhenStreamUnavailable() {
        val recorder = Recorder()
        var heartAdvanced = 0
        val handler =
            handler(
                recorder = recorder,
                heartMode = true,
                advanceHeart = {
                    heartAdvanced++
                    false
                },
            )

        handler.onTrackEnded()

        assertEquals(1, recorder.finished)
        assertEquals(1, heartAdvanced)
        assertEquals(listOf(2), recorder.advanced)
    }

    @Test
    fun normalPlaybackDoesNotTouchHeartStream() {
        val recorder = Recorder()
        var heartAdvanced = 0
        val handler =
            handler(
                recorder = recorder,
                heartMode = false,
                advanceHeart = {
                    heartAdvanced++
                    true
                },
            )

        handler.onTrackEnded()

        assertEquals(0, heartAdvanced)
        assertEquals(listOf(2), recorder.advanced)
    }
}
