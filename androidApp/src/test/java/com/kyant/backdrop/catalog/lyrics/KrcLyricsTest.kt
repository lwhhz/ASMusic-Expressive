package com.kyant.backdrop.catalog.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

class KrcLyricsTest {
    private val key =
        byteArrayOf(0x40, 0x47, 0x61, 0x77, 0x5E, 0x32, 0x74, 0x47, 0x51, 0x36, 0x31, 0x2D, 0xCE.toByte(), 0xD2.toByte(), 0x6E, 0x69)

    private fun encodeKrc(
        text: String,
        bom: Boolean = false,
    ): String {
        val body =
            (if (bom) byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) else byteArrayOf(0)) +
                text.toByteArray(Charsets.UTF_8)
        val deflater = Deflater()
        deflater.setInput(body)
        deflater.finish()
        val compressed = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buffer)
            compressed.write(buffer, 0, n)
        }
        deflater.end()
        val payload = compressed.toByteArray()
        val raw = ByteArrayOutputStream()
        raw.write("krc1".toByteArray(Charsets.US_ASCII))
        for (i in payload.indices) {
            raw.write((payload[i].toInt() xor key[i % key.size].toInt()).toByte().toInt())
        }
        return Base64Codec.encode(raw.toByteArray())
    }

    @Test
    fun decodesKrcAndParsesLineAndWordOffsets() {
        val text =
            """
            [ti:Demo]
            [0,2000]<0,400,0>你<400,400,0>好<800,1200,0>呀
            [2000,1000]普通行
            """.trimIndent()
        val encoded = encodeKrc(text)
        assertEquals(text, KrcLyrics.decodeKrc(encoded))
        val lines = KrcLyrics.parse(text)
        assertEquals(2, lines.size)
        assertEquals("你好呀", lines[0].text)
        assertEquals(listOf(0L, 400L, 800L), lines[0].words.map { it.timeMs })
        assertEquals(1200L, lines[0].words[2].durationMs)
        assertEquals(2000L, lines[1].timeMs)
        assertEquals("普通行", lines[1].text)
        assertTrue(lines[1].words.isEmpty())
    }

    @Test
    fun decodesKrcWithUtf8BomAndRejectsGarbage() {
        val text = "[100,500]<0,200,0>A<200,300,0>B"
        assertEquals(text, KrcLyrics.decodeKrc(encodeKrc(text, bom = true)))
        assertNull(KrcLyrics.decodeKrc(""))
        assertNull(KrcLyrics.decodeKrc("a3JjMQ=="))
        assertNull(KrcLyrics.decodeKrc("!!!not-base64!!!"))
    }

    @Test
    fun contentTypeTwoTreatsContentAsBase64PlainLrc() {
        val lrc = "[00:03.00]Hello\n[00:04.50]World"
        val lines = KrcLyrics.decodeAndParse(Base64Codec.encodeText(lrc), contentType = 2)
        assertEquals(2, lines.size)
        assertEquals(3000L, lines[0].timeMs)
        assertEquals("Hello", lines[0].text)
        assertEquals(4500L, lines[1].timeMs)
        assertTrue(lines[0].words.isEmpty())
    }

    @Test
    fun fallsBackToEnhancedLrcWhenThereAreNoKrcLines() {
        val lrc = "[00:01.00]Hello\n[00:02.00]World"
        val lines = KrcLyrics.parse(lrc)
        assertEquals(2, lines.size)
        assertEquals("World", lines[1].text)
    }
}
