package com.kyant.backdrop.catalog.tags

import com.kyant.backdrop.catalog.LocalSidecarLyrics
import com.kyant.backdrop.catalog.expressive.LocalOnlineCover
import com.kyant.backdrop.catalog.expressive.parseLocalLyricLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTagDataTest {
    @Test
    fun parseNativeJsonKeepsFieldsAndDropsBlankValues() {
        val parsed =
            LocalTagData.parse(
                """
                {"title":"  夜航  ","artist":"","album":"专辑","albumArtist":"专辑歌手",
                 "genre":"流行","composer":"曲","lyricist":"词","comment":"备注","lyrics":"[00:01.00]你好",
                 "hasLyrics":true,"isrc":"ISRC","bpm":"128","date":"2024-05-01","year":"2024",
                 "trackNumber":"3","trackTotal":"12","discNumber":"2","discTotal":"2",
                 "durationMs":213000,"bitrateKbps":999,"sampleRateHz":48000,"channels":2,
                 "hasArtwork":true,"artworkMime":"image/jpeg","artworkSize":4096}
                """.trimIndent(),
            )!!
        assertEquals("夜航", parsed.title)
        assertNull(parsed.artist)
        assertEquals("专辑歌手", parsed.albumArtist)
        assertEquals("[00:01.00]你好", parsed.lyrics)
        assertEquals(128, parsed.bpm)
        assertEquals(2024, parsed.year)
        assertEquals(3, parsed.trackNumber)
        assertEquals(12, parsed.trackTotal)
        assertEquals(2, parsed.discNumber)
        assertEquals(213_000L, parsed.durationMs)
        assertEquals(999, parsed.bitrateKbps)
        assertEquals(48_000, parsed.sampleRateHz)
        assertEquals(2, parsed.channels)
        assertTrue(parsed.hasArtwork)
        assertTrue(parsed.hasLyrics)
        assertEquals("image/jpeg", parsed.artworkMime)
        assertEquals(4096, parsed.artworkSize)
    }

    @Test
    fun malformedOrEmptyNativeJsonDegradesToNull() {
        assertNull(LocalTagData.parse(null))
        assertNull(LocalTagData.parse(""))
        assertNull(LocalTagData.parse("not-json"))
        assertNotNull(LocalTagData.parse("{}"))
        assertFalse(LocalTagData.parse("{}")!!.hasLyrics)
        assertEquals(0, LocalTagData.parse("{\"trackNumber\":-3}")!!.trackNumber)
    }

    @Test
    fun snapshotJsonRoundTripOmitsHeavyLyricsAndKeepsFlags() {
        val original = LocalTagData(title = "标题", artist = "歌手", lyrics = "很长的歌词", hasLyrics = true, hasArtwork = true)
        val light = LocalTagData.fromJson(org.json.JSONObject(original.toJson(includeLyrics = false).toString()))
        assertEquals("标题", light.title)
        assertEquals("歌手", light.artist)
        assertNull(light.lyrics)
        assertTrue(light.hasLyrics)
        assertTrue(light.hasArtwork)
        assertEquals("1024:2000", localFileFingerprint(1024L, 2000L))
        assertEquals("0:0", localFileFingerprint(-1L, 0L))
    }

    @Test
    fun coverUrlRevisionChangesCacheIdentityAndStillParsesSourceUri() {
        val uri = "content://media/external_primary/audio/media/42"
        val first = LocalOnlineCover.urlFor("歌", "手", 1000L, uri, "10:20")
        val second = LocalOnlineCover.urlFor("歌", "手", 1000L, uri, "10:21")
        assertTrue(first != second)
        assertEquals(uri, LocalOnlineCover.sourceUri(first))
        assertEquals(uri, LocalOnlineCover.sourceUri(second))
        assertEquals("歌", LocalOnlineCover.parse(first)?.first)
    }

    @Test
    fun siblingLrcNameAndLocalLyricsParsing() {
        assertEquals("01 - 夜航.lrc", LocalSidecarLyrics.siblingLrcName("01 - 夜航.flac"))
        assertEquals("plain.lrc", LocalSidecarLyrics.siblingLrcName("plain"))
        val timed = parseLocalLyricLines("[00:01.00]第一句\n[00:03.50]第二句", 60_000L)
        assertEquals(2, timed.size)
        assertEquals(1000L, timed.first().timeMs)
        assertEquals("第一句", timed.first().text)
        val plain = parseLocalLyricLines("只有一行纯文本", 60_000L)
        assertEquals(1, plain.size)
        assertEquals("只有一行纯文本", plain.single().text)
        assertTrue(parseLocalLyricLines("  ", 1000L).isEmpty())
    }
}
