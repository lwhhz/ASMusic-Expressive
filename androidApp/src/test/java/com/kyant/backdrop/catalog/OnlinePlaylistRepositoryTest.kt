package com.kyant.backdrop.catalog

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlinePlaylistRepositoryTest {
    private class Recorder {
        var loggedIn = true
        var createId: Long? = 11L
        var addOk = true
        var removeOk = true
        var reorderOk = true
        var subscribeOk = true
        var subscribed: Boolean? = false
        val createdNames = mutableListOf<String>()
        val added = mutableListOf<Pair<Long, Long>>()
        val removed = mutableListOf<Pair<Long, Long>>()
        val reordered = mutableListOf<Pair<Long, List<Long>>>()
        val subscribeCalls = mutableListOf<Pair<Long, Boolean>>()
        val invalidatedPlaylists = mutableListOf<Long>()
        var personalInvalidations = 0
        var subscribedLookups = mutableListOf<Long>()

        fun repository(): OnlinePlaylistRepository =
            OnlinePlaylistRepository(
                loggedIn = { loggedIn },
                createPlaylistInCloud = { name ->
                    createdNames += name
                    createId
                },
                addSongInCloud = { playlistId, songId ->
                    added += playlistId to songId
                    addOk
                },
                removeSongInCloud = { playlistId, songId ->
                    removed += playlistId to songId
                    removeOk
                },
                reorderSongsInCloud = { playlistId, ids ->
                    reordered += playlistId to ids
                    reorderOk
                },
                setSubscribedInCloud = { playlistId, subscribe ->
                    subscribeCalls += playlistId to subscribe
                    subscribeOk
                },
                fetchSubscribed = { playlistId ->
                    subscribedLookups += playlistId
                    subscribed
                },
                invalidatePlaylist = { playlistId -> invalidatedPlaylists += playlistId },
                invalidatePersonalPlaylists = { personalInvalidations++ },
            )
    }

    @Test
    fun loggedOutOperationsAreRejectedWithoutCallingCloud() =
        runBlocking {
            val recorder = Recorder().apply { loggedIn = false }
            val repository = recorder.repository()

            assertNull(repository.create(" 云端歌单 "))
            assertFalse(repository.addSong(11L, 101L))
            assertFalse(repository.removeSong(11L, 101L))
            assertFalse(repository.reorder(11L, listOf(101L, 102L)))
            assertFalse(repository.setSubscribed(11L, true))
            assertNull(repository.subscribed(11L))

            assertTrue(recorder.createdNames.isEmpty())
            assertTrue(recorder.added.isEmpty())
            assertTrue(recorder.removed.isEmpty())
            assertTrue(recorder.reordered.isEmpty())
            assertTrue(recorder.subscribeCalls.isEmpty())
            assertTrue(recorder.invalidatedPlaylists.isEmpty())
            assertEquals(0, recorder.personalInvalidations)
        }

    @Test
    fun createTrimsNameInvalidatesPersonalListAndRejectsBlank() =
        runBlocking {
            val recorder = Recorder()
            val repository = recorder.repository()

            assertEquals(11L, repository.create(" 云端歌单 "))
            assertEquals(listOf("云端歌单"), recorder.createdNames)
            assertEquals(1, recorder.personalInvalidations)

            assertNull(repository.create("   "))
            assertEquals(listOf("云端歌单"), recorder.createdNames)
        }

    @Test
    fun addRemoveReorderInvalidatePlaylistCacheOnlyOnSuccess() =
        runBlocking {
            val recorder = Recorder()
            val repository = recorder.repository()

            assertTrue(repository.addSong(11L, 101L))
            assertEquals(listOf(11L to 101L), recorder.added)
            assertEquals(listOf(11L), recorder.invalidatedPlaylists)

            recorder.addOk = false
            assertFalse(repository.addSong(11L, 102L))
            assertEquals(1, recorder.invalidatedPlaylists.size)

            assertTrue(repository.removeSong(11L, 101L))
            assertEquals(listOf(11L to 101L), recorder.removed)
            assertEquals(2, recorder.invalidatedPlaylists.size)

            assertFalse(repository.reorder(11L, emptyList()))
            assertFalse(repository.reorder(11L, listOf(101L, 0L)))
            assertTrue(recorder.reordered.isEmpty())

            assertTrue(repository.reorder(11L, listOf(103L, 102L)))
            assertEquals(listOf(11L to listOf(103L, 102L)), recorder.reordered)
            assertEquals(3, recorder.invalidatedPlaylists.size)

            recorder.reorderOk = false
            assertFalse(repository.reorder(11L, listOf(102L, 103L)))
            assertEquals(3, recorder.invalidatedPlaylists.size)
        }

    @Test
    fun subscribeInvalidatesPlaylistAndPersonalListOnlyOnSuccess() =
        runBlocking {
            val recorder = Recorder()
            val repository = recorder.repository()

            assertTrue(repository.setSubscribed(77L, true))
            assertEquals(listOf(77L to true), recorder.subscribeCalls)
            assertEquals(listOf(77L), recorder.invalidatedPlaylists)
            assertEquals(1, recorder.personalInvalidations)

            recorder.subscribeOk = false
            assertFalse(repository.setSubscribed(77L, false))
            assertEquals(listOf(77L), recorder.invalidatedPlaylists)
            assertEquals(1, recorder.personalInvalidations)
        }

    @Test
    fun subscribedLookupSkipsInvalidIdAndReturnsCloudValue() =
        runBlocking {
            val recorder = Recorder().apply { subscribed = true }
            val repository = recorder.repository()

            assertEquals(true, repository.subscribed(77L))
            assertNull(repository.subscribed(0L))
            assertEquals(listOf(77L), recorder.subscribedLookups)
        }
}
