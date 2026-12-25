package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 播放入口对队列的决策：单曲替换队列、歌单点播定位索引、空列表退化、找不到回落 0、
 * 已加载同一首只恢复不重启。
 */
class QueueEntryPolicyTest {
    private fun song(id: Long) = Song(id = id, name = "song-$id", artist = "artist-$id", durationMs = 180_000L)

    @Test
    fun singleReplacesQueueWithOnlyThatSong() {
        val song = song(7)

        val entry = QueueEntryPolicy.single(song)

        assertEquals(listOf(7L), entry.queue.map { it.id })
        assertEquals(0, entry.index)
    }

    @Test
    fun fromListKeepsWholeListAndFindsTappedSong() {
        val list = listOf(song(1), song(2), song(3))

        val entry = QueueEntryPolicy.fromList(list, song(3))

        assertEquals(list, entry.queue)
        assertEquals(2, entry.index)
    }

    @Test
    fun fromListWithEmptyListFallsBackToSingleSong() {
        val tapped = song(5)

        val entry = QueueEntryPolicy.fromList(emptyList(), tapped)

        assertEquals(listOf(5L), entry.queue.map { it.id })
        assertEquals(0, entry.index)
    }

    @Test
    fun fromListWithSongMissingFromListUsesIndexZero() {
        val list = listOf(song(1), song(2))

        val entry = QueueEntryPolicy.fromList(list, song(9))

        assertEquals(list, entry.queue)
        assertEquals(0, entry.index)
    }

    @Test
    fun sameLoadedSongResumesInsteadOfRestarting() {
        assertTrue(QueueEntryPolicy.shouldResumeInsteadOfRestart(3L, 3L))
        assertFalse(QueueEntryPolicy.shouldResumeInsteadOfRestart(3L, 4L))
        assertFalse(QueueEntryPolicy.shouldResumeInsteadOfRestart(null, 3L))
    }
}
