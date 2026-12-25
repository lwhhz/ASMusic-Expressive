package com.kyant.backdrop.catalog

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

class PlayHistoryStoreTest {
    private lateinit var root: File

    @Before
    fun setUp() {
        root = File(System.getProperty("java.io.tmpdir"), "asmusic_PlayHistoryStoreTest_${System.nanoTime()}")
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

    @Test
    fun appendThenLoadRoundTripsAndLeavesNoTempFile() {
        val store = PlayHistoryStore(root, rename = ::jvmRename)
        assertTrue(store.append(song(1), 100L))
        assertTrue(store.append(song(2), 200L))

        val files = root.listFiles().orEmpty().map { it.name }
        assertFalse(files.any { it.endsWith(".tmp") })
        assertTrue(files.contains(PlayHistoryStore.FILE_NAME))
        assertTrue(files.contains(PlayHistoryStore.FILE_NAME + ".bak"))

        val loaded = PlayHistoryStore(root, rename = ::jvmRename).load()
        assertEquals(listOf(1L, 2L), loaded.map { it.song.id })
        assertEquals(listOf(100L, 200L), loaded.map { it.at })
        assertEquals("Song 1", loaded.first().song.name)
    }

    @Test
    fun corruptPrimaryFallsBackToBackupAndRepairsPrimary() {
        val store = PlayHistoryStore(root, rename = ::jvmRename)
        assertTrue(store.append(song(1), 100L))
        assertTrue(store.append(song(2), 200L))
        File(root, PlayHistoryStore.FILE_NAME).writeText("{broken")

        val reopened = PlayHistoryStore(root, rename = ::jvmRename)
        val recovered = reopened.load()
        assertEquals(listOf(1L), recovered.map { it.song.id })
        // Primary must have been repaired so the next read no longer depends on .bak.
        assertEquals(listOf(1L), reopened.load().map { it.song.id })
        assertTrue(File(root, PlayHistoryStore.FILE_NAME).isFile)
    }

    @Test
    fun legacyPlaysFileIsMigratedAndRemovedAfterSuccess() {
        val userDir = File(root, "user_data")
        val legacy =
            File(root, "legacy/plays.json").apply {
                parentFile?.mkdirs()
                writeText(
                    JSONArray()
                        .put(JSONObject().put("song", songToJson(song(7))).put("ts", 700L))
                        .put(JSONObject().put("song", songToJson(song(8))).put("ts", 800L))
                        .toString(),
                )
            }

        val migrated = PlayHistoryStore(userDir, legacy, ::jvmRename).load()

        assertEquals(listOf(7L, 8L), migrated.map { it.song.id })
        assertEquals(listOf(700L, 800L), migrated.map { it.at })
        assertEquals(180_000L, migrated.first().playedMs)
        assertTrue(File(userDir, PlayHistoryStore.FILE_NAME).isFile)
        assertFalse(legacy.exists())
        assertFalse(userDir.listFiles().orEmpty().any { it.name.endsWith(".tmp") })
    }

    @Test
    fun sessionUpsertUpdatesInPlaceAndIgnoresStaleProgress() {
        val store = PlayHistoryStore(root, rename = ::jvmRename)
        val s = song(1)
        assertTrue(store.upsertSession(PlayRecord(s, 100L, "session-a", 30_000L)))
        assertTrue(store.upsertSession(PlayRecord(s, 100L, "session-a", 45_000L)))
        assertTrue(store.upsertSession(PlayRecord(s, 100L, "session-a", 20_000L)))

        val loaded = PlayHistoryStore(root, rename = ::jvmRename).load()
        assertEquals(1, loaded.size)
        assertEquals("session-a", loaded.single().sessionId)
        assertEquals(45_000L, loaded.single().playedMs)
    }

    @Test
    fun appendReturnsFalseInsteadOfThrowingWhenDirectoryIsBlocked() {
        val blocked = File(root, "blocked").apply { writeText("not a directory") }
        val store = PlayHistoryStore(blocked, rename = ::jvmRename)

        assertFalse(store.append(song(1), 100L))
    }
}
