package com.kyant.backdrop.catalog.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrcLyricsTest {
    @Test
    fun qrcBlockCipherMatchesKnownProtocolVector() {
        val cipher = "E5D94A70C91F702238E3DD4AEC7EC2A6"
        val bytes = ByteArray(8) { cipher.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        val plain = QrcCipher.decrypt(bytes)
        assertEquals("789c4d9a5baf56d7", plain.joinToString("") { "%02x".format(it) })
    }

    @Test
    fun qrcCipherRejectsMalformedHexWithoutThrowing() {
        assertNull(QrcCipher.decodeHexHexPayload(""))
        assertNull(QrcCipher.decodeHexHexPayload("zzzz"))
        assertNull(QrcCipher.decodeHexHexPayload("E5D94A"))
        assertNull(QrcCipher.decodeHexHexPayload("00".repeat(16)))
    }

    @Test
    fun base64CodecRoundTripsUtf8AndUrlSafeVariants() {
        val text = "晴天 Jay Chou\r\n"
        val encoded = Base64Codec.encodeText(text)
        assertEquals(text, Base64Codec.decodeText(encoded))
        assertTrue(encoded.contains("="))
        assertNotNull(Base64Codec.decodeText(encoded.replace('+', '-').replace('/', '_')))
        assertNull(Base64Codec.decodeText("!!!not-base64!!!"))
    }

    @Test
    fun qrcParserReadsXmlWrappedAbsoluteWordTimingsAndSkipsTags() {
        val raw =
            """
            <QrcInfos>
            <LyricInfo LyricCount="1">
            <Lyric_1 LyricType="1" LyricContent="[ti:晴天]
            [ar:周杰伦]
            [0,2250]晴(0,160)天(160,160) (320,160)-(480,160) (640,160)周(800,160)杰(960,160)伦(1120,160)
            [2250,1800]故(2250,390)事(2640,392)&amp;小(3032,448)黄(3480,922)花(4402,504)
            [5000,1000]Only Text Line
            "/>
            </LyricInfo>
            </QrcInfos>
            """.trimIndent()
        val lines = QrcParser.parse(raw)
        assertEquals(3, lines.size)
        assertEquals(0L, lines[0].timeMs)
        assertEquals(8, lines[0].words.size)
        assertEquals("晴天 - 周杰伦", lines[0].text)
        assertEquals(640L, lines[0].words[4].timeMs)
        assertEquals(160L, lines[0].words[4].durationMs)
        assertEquals(2250L, lines[1].words.first().timeMs)
        assertEquals("故事&小黄花", lines[1].text)
        assertEquals(390L, lines[1].words.first().durationMs)
        assertTrue(lines[2].words.isEmpty())
        assertEquals("Only Text Line", lines[2].text)
    }

    @Test
    fun qrcParserConvertsRelativeWordTimesAndFillsZeroDurationFromNextWord() {
        val raw = "[10000,3000]A(0,0)B(500,0)"
        val lines = QrcParser.parse(raw)
        assertEquals(1, lines.size)
        assertEquals(2, lines[0].words.size)
        assertEquals(10000L, lines[0].words[0].timeMs)
        assertEquals(500L, lines[0].words[0].durationMs)
        assertEquals(10500L, lines[0].words[1].timeMs)
        assertEquals(2500L, lines[0].words[1].durationMs)
        assertEquals("AB", lines[0].text)
    }

    @Test
    fun qqLyricsDecodesXmlEntitiesAndMergesTranslationPayload() {
        val originalText =
            "<Lyric_1 LyricType=\"1\" LyricContent=\"[0,1000]Hello(0,400) &amp;(400,200)World(600,400)\n" +
                "[2000,1000]Second(2000,500) Line(2500,500)\"/>"
        val translation = "[0,500]你好\n[2000,500]第二行"
        val lines = QqLyrics.parse(originalText, translation)
        assertEquals(2, lines.size)
        assertEquals("Hello &World", lines[0].text)
        assertEquals("你好", lines[0].translation)
        assertEquals("第二行", lines[1].translation)
        assertFalse(lines[1].words.isEmpty())
    }

    @Test
    fun enhancedLrcParsesInlineWordTimingsAndMultiTimestampPlainLines() {
        val enhanced =
            """
            [ti:Demo]
            [00:10.00]<00:10.00>Hello <00:10.50>world<00:11.25>!
            [00:20.00]Plain line
            [00:30.00][00:35.00]Repeat
            """.trimIndent()
        val lines = EnhancedLrcParser.parse(enhanced)
        assertEquals(4, lines.size)
        assertEquals("Hello world!", lines[0].text)
        assertEquals(listOf(10_000L, 10_500L, 11_250L), lines[0].words.map { it.timeMs })
        assertEquals(500L, lines[0].words[0].durationMs)
        assertEquals(750L, lines[0].words[1].durationMs)
        assertEquals(400L, lines[0].words[2].durationMs)
        assertTrue(lines[1].words.isEmpty())
        assertEquals(listOf(30_000L, 35_000L), listOf(lines[2].timeMs, lines[3].timeMs))
    }

    @Test
    fun qqPayloadFallsBackToBase64EncodedPlainLrc() {
        val lrc = "[00:01.00]Hello\n[00:02.00]World"
        val payload = Base64Codec.encodeText(lrc)
        val lines = QqLyrics.parse(payload)
        assertEquals(2, lines.size)
        assertEquals("Hello", lines[0].text)
        assertTrue(lines[0].words.isEmpty())
    }
}
