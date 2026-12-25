package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPlaybackPolicyTest {
    private val mediaAuthority = "media"
    private val tree = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
    private val downloadTree = "content://com.android.externalstorage.documents/tree/primary%3ADownload"
    private val document =
        "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FCD1%2F01.mp3"

    @Test
    fun contentUriAcceptsOnlyMediaStoreOrAuthorizedSafDocument() {
        assertTrue(
            LocalPlaybackPolicy.canPlay(
                "content://media/external/audio/media/42",
                mediaAuthority,
                emptyList(),
            ) { false },
        )
        assertTrue(LocalPlaybackPolicy.canPlay(document, mediaAuthority, listOf(tree)) { false })
        assertFalse(LocalPlaybackPolicy.canPlay(document, mediaAuthority, emptyList()) { false })
        assertFalse(LocalPlaybackPolicy.canPlay(document, mediaAuthority, listOf(downloadTree)) { false })
        assertFalse(
            LocalPlaybackPolicy.canPlay(
                "content://com.example.provider/audio/1",
                mediaAuthority,
                listOf(tree),
            ) { false },
        )
        assertFalse(
            LocalPlaybackPolicy.canPlay(
                "content://com.android.externalstorage.documents/document/primary%3AMusic%2F01.mp3",
                mediaAuthority,
                listOf(tree),
            ) { false },
        )
        assertFalse(LocalPlaybackPolicy.canPlay(tree, mediaAuthority, listOf(tree)) { false })
    }

    @Test
    fun fileUriNeedsDownloadIndexAndOtherSchemesAreRejected() {
        val fileUri = "file:///sdcard/Download/a.mp3"
        assertTrue(LocalPlaybackPolicy.canPlay(fileUri, mediaAuthority, emptyList()) { it == fileUri })
        assertFalse(LocalPlaybackPolicy.canPlay(fileUri, mediaAuthority, emptyList()) { false })
        assertFalse(LocalPlaybackPolicy.canPlay("https://example.com/a.mp3", mediaAuthority, listOf(tree)) { true })
        assertFalse(LocalPlaybackPolicy.canPlay("", mediaAuthority, listOf(tree)) { true })
    }

    @Test
    fun unreadableLocalDocumentsProbesOnlySafLocalSongs() {
        val probed = mutableListOf<String>()
        val songs =
            listOf(
                Song(id = 1L, name = "A", artist = "B", platform = MusicPlatform.Local, sourceId = document),
                Song(
                    id = 2L,
                    name = "B",
                    artist = "B",
                    platform = MusicPlatform.Local,
                    sourceId = "content://media/external/audio/media/7",
                ),
                Song(id = 3L, name = "C", artist = "B", platform = MusicPlatform.Local, sourceId = "file:///sdcard/a.mp3"),
                Song(id = 4L, name = "D", artist = "B", platform = MusicPlatform.Netease, sourceId = "wy"),
                Song(id = 5L, name = "E", artist = "B", platform = MusicPlatform.Local, sourceId = document),
            )
        val unreadable =
            LocalPlaybackPolicy.unreadableLocalDocuments(songs) { documentUri ->
                probed += documentUri
                false
            }

        assertEquals(listOf(document), probed)
        assertEquals(setOf(document), unreadable)
        assertTrue(LocalPlaybackPolicy.unreadableLocalDocuments(songs) { true }.isEmpty())
    }
}
