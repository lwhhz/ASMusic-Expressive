package com.kyant.backdrop.catalog.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TtmlParserTest {
    @Test
    fun parsesTtmlSpansTranslationAndSkipsBackgroundVocals() {
        val ttml =
            """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
            <body dur="04:25.541"><div begin="00:29.231" end="04:25.541">
            <p begin="00:29.231" end="00:32.723" ttm:agent="v1" itunes:key="L1"><span begin="00:29.231" end="00:29.692">故</span><span begin="00:29.692" end="00:30.057">事</span><span begin="00:30.057" end="00:30.472">的</span><span ttm:role="x-bg" begin="00:30.500" end="00:31.000"><span begin="00:30.500" end="00:31.000">和声</span></span></p>
            <p begin="00:32.723" end="00:36.238">Plain &amp; line</p>
            <p begin="00:29.231" end="00:32.723" ttm:role="x-translation">故事的小黄花</p>
            </div></body></tt>
            """.trimIndent()
        val lines = TtmlParser.parse(ttml)
        assertEquals(2, lines.size)
        assertEquals(29_231L, lines[0].timeMs)
        assertEquals("故事的", lines[0].text)
        assertEquals(3, lines[0].words.size)
        assertEquals(461L, lines[0].words[0].durationMs)
        assertEquals("故事的小黄花", lines[0].translation)
        assertEquals(32_723L, lines[1].timeMs)
        assertEquals("Plain & line", lines[1].text)
        assertNull(lines[1].translation)
        assertTrue(lines[1].words.isEmpty())
    }

    @Test
    fun parsesInlineTranslationSpanAndTimeFormats() {
        assertEquals(62_500L, TtmlParser.parseTimeMs("01:02.5"))
        assertEquals(3_723_456L, TtmlParser.parseTimeMs("01:02:03.456"))
        assertEquals(1_500L, TtmlParser.parseTimeMs("1.5s"))
        assertEquals(250L, TtmlParser.parseTimeMs("250ms"))
        val ttml =
            "<tt><body><p begin=\"00:01.000\" end=\"00:03.000\"><span begin=\"00:01.000\" end=\"00:01.500\">Hi</span><span begin=\"00:01.500\" end=\"00:02.000\">!</span><span ttm:role=\"x-translation\">嗨！</span></p></body></tt>"
        val lines = TtmlParser.parse(ttml)
        assertEquals(1, lines.size)
        assertEquals("Hi!", lines[0].text)
        assertEquals(500L, lines[0].words[0].durationMs)
        assertEquals("嗨！", lines[0].translation)
    }
}
