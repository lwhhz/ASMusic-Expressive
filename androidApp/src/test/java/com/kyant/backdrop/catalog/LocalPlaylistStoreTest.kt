package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylistOrigin
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class LocalPlaylistStoreTest {
    private lateinit var root: File

    @Before
    fun setUp() {
        root = File(System.getProperty("java.io.tmpdir"), "asmusic_LocalPlaylistStoreTest_${System.nanoTime()}")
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

    private fun playlist(
        id: String,
        name: String,
        order: Int = 0,
        songId: Long? = null,
    ) = LocalPlaylist(
        id = id,
        name = name,
        coverUrl = songId?.let { "https://example.test/cover/$it.jpg" },
        songs = listOfNotNull(songId?.let(::song)),
        createdAt = 100L + order,
        order = order,
    )

    @Test
    fun saveThenLoadRoundTripsAndLeavesNoTempFile() {
        val store = LocalPlaylistStore(root, ::jvmRename)
        val expected =
            listOf(
                playlist("local-b", "第二歌单", order = 1, songId = 2L),
                playlist("local-a", "第一歌单", order = 0, songId = 1L),
            )

        assertTrue(store.save(expected))

        val files =
            root
                .listFiles()
                .orEmpty()
                .map { it.name }
                .sorted()
        assertEquals(listOf("local_playlists.json"), files)
        assertEquals(expected.sortedBy { it.order }, LocalPlaylistStore(root, ::jvmRename).load(null))
    }

    @Test
    fun corruptPrimaryFallsBackToBackupAndRepairsPrimary() {
        val store = LocalPlaylistStore(root, ::jvmRename)
        val older = listOf(playlist("local-old", "旧快照"))
        val newer = listOf(playlist("local-new", "新快照"))

        assertTrue(store.save(older))
        assertTrue(store.save(newer))
        File(root, LocalPlaylistStore.FILE_NAME).writeText("{broken")

        val reopened = LocalPlaylistStore(root, ::jvmRename)
        assertEquals(older, reopened.load(null))
        // Primary must have been repaired so the next read no longer depends on .bak.
        assertEquals(older, reopened.load(null))
        assertTrue(File(root, LocalPlaylistStore.FILE_NAME).isFile)
    }

    @Test
    fun legacyCacheJsonIsMigratedToPersistentFile() {
        val legacy =
            JSONObject().put(
                "v",
                JSONArray().put(
                    JSONObject()
                        .put("id", "legacy-1")
                        .put("name", "旧版歌单")
                        .put("createdAt", 321L)
                        .put("order", 0)
                        .put("songs", songsToJson(listOf(song(9L)))),
                ),
            )

        val migrated = LocalPlaylistStore(root, ::jvmRename).load(legacy.toString())

        assertEquals(1, migrated.size)
        assertEquals("legacy-1", migrated.first().id)
        assertEquals("旧版歌单", migrated.first().name)
        assertEquals(listOf(9L), migrated.first().songs.map { it.id })
        val persisted = File(root, LocalPlaylistStore.FILE_NAME)
        assertTrue(persisted.isFile)
        assertEquals(migrated, LocalPlaylistStore(root, ::jvmRename).load(null))
    }

    @Test
    fun saveReturnsFalseInsteadOfThrowingWhenDirectoryIsBlocked() {
        val blocked = File(root, "blocked").apply { writeText("not a directory") }
        val store = LocalPlaylistStore(blocked, ::jvmRename)

        assertFalse(store.save(listOf(playlist("local-1", "失败歌单"))))
    }

    @Test
    fun originAndMetadataRoundTripThroughJson() {
        val store = LocalPlaylistStore(root, ::jvmRename)
        val folder =
            LocalPlaylist(
                id = "local-folder",
                name = "跑步歌单",
                originId = LocalPlaylistOrigin.FOLDER,
                metadata =
                    mapOf(
                        "folderUri" to "content://tree/primary%3AMusic",
                        "lastScanAt" to "1700000000",
                    ),
                createdAt = 42L,
                order = 0,
            )
        val imported =
            LocalPlaylist(
                id = "local-imported",
                name = "导入歌单",
                originId = LocalPlaylistOrigin.IMPORTED,
                metadata = mapOf("sourceUrl" to "https://example.test/playlist/1"),
                createdAt = 43L,
                order = 1,
            )

        assertTrue(store.save(listOf(folder, imported)))

        val reloaded = LocalPlaylistStore(root, ::jvmRename).load(null)
        assertEquals(listOf(folder, imported), reloaded)
        assertEquals(LocalPlaylistOrigin.FOLDER, reloaded.first().originId)
        assertEquals("content://tree/primary%3AMusic", reloaded.first().metadata["folderUri"])
        assertEquals("https://example.test/playlist/1", reloaded.last().metadata["sourceUrl"])
    }

    @Test
    fun legacyJsonWithoutOriginLoadsAsManualAndSurvivesResave() {
        val legacy =
            JSONObject().put(
                "v",
                JSONArray().put(
                    JSONObject()
                        .put("id", "legacy-1")
                        .put("name", "旧版歌单")
                        .put("createdAt", 321L)
                        .put("order", 0)
                        .put("songs", songsToJson(listOf(song(9L)))),
                ),
            )
        File(root, LocalPlaylistStore.FILE_NAME).writeText(legacy.toString())

        val store = LocalPlaylistStore(root, ::jvmRename)
        val loaded = store.load(null)
        assertEquals(1, loaded.size)
        assertEquals(LocalPlaylistOrigin.MANUAL, loaded.first().originId)
        assertTrue(loaded.first().metadata.isEmpty())

        // 重新保存后再打开仍是手动歌单、空元数据：旧 JSON 只做增量兼容，不需要一次性迁移脚本。
        assertTrue(store.save(loaded))
        assertEquals(loaded, LocalPlaylistStore(root, ::jvmRename).load(null))
    }

    @Test
    fun unknownOriginValueAndMetadataKeyArePreserved() {
        val raw =
            JSONObject().put(
                "v",
                JSONArray().put(
                    JSONObject()
                        .put("id", "future-1")
                        .put("name", "未来来源")
                        .put("origin", "future-origin")
                        .put("meta", JSONObject().put("k", "v")),
                ),
            )
        File(root, LocalPlaylistStore.FILE_NAME).writeText(raw.toString())

        val loaded = LocalPlaylistStore(root, ::jvmRename).load(null).single()
        assertEquals("future-origin", loaded.originId)
        assertEquals(mapOf("k" to "v"), loaded.metadata)
    }
}
