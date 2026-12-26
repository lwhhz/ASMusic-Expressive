package com.kyant.backdrop.catalog.expressive

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTagEditRefreshTest {
    private val uri = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/song.flac"
    private val otherUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/other.mp3"

    private fun song(
        sourceId: String = uri,
        name: String = "旧标题",
    ) = Song(
        id = 7L,
        name = name,
        artist = "旧歌手",
        album = "旧专辑",
        coverUrl = "local-online-cover:$sourceId",
        platform = MusicPlatform.Local,
        sourceId = sourceId,
        downloaded = false,
        localFolder = "Music/Albums",
        localVolumeId = "primary",
    )

    @Test
    fun refreshedFolderTagsReplaceMetadataAndKeepPlaylistIdentity() {
        val old = song()
        val tags =
            FolderTrackTags(
                title = "新标题",
                artist = "新歌手",
                album = "新专辑",
                durationMs = 245_000L,
                bitrateKbps = 960,
                trackNumber = 3,
                albumArtist = "专辑歌手",
                trackTotal = 12,
                discNumber = 1,
                discTotal = 2,
                year = 2024,
                genre = "Pop",
                composer = "作曲",
                lyricist = "作词",
                comment = "备注",
                isrc = "ISRC123",
                bpm = 118,
                hasEmbeddedArtwork = true,
                hasEmbeddedLyrics = true,
                fromEmbeddedTag = true,
            )
        val updated = applyRefreshedFolderTags(old, tags, LocalFileFingerprint(8_000_000L, 1_700_000_000_000L))
        assertEquals(7L, updated.id)
        assertEquals(MusicPlatform.Local, updated.platform)
        assertEquals(uri, updated.sourceId)
        assertEquals("Music/Albums", updated.localFolder)
        assertEquals("新标题", updated.name)
        assertEquals("新歌手", updated.artist)
        assertEquals("新专辑", updated.album)
        assertEquals(245_000L, updated.durationMs)
        assertEquals(960, updated.bitrateKbps)
        assertEquals(3, updated.trackNo)
        assertEquals("专辑歌手", updated.albumArtist)
        assertEquals(12, updated.trackTotal)
        assertEquals(1, updated.discNo)
        assertEquals(2, updated.discTotal)
        assertEquals(2024, updated.year)
        assertEquals("Pop", updated.genre)
        assertEquals("作曲", updated.composer)
        assertEquals("作词", updated.lyricist)
        assertEquals("备注", updated.localComment)
        assertEquals("ISRC123", updated.isrc)
        assertEquals(118, updated.bpm)
        assertEquals("embedded", updated.localTagSource)
        assertTrue(updated.hasEmbeddedArtwork)
        assertTrue(updated.hasEmbeddedLyrics)
        assertEquals(8_000_000L, updated.sizeBytes)
        assertEquals(1_700_000_000_000L, updated.localFileModifiedMs)
        // 新标签有内嵌封面时清掉旧的在线封面回退。
        assertNull(updated.coverUrl)
    }

    @Test
    fun missingOrReadFailureKeepsOldMetadataButUpdatesFingerprint() {
        val old = song()
        val updated = applyRefreshedFolderTags(old, null, LocalFileFingerprint(123L, 456L))
        assertEquals(old.copy(sizeBytes = 123L, localFileModifiedMs = 456L), updated)
    }

    @Test
    fun noEmbeddedArtworkKeepsExistingCoverFallback() {
        val old = song()
        val tags = FolderTrackTags(title = "新标题", fromEmbeddedTag = true, hasEmbeddedArtwork = false)
        val updated = applyRefreshedFolderTags(old, tags, LocalFileFingerprint(1L, 2L))
        assertEquals(old.coverUrl, updated.coverUrl)
        assertEquals("旧歌手", updated.artist)
        assertEquals("", updated.album)
    }

    @Test
    fun onlyMatchingUriInFolderPlaylistIsReplaced() {
        val first = song()
        val second = song(sourceId = otherUri, name = "第二首")
        val tags = FolderTrackTags(title = "已编辑", fromEmbeddedTag = true)
        val updated = refreshFolderSongInPlaylist(listOf(first, second), uri, tags, LocalFileFingerprint(10L, 20L))
        assertEquals("已编辑", updated?.get(0)?.name)
        assertEquals("第二首", updated?.get(1)?.name)
        assertEquals(7L, updated?.get(0)?.id)
        assertNull(refreshFolderSongInPlaylist(listOf(first), otherUri, tags, LocalFileFingerprint(10L, 20L)))
    }
}
