package com.kyant.backdrop.catalog

import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylistOrigin
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class LocalPlaylistRepositoryTest {
    private lateinit var root: File

    @Before
    fun setUp() {
        root = File(System.getProperty("java.io.tmpdir"), "asmusic_LocalPlaylistRepositoryTest_${System.nanoTime()}")
        root.deleteRecursively()
        root.mkdirs()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun song(id: Long) =
        Song(
            id = id,
            name = "Song $id",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            platform = MusicPlatform.Netease,
            sourceId = id.toString(),
        )

    private fun repo(state: MusicState = MusicState()): LocalPlaylistRepository =
        LocalPlaylistRepository(LocalPlaylistStore(root, ::jvmRename), state) { null }

    @Test
    fun createdPlaylistIsManualOriginTrimmedAndPersisted() =
        runBlocking {
            val state = MusicState()
            val repo = repo(state)

            assertNull(repo.create("   "))
            val first = repo.create("  周末歌单  ")
            val second = repo.create("通勤")

            assertNotNull(first)
            assertEquals("周末歌单", first!!.name)
            assertEquals(LocalPlaylistOrigin.MANUAL, first.originId)
            assertTrue(first.metadata.isEmpty())
            assertEquals(0, first.order)
            assertEquals(1, second!!.order)
            assertTrue(first.id != second.id)
            assertEquals(listOf(first, second), state.localPlaylists)
            assertEquals(listOf(first, second), LocalPlaylistStore(root, ::jvmRename).load(null))
        }

    @Test
    fun renameAddRemoveAndDeletePersistAcrossRepositoryInstances() =
        runBlocking {
            val repo = repo()
            val created = repo.create("待整理")!!
            val tracks = listOf(song(1L), song(2L), song(1L))

            assertTrue(repo.addSongs(created.id, tracks))
            // 同一首（platformKey 相同）只写一次。
            val saved = repo.list().single()
            assertEquals(listOf("wy:1", "wy:2"), saved.songs.map { it.platformKey })

            assertTrue(repo.removeSongs(created.id, setOf("wy:1")))
            val afterRemove = repo.list().single()
            assertEquals(listOf("wy:2"), afterRemove.songs.map { it.platformKey })

            assertTrue(repo.rename(created.id, "  已命名 "))
            val renamed = repo.list().single()
            assertEquals("已命名", renamed.name)

            val reopened = repo()
            val reopenedPlaylist = reopened.list().single()
            assertEquals("已命名", reopenedPlaylist.name)
            assertEquals(listOf("wy:2"), reopenedPlaylist.songs.map { it.platformKey })

            assertTrue(reopened.delete(created.id))
            assertTrue(reopened.list().isEmpty())
            val reloaded = LocalPlaylistStore(root, ::jvmRename).load(null)
            assertTrue(reloaded.isEmpty())

            assertFalse(reopened.rename("missing", "新名字"))
            assertFalse(reopened.delete("missing"))
        }

    @Test
    fun folderOriginAndMetadataSurviveSongEdits() =
        runBlocking {
            val folder =
                LocalPlaylist(
                    id = "local-folder",
                    name = "文件夹歌单",
                    songs = listOf(song(5L)),
                    originId = LocalPlaylistOrigin.FOLDER,
                    metadata = mapOf("folderUri" to "content://tree/primary%3AMusic"),
                )
            assertTrue(LocalPlaylistStore(root, ::jvmRename).save(listOf(folder)))

            val repo = repo()
            assertTrue(repo.addSongs("local-folder", listOf(song(6L))))
            assertTrue(repo.rename("local-folder", "改名后的文件夹歌单"))

            val updated = repo.list().single()
            assertEquals(LocalPlaylistOrigin.FOLDER, updated.originId)
            assertEquals(mapOf("folderUri" to "content://tree/primary%3AMusic"), updated.metadata)
            assertEquals(listOf("wy:5", "wy:6"), updated.songs.map { it.platformKey })
            assertEquals(updated, LocalPlaylistStore(root, ::jvmRename).load(null).single())
        }

    @Test
    fun failedWriteKeepsMemoryUnchanged() =
        runBlocking {
            val blocked = File(root, "blocked").apply { writeText("not a directory") }
            val state = MusicState()
            val repo = LocalPlaylistRepository(LocalPlaylistStore(blocked, ::jvmRename), state) { null }

            assertNull(repo.create("失败歌单"))
            assertTrue(state.localPlaylists.isEmpty())
        }

    @Test
    fun createSourcedPlaylistStoresOriginMetadataAndDedupedSongs() =
        runBlocking {
            val state = MusicState()
            val repo = repo(state)
            val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic"

            assertNull(repo.createSourced("  ", LocalPlaylistOrigin.FOLDER, mapOf("a" to "b"), emptyList()))
            assertNull(repo.createSourced("文件夹歌单", "  ", mapOf("a" to "b"), emptyList()))

            val created =
                repo.createSourced(
                    name = "  设备音乐  ",
                    originId = LocalPlaylistOrigin.FOLDER,
                    metadata =
                        mapOf(
                            FolderPlaylistMeta.KEY_TREE_URI to treeUri,
                            "  " to "ignored",
                            "blankValue" to "   ",
                        ),
                    songs = listOf(song(1L), song(2L), song(1L)),
                )
            assertNotNull(created)
            created!!
            assertEquals("设备音乐", created.name)
            assertEquals(LocalPlaylistOrigin.FOLDER, created.originId)
            assertEquals(mapOf(FolderPlaylistMeta.KEY_TREE_URI to treeUri), created.metadata)
            assertEquals(listOf("wy:1", "wy:2"), created.songs.map { it.platformKey })
            assertEquals(0, created.order)

            val manual = repo.create("手动歌单")!!
            assertEquals(1, manual.order)
            assertEquals(LocalPlaylistOrigin.MANUAL, manual.originId)

            val reloaded = LocalPlaylistStore(root, ::jvmRename).load(null)
            assertEquals(listOf(created, manual), reloaded)
        }

    @Test
    fun sourcedPlaylistCoverPrefersExplicitCoverAndFallsBackToFirstSong() =
        runBlocking {
            val repo = repo()
            val imported =
                repo.createSourced(
                    name = "导入歌单",
                    originId = LocalPlaylistOrigin.IMPORTED,
                    metadata = mapOf("importSourceUrl" to "https://music.163.com/playlist?id=123"),
                    songs = listOf(song(1L).copy(coverUrl = "https://img.example/song.jpg")),
                    coverUrl = "https://img.example/playlist.jpg",
                )!!
            assertEquals(LocalPlaylistOrigin.IMPORTED, imported.originId)
            assertEquals("https://img.example/playlist.jpg", imported.coverUrl)

            val fallback =
                repo.createSourced(
                    name = "首曲封面",
                    originId = LocalPlaylistOrigin.IMPORTED,
                    metadata = emptyMap(),
                    songs = listOf(song(2L).copy(coverUrl = "https://img.example/first.jpg")),
                )!!
            assertEquals("https://img.example/first.jpg", fallback.coverUrl)

            val blankCover =
                repo.createSourced(
                    name = "空白封面",
                    originId = LocalPlaylistOrigin.IMPORTED,
                    metadata = emptyMap(),
                    songs = listOf(song(3L).copy(coverUrl = "https://img.example/fallback.jpg")),
                    coverUrl = "   ",
                )!!
            assertEquals("https://img.example/fallback.jpg", blankCover.coverUrl)
        }

    @Test
    fun replaceSongsAndUpdateMetadataPersistAndKeepOrigin() =
        runBlocking {
            val repo = repo()
            val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
            val created =
                repo.createSourced(
                    name = "设备音乐",
                    originId = LocalPlaylistOrigin.FOLDER,
                    metadata = mapOf(FolderPlaylistMeta.KEY_TREE_URI to treeUri),
                    songs = listOf(song(1L), song(2L)),
                )!!
            val scannedMetadata =
                mapOf(
                    FolderPlaylistMeta.KEY_TREE_URI to treeUri,
                    FolderPlaylistMeta.KEY_LAST_SCAN_AT to "1700000000000",
                    FolderPlaylistMeta.KEY_SCAN_TOTAL to "2",
                    FolderPlaylistMeta.KEY_SCAN_ADDED to "1",
                    FolderPlaylistMeta.KEY_SCAN_REMOVED to "1",
                    FolderPlaylistMeta.KEY_SCAN_SKIPPED to "0",
                    FolderPlaylistMeta.KEY_LAST_SCAN_STATUS to FolderPlaylistMeta.STATUS_OK,
                )

            assertTrue(repo.replaceSongs(created.id, listOf(song(2L), song(3L), song(2L)), scannedMetadata))
            val reopened = repo()
            val updated = reopened.list().single()
            assertEquals(created.id, updated.id)
            assertEquals(LocalPlaylistOrigin.FOLDER, updated.originId)
            assertEquals(listOf("wy:2", "wy:3"), updated.songs.map { it.platformKey })
            assertEquals(scannedMetadata, updated.metadata)

            val revoked =
                mapOf(
                    FolderPlaylistMeta.KEY_TREE_URI to treeUri,
                    FolderPlaylistMeta.KEY_LAST_SCAN_STATUS to FolderPlaylistMeta.STATUS_PERMISSION_REVOKED,
                )
            assertTrue(reopened.updateMetadata(created.id, revoked))
            val afterRevoke = repo().list().single()
            assertEquals(revoked, afterRevoke.metadata)
            assertEquals(listOf("wy:2", "wy:3"), afterRevoke.songs.map { it.platformKey })

            // 不传 metadata 时保留原元数据；歌曲清空时封面一并清空。
            assertTrue(reopened.replaceSongs(created.id, emptyList()))
            val cleared = repo().list().single()
            assertEquals(revoked, cleared.metadata)
            assertTrue(cleared.songs.isEmpty())
            assertNull(cleared.coverUrl)

            assertFalse(reopened.replaceSongs("missing", listOf(song(1L)), scannedMetadata))
            assertFalse(reopened.updateMetadata("missing", scannedMetadata))
        }
}
