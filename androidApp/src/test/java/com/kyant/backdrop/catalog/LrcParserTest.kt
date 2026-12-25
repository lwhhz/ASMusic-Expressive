package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.LrcParser
import com.kyant.backdrop.catalog.appstore.music.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {
    @Test
    fun oneLineWithMultipleTimestampsExpandsAndSorts() {
        val lines =
            LrcParser.parse(
                """
                [ti:Multiple Tags]
                [00:10.00][00:05.50]Hello
                [00:20.000]World
                """.trimIndent(),
            )

        assertEquals(listOf(5500L, 10_000L, 20_000L), lines.map { it.timeMs })
        assertEquals(listOf("Hello", "Hello", "World"), lines.map { it.text })
    }

    @Test
    fun singleTwoAndThreeDigitFractionsAndColonSeparatorParse() {
        val lines =
            LrcParser.parse(
                """
                [01:02.5]one
                [01:02.50]two
                [01:02.500]three
                [01:02:50]four
                """.trimIndent(),
            )

        assertEquals(4, lines.size)
        assertTrue(lines.all { it.timeMs == 62_500L })
        assertEquals(listOf("one", "two", "three", "four"), lines.map { it.text })
    }

    @Test
    fun positiveOffsetMovesLyricsAndWordsEarlier() {
        val lines =
            LrcParser.parse(
                """
                [offset:500]
                [00:10.00]Earlier
                [00:12.00]<00:12.00>Hid<00:12.40>den<00:13.00>
                """.trimIndent(),
            )

        assertEquals(9500L, lines[0].timeMs)
        assertEquals(11_500L, lines[1].timeMs)
        assertEquals("Hidden", lines[1].text)
        assertEquals(listOf(11_500L, 11_900L), lines[1].words.map { it.timeMs })
    }

    @Test
    fun negativeOffsetMovesLyricsLater() {
        val lines = LrcParser.parse("[offset:-250]\n[00:01.00]Later")
        assertEquals(1250L, lines.single().timeMs)
    }

    @Test
    fun enhancedLrcExtractsWordTimingsAndStripsTags() {
        val lines = LrcParser.parse("[00:01.00]<00:01.00>Hello <00:01.40>world<00:02.00>")

        val line = lines.single()
        assertEquals(1000L, line.timeMs)
        assertEquals("Hello world", line.text)
        assertEquals(listOf("Hello ", "world"), line.words.map { it.text })
        assertEquals(listOf(1000L, 1400L), line.words.map { it.timeMs })
        assertEquals(listOf(400L, 600L), line.words.map { it.durationMs })
    }

    @Test
    fun tagOnlyEnhancedLineIsIgnored() {
        assertTrue(LrcParser.parse("[00:05.00]<00:05.00>").isEmpty())
    }

    @Test
    fun multilingualAndRomajiCorpusParsesWithBomAndCrlf() {
        val corpus =
            "\uFEFF[ti:夜に駆ける]\r\n" +
                "[ar:YOASOBI]\r\n" +
                "[al:THE BOOK]\r\n" +
                "[length:04:21]\r\n" +
                "[00:00.00]夜に駆ける\r\n" +
                "[00:00.00]Yoru ni kakeru\r\n" +
                "[00:00.00]奔向夜晚\r\n" +
                "[00:03.20]沈むように溶けてゆくように\r\n" +
                "[00:03.20]Shizumu you ni tokete yuku you ni\r\n" +
                "[00:03.20]像要沉没般 像要融化般\r\n"

        val lines = LrcParser.parse(corpus)

        assertEquals(6, lines.size)
        assertEquals(listOf(0L, 0L, 0L, 3200L, 3200L, 3200L), lines.map { it.timeMs })
        assertEquals(
            listOf(
                "夜に駆ける",
                "Yoru ni kakeru",
                "奔向夜晚",
                "沈むように溶けてゆくように",
                "Shizumu you ni tokete yuku you ni",
                "像要沉没般 像要融化般",
            ),
            lines.map { it.text },
        )
    }

    @Test
    fun translationMatcherHandlesMultiTimestampLyrics() {
        val main = parseLrc("[00:10.00][01:10.00]Hello")
        val translated =
            withTranslations(
                main,
                "[00:10.00][01:10.00]你好",
            )

        assertEquals(listOf(10_000L, 70_000L), translated.map { it.timeMs })
        assertEquals(listOf("你好", "你好"), translated.map { it.translation })
    }

    @Test
    fun parserMatchesExistingParseLrcWrapper() {
        val raw = "[00:01.00][00:02.00]Line\n[00:03.00]Next"
        assertEquals(
            listOf(
                LyricLine(1000L, "Line"),
                LyricLine(2000L, "Line"),
                LyricLine(3000L, "Next"),
            ),
            parseLrc(raw),
        )
    }
}
