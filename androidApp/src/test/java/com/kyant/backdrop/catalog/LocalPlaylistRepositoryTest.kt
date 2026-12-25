package com.kyant.backdrop.catalog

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
            assertEquals(listOf("wy:1", "wy:2"), repo.list().single().songs.map { it.platformKey })

            assertTrue(repo.removeSongs(created.id, setOf("wy:1")))
            assertEquals(listOf("wy:2"), repo.list().single().songs.map { it.platformKey })

            assertTrue(repo.rename(created.id, "  已命名 "))
            assertEquals("已命名", repo.list().single().name)

            val reopened = repo()
            assertEquals("已命名", reopened.list().single().name)
            assertEquals(listOf("wy:2"), reopened.list().single().songs.map { it.platformKey })

            assertTrue(reopened.delete(created.id))
            assertTrue(reopened.list().isEmpty())
            assertTrue(LocalPlaylistStore(root, ::jvmRename).load(null).isEmpty())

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
}
