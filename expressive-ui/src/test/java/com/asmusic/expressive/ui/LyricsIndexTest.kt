package com.asmusic.expressive.ui

import com.asmusic.expressive.ui.design.LyricsIndex
import com.asmusic.expressive.ui.design.MotionPolicy
import com.asmusic.expressive.ui.port.LyricLineUi
import com.asmusic.expressive.ui.port.LyricWordUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsIndexTest {
    private val lines =
        listOf(
            LyricLineUi(1_000, "one"),
            LyricLineUi(3_000, "two"),
            LyricLineUi(3_000, "two-b"),
            LyricLineUi(8_500, "three"),
        )

    @Test
    fun emptyAndLeadingPositionsReturnMinusOne() {
        assertEquals(-1, LyricsIndex.currentLine(emptyList(), 5_000))
        assertEquals(-1, LyricsIndex.currentLine(lines, -1))
        assertEquals(-1, LyricsIndex.currentLine(lines, 999))
    }

    @Test
    fun exactBoundariesAndDuplicateTimestampsPickLastMatch() {
        assertEquals(0, LyricsIndex.currentLine(lines, 1_000))
        assertEquals(2, LyricsIndex.currentLine(lines, 3_000))
        assertEquals(3, LyricsIndex.currentLine(lines, 8_500))
    }

    @Test
    fun betweenAndAfterLines() {
        assertEquals(0, LyricsIndex.currentLine(lines, 2_999))
        assertEquals(2, LyricsIndex.currentLine(lines, 8_499))
        assertEquals(3, LyricsIndex.currentLine(lines, 600_000))
    }

    @Test
    fun largeTimelineStillFindsTheActiveLine() {
        val many = List(10_000) { LyricLineUi(it * 250L, "line-$it") }
        assertEquals(7_999, LyricsIndex.currentLine(many, 7_999 * 250L + 100))
        assertEquals(0, LyricsIndex.currentLine(many, 0))
    }

    @Test
    fun motionPolicyDisablesDecorativeMotionWhenReducedOrPaused() {
        assertTrue(MotionPolicy.useWavyProgress(isPlaying = true, reduceMotion = false))
        assertFalse(MotionPolicy.useWavyProgress(isPlaying = true, reduceMotion = true))
        assertFalse(MotionPolicy.useWavyProgress(isPlaying = false, reduceMotion = false))
        assertTrue(MotionPolicy.useBreathingArtwork(isPlaying = true, reduceMotion = false))
        assertFalse(MotionPolicy.useBreathingArtwork(isPlaying = true, reduceMotion = true))
        assertTrue(MotionPolicy.useAmllFluidBackground(reduceMotion = false))
        assertFalse(MotionPolicy.useAmllFluidBackground(reduceMotion = true))
    }

    @Test
    fun karaokeWordIndexFollowsWordStartsAndDegradesWithoutTimings() {
        val line =
            LyricLineUi(
                timeMs = 1_000,
                text = "Hello world",
                words =
                    listOf(
                        LyricWordUi(1_000, 400, "Hello "),
                        LyricWordUi(1_400, 600, "world"),
                    ),
            )
        assertTrue(LyricsIndex.hasUsableWords(line))
        assertEquals(-1, LyricsIndex.activeWordIndex(line, 999))
        assertEquals(0, LyricsIndex.activeWordIndex(line, 1_000))
        assertEquals(0, LyricsIndex.activeWordIndex(line, 1_399))
        assertEquals(1, LyricsIndex.activeWordIndex(line, 1_400))
        assertEquals(1, LyricsIndex.activeWordIndex(line, 9_000))

        val plain = LyricLineUi(1_000, "no timings")
        assertFalse(LyricsIndex.hasUsableWords(plain))
        assertEquals(-1, LyricsIndex.activeWordIndex(plain, 5_000))

        val mismatch = line.copy(text = "other text")
        assertFalse(LyricsIndex.hasUsableWords(mismatch))
    }
}
