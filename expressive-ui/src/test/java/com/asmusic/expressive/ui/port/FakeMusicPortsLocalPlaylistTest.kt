package com.asmusic.expressive.ui.port

import com.asmusic.expressive.ui.registry.PlaylistOriginIds
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeMusicPortsLocalPlaylistTest {
    @Test
    fun fakeLibraryPortSupportsLocalPlaylistCrudLifecycle() =
        runBlocking {
            val seed = FakeMusicState()
            val library = fakePorts(seed).library

            val seeded = library.localPlaylists()
            assertEquals(1, seeded.size)
            assertEquals(PlaylistOriginIds.MANUAL, seeded.first().originId)
            assertEquals("local:9001", seeded.first().stableKey)

            assertNull(library.createLocalPlaylist("   "))
            val created = library.createLocalPlaylist(" 周末歌单 ")
            assertNotNull(created)
            assertEquals("周末歌单", created!!.title)
            assertEquals(PlaylistOriginIds.MANUAL, created.originId)
            assertEquals("本地歌单", created.subtitle)

            val first = seed.tracks.first()
            assertTrue(library.addTracksToLocalPlaylist(created.sourceId, listOf(first, first, seed.tracks[1])))
            assertTrue(library.addTracksToLocalPlaylist(created.sourceId, listOf(seed.tracks[2])))
            var detail = library.localPlaylistTracks(created)
            assertEquals(3, detail.tracks.size)
            assertEquals("3 首歌曲", detail.subtitle)

            assertTrue(library.renameLocalPlaylist(created.sourceId, " 已命名 "))
            assertEquals("已命名", library.localPlaylists().first { it.sourceId == created.sourceId }.title)

            assertTrue(library.removeTracksFromLocalPlaylist(created.sourceId, setOf(first.key)))
            detail = library.localPlaylistTracks(created)
            assertEquals(listOf(seed.tracks[1].key, seed.tracks[2].key), detail.tracks.map { it.key })

            assertFalse(library.renameLocalPlaylist(created.sourceId, "  "))
            assertFalse(library.removeTracksFromLocalPlaylist(created.sourceId, emptySet()))

            assertTrue(library.deleteLocalPlaylist(created.sourceId))
            assertFalse(library.deleteLocalPlaylist(created.sourceId))
            assertEquals(0, library.localPlaylists().count { it.sourceId == created.sourceId })
            assertTrue(library.localPlaylistTracks(created).warning != null)
        }

    @Test
    fun fakeLibraryPortReordersLocalPlaylistTracksAndPlaylists() =
        runBlocking {
            val seed = FakeMusicState()
            val library = fakePorts(seed).library
            val created = library.createLocalPlaylist("周末歌单")
            assertNotNull(created)
            val playlistId = created!!.sourceId
            val added = seed.tracks.take(3)
            assertTrue(library.addTracksToLocalPlaylist(playlistId, added))
            val keys = added.map { it.key }

            assertTrue(library.reorderLocalPlaylistTracks(playlistId, listOf(keys[2], keys[0])))
            val detail = library.localPlaylistTracks(created)
            assertEquals(listOf(keys[2], keys[0], keys[1]), detail.tracks.map { it.key })
            assertFalse(library.reorderLocalPlaylistTracks("missing", keys))

            val firstId = seed.localPlaylists.first().id
            assertTrue(library.reorderLocalPlaylists(listOf(playlistId, firstId)))
            val reorderedPlaylists = library.localPlaylists()
            assertEquals(listOf(playlistId, firstId), reorderedPlaylists.map { it.sourceId })
            // 未列出的歌单保持原相对顺序排在最后
            assertTrue(library.reorderLocalPlaylists(listOf(firstId)))
            val tailPlaylists = library.localPlaylists()
            assertEquals(listOf(firstId, playlistId), tailPlaylists.map { it.sourceId })
        }

    @Test
    fun fakeLibraryPortCreatesSourcedPlaylistReplacesTracksAndUpdatesMetadata() =
        runBlocking {
            val seed = FakeMusicState()
            val library = fakePorts(seed).library

            assertNull(library.createSourcedLocalPlaylist("  ", PlaylistOriginIds.FOLDER, mapOf("a" to "b"), emptyList()))
            assertNull(library.createSourcedLocalPlaylist("文件夹", "  ", mapOf("a" to "b"), emptyList()))

            val metadata =
                mapOf(
                    FolderPlaylistMeta.KEY_TREE_URI to "content://tree/primary%3AMusic",
                    " " to "ignored",
                    "blankValue" to "  ",
                )
            val created =
                library.createSourcedLocalPlaylist(
                    name = " 设备音乐 ",
                    originId = PlaylistOriginIds.FOLDER,
                    metadata = metadata,
                    tracks = listOf(seed.tracks[0], seed.tracks[0], seed.tracks[1]),
                )
            assertNotNull(created)
            assertEquals("设备音乐", created!!.title)
            assertEquals(PlaylistOriginIds.FOLDER, created.originId)
            assertEquals(mapOf(FolderPlaylistMeta.KEY_TREE_URI to "content://tree/primary%3AMusic"), created.metadata)
            assertEquals(PlaylistKindUi.Local, created.kind)
            assertEquals(2, created.songCount)
            assertEquals(listOf(seed.tracks[0].key, seed.tracks[1].key), library.localPlaylistTracks(created).tracks.map { it.key })

            val scannedMetadata =
                mapOf(
                    FolderPlaylistMeta.KEY_TREE_URI to "content://tree/primary%3AMusic",
                    FolderPlaylistMeta.KEY_SCAN_TOTAL to "2",
                    FolderPlaylistMeta.KEY_SCAN_ADDED to "1",
                )
            assertTrue(
                library.replaceLocalPlaylistTracks(
                    playlistId = created.sourceId,
                    tracks = listOf(seed.tracks[1], seed.tracks[2], seed.tracks[2]),
                    metadata = scannedMetadata,
                ),
            )
            val replaced = library.localPlaylists().first { it.sourceId == created.sourceId }
            assertEquals(scannedMetadata, replaced.metadata)
            assertEquals(2, replaced.songCount)
            assertEquals(listOf(seed.tracks[1].key, seed.tracks[2].key), library.localPlaylistTracks(replaced).tracks.map { it.key })
            assertFalse(library.replaceLocalPlaylistTracks("missing", listOf(seed.tracks[0])))

            val revoked = mapOf(FolderPlaylistMeta.KEY_LAST_SCAN_STATUS to FolderPlaylistMeta.STATUS_PERMISSION_REVOKED)
            assertTrue(library.updateLocalPlaylistMetadata(created.sourceId, revoked))
            assertEquals(revoked, library.localPlaylists().first { it.sourceId == created.sourceId }.metadata)
            assertEquals(2, library.localPlaylistTracks(created.copy(metadata = revoked)).tracks.size)
            assertFalse(library.updateLocalPlaylistMetadata("missing", revoked))
        }
}
