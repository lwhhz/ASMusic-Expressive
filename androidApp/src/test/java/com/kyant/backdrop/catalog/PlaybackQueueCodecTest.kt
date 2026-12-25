package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackQueueCodecTest {
    private fun song(
        id: Long,
        name: String = "song-$id",
    ) = Song(id = id, name = name, artist = "artist", platform = MusicPlatform.Netease)

    @Test
    fun encodeAndRestoreRoundTripKeepsQueueAndIndex() {
        val songs = listOf(song(1), song(2), song(3))
        val (json, index) = PlaybackQueueCodec.encode(songs, 1)
        assertEquals(1, index)
        val (restored, restoredIndex) = PlaybackQueueCodec.restore(song(2), json, index)
        assertEquals(listOf(1L, 2L, 3L), restored.map { it.id })
        assertEquals(1, restoredIndex)
        assertEquals("song-2", restored[1].name)
    }

    @Test
    fun restoreUsesPersistedIndexForDuplicateSongs() {
        val songs = listOf(song(1), song(2), song(1))
        val (json, index) = PlaybackQueueCodec.encode(songs, 2)
        assertEquals(2, index)
        val (restored, restoredIndex) = PlaybackQueueCodec.restore(song(1), json, 2)
        assertEquals(3, restored.size)
        assertEquals(2, restoredIndex)
    }

    @Test
    fun invalidQueueFallsBackToCurrentSong() {
        val current = song(9, "current")
        val (restored, index) = PlaybackQueueCodec.restore(current, "not-json", 5)
        assertEquals(listOf(9L), restored.map { it.id })
        assertEquals(0, index)
        val (missing, missingIndex) = PlaybackQueueCodec.restore(current, "[{\"id\":1,\"name\":\"x\"}]", 0)
        assertEquals(listOf(9L), missing.map { it.id })
        assertEquals(0, missingIndex)
    }

    @Test
    fun oversizedQueueIsWindowedAroundCurrentIndex() {
        val songs = (1L..400L).map { song(it) }
        val (json, index) = PlaybackQueueCodec.encode(songs, 250)
        assertEquals(150, index)
        val (restored, restoredIndex) = PlaybackQueueCodec.restore(song(251), json, index)
        assertEquals(300, restored.size)
        assertEquals(150, restoredIndex)
        assertEquals(251L, restored[restoredIndex].id)
    }
}
