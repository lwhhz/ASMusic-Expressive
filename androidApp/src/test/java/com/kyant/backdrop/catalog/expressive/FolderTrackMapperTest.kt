package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.FolderAudioEntry
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderTrackMapperTest {
    private val documentUri =
        "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FCD1%2F01.mp3"

    private fun entry(
        parsedTitle: String = "旧标题",
        parsedArtist: String? = "旧歌手",
        trackNumber: Int? = 2,
        sizeBytes: Long = 4096L,
    ) = FolderAudioEntry(
        documentUri = documentUri,
        displayName = "02 - 旧歌手 - 旧标题.mp3",
        relativePath = "CD1/02 - 旧歌手 - 旧标题.mp3",
        relativeDirectory = "CD1",
        sizeBytes = sizeBytes,
        lastModified = 1234L,
        trackNumber = trackNumber,
        parsedTitle = parsedTitle,
        parsedArtist = parsedArtist,
    )

    @Test
    fun mapperUsesTagsWhenPresentAndKeepsLocalIdentity() {
        val song =
            FolderTrackMapper.toSong(
                entry(),
                FolderTrackTags(
                    title = " 夜航信号 ",
                    artist = "林间电台",
                    album = " 夜色 ",
                    durationMs = 213_000L,
                    bitrateKbps = 320,
                    trackNumber = 7,
                ),
            )
        assertEquals(syntheticSongId(MusicPlatform.Local, documentUri), song.id)
        assertEquals(MusicPlatform.Local, song.platform)
        assertEquals(documentUri, song.sourceId)
        assertEquals("夜航信号", song.name)
        assertEquals("林间电台", song.artist)
        assertEquals("夜色", song.album)
        assertEquals(213_000L, song.durationMs)
        assertEquals(7, song.trackNo)
        assertEquals(320, song.bitrateKbps)
        assertEquals(4096L, song.sizeBytes)
        assertEquals("", song.genre)
    }

    @Test
    fun mapperFallsBackToFileNameWhenTagsMissingOrBlank() {
        val withoutTags = FolderTrackMapper.toSong(entry(), null)
        assertEquals("旧标题", withoutTags.name)
        assertEquals("旧歌手", withoutTags.artist)
        assertEquals("", withoutTags.album)
        assertEquals(2, withoutTags.trackNo)
        assertEquals(0L, withoutTags.durationMs)
        assertEquals(0, withoutTags.bitrateKbps)

        val blankTags =
            FolderTrackMapper.toSong(
                entry(parsedTitle = "慢速环线", parsedArtist = null, trackNumber = null),
                FolderTrackTags(title = "  ", artist = " ", album = "", trackNumber = null),
            )
        assertEquals("慢速环线", blankTags.name)
        assertEquals("未知艺人", blankTags.artist)
        assertEquals(1, blankTags.trackNo)
        assertEquals(documentUri, blankTags.sourceId)
    }

    @Test
    fun parseTrackNumberHandlesCommonTagFormats() {
        assertEquals(3, FolderTrackMapper.parseTrackNumber("3/12"))
        assertEquals(3, FolderTrackMapper.parseTrackNumber("03"))
        assertEquals(5, FolderTrackMapper.parseTrackNumber(" 5 "))
        assertNull(FolderTrackMapper.parseTrackNumber("0"))
        assertNull(FolderTrackMapper.parseTrackNumber("-1"))
        assertNull(FolderTrackMapper.parseTrackNumber("abc"))
        assertNull(FolderTrackMapper.parseTrackNumber(""))
        assertNull(FolderTrackMapper.parseTrackNumber(null))
    }
}
