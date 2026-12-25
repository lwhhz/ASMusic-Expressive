package com.kyant.backdrop.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeLogLimiterTest {
    @Test
    fun longLineIsTruncatedWithinLimit() {
        val limiter = NodeLogLimiter(maxLinesPerWindow = 30, windowMs = 1000L, maxLineChars = 1024)
        val lines = limiter.accept("x".repeat(5000), 0L)
        assertEquals(1, lines.size)
        assertTrue(lines[0].length <= 1024)
        assertTrue(lines[0].endsWith("…[truncated]"))
    }

    @Test
    fun perWindowQuotaDropsOverflowAndSummarizesNextWindow() {
        val limiter = NodeLogLimiter(maxLinesPerWindow = 30, windowMs = 1000L, maxLineChars = 1024)
        var emitted = 0
        for (i in 0 until 35) {
            emitted += limiter.accept("line-$i", 1000L).size
        }
        assertEquals(30, emitted)
        val nextWindow = limiter.accept("next-line", 2000L)
        assertEquals(2, nextWindow.size)
        assertEquals("[node-log] dropped 5 lines", nextWindow[0])
        assertEquals("next-line", nextWindow[1])
    }

    @Test
    fun normalLinesPassThroughWithoutDropSummary() {
        val limiter = NodeLogLimiter(maxLinesPerWindow = 2, windowMs = 1000L, maxLineChars = 1024)
        assertEquals(listOf("a", "b"), limiter.accept("a", 0L) + limiter.accept("b", 10L))
        assertEquals(listOf("c"), limiter.accept("c", 1000L))
    }
}
