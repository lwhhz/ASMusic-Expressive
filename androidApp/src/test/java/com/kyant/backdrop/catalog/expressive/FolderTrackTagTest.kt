package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.FolderAudioEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderTrackTagTest {
    private val entry =
        FolderAudioEntry(
            documentUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2F01.flac",
            displayName = "01 - 文件名歌手 - 文件名标题.flac",
            relativePath = "Music/01.flac",
            relativeDirectory = "Music",
            sizeBytes = 2048L,
            lastModified = 999L,
            trackNumber = 1,
            parsedTitle = "文件名标题",
            parsedArtist = "文件名歌手",
        )

    @Test
    fun embeddedFolderTagCarriesAllMetadataAndOverridesParsedName() {
        val tags =
            FolderTrackTags(
                title = "内嵌标题",
                artist = "内嵌歌手",
                album = "专辑",
                durationMs = 123_000L,
                bitrateKbps = 900,
                trackNumber = 5,
                albumArtist = "专辑歌手",
                trackTotal = 10,
                discNumber = 2,
                discTotal = 2,
                year = 2023,
                genre = "民谣",
                composer = "作曲",
                lyricist = "作词",
                comment = "说明",
                isrc = "ISRC",
                bpm = 96,
                hasEmbeddedArtwork = true,
                hasEmbeddedLyrics = true,
                fromEmbeddedTag = true,
            )
        val song = FolderTrackMapper.toSong(entry, tags)
        assertEquals("内嵌标题", song.name)
        assertEquals("内嵌歌手", song.artist)
        assertEquals("专辑", song.album)
        assertEquals("专辑歌手", song.albumArtist)
        assertEquals(5, song.trackNo)
        assertEquals(10, song.trackTotal)
        assertEquals(2, song.discNo)
        assertEquals(2, song.discTotal)
        assertEquals(2023, song.year)
        assertEquals("民谣", song.genre)
        assertEquals("作曲", song.composer)
        assertEquals("作词", song.lyricist)
        assertEquals("说明", song.localComment)
        assertEquals("ISRC", song.isrc)
        assertEquals(96, song.bpm)
        assertEquals(123_000L, song.durationMs)
        assertEquals(900, song.bitrateKbps)
        assertEquals(999L, song.localFileModifiedMs)
        assertEquals("embedded", song.localTagSource)
        assertTrue(song.hasEmbeddedArtwork)
        assertTrue(song.hasEmbeddedLyrics)
        assertEquals(entry.documentUri, song.sourceId)
    }

    @Test
    fun missingFolderTagsFallBackToFileNameWithoutEmbeddedFlags() {
        val song = FolderTrackMapper.toSong(entry, null)
        assertEquals("文件名标题", song.name)
        assertEquals("文件名歌手", song.artist)
        assertFalse(song.hasEmbeddedArtwork)
        assertFalse(song.hasEmbeddedLyrics)
        assertEquals("filename", song.localTagSource)
        assertEquals(5, FolderTrackMapper.parseTrackNumber("05/12"))
        assertEquals(null, FolderTrackMapper.parseTrackNumber("0"))
        assertEquals(null, FolderTrackMapper.parseTrackNumber("abc"))
    }
}
