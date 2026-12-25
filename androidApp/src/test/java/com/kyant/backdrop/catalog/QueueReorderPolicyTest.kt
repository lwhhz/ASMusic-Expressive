package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 播放队列重排：移动歌曲、当前播放索引跟随同一首歌，
 * 以及越界 / 原地移动返回 null 不修改队列。
 */
class QueueReorderPolicyTest {
    private fun queue(vararg ids: Long) =
        ids.map { id ->
            Song(id = id, name = "song-$id", artist = "artist-$id", durationMs = 180_000L)
        }

    @Test
    fun moveDownKeepsOrderAndIndex() {
        val list = queue(1, 2, 3, 4)

        val result = QueueReorderPolicy.move(list, currentIndex = 0, from = 3, to = 1)!!

        assertEquals(listOf(1L, 4L, 2L, 3L), result.queue.map { it.id })
        assertEquals(0, result.index)
    }

    @Test
    fun movingCurrentSongUpdatesIndex() {
        val list = queue(1, 2, 3, 4)

        val result = QueueReorderPolicy.move(list, currentIndex = 1, from = 1, to = 3)!!

        assertEquals(listOf(1L, 3L, 4L, 2L), result.queue.map { it.id })
        assertEquals(3, result.index)
        assertEquals(2L, result.queue[result.index].id)
    }

    @Test
    fun movingItemAboveCurrentShiftsCurrentDown() {
        val list = queue(1, 2, 3, 4)

        val result = QueueReorderPolicy.move(list, currentIndex = 2, from = 0, to = 3)!!

        assertEquals(listOf(2L, 3L, 4L, 1L), result.queue.map { it.id })
        assertEquals(1, result.index)
        assertEquals(3L, result.queue[result.index].id)
    }

    @Test
    fun movingItemBelowCurrentShiftsCurrentUp() {
        val list = queue(1, 2, 3, 4)

        val result = QueueReorderPolicy.move(list, currentIndex = 2, from = 3, to = 0)!!

        assertEquals(listOf(4L, 1L, 2L, 3L), result.queue.map { it.id })
        assertEquals(3, result.index)
        assertEquals(3L, result.queue[result.index].id)
    }

    @Test
    fun moveWithinSameSideKeepsCurrentIndex() {
        val list = queue(1, 2, 3, 4)

        val result = QueueReorderPolicy.move(list, currentIndex = 0, from = 1, to = 3)!!

        assertEquals(0, result.index)
        assertEquals(1L, result.queue[result.index].id)
    }

    @Test
    fun invalidOrSamePositionReturnsNull() {
        val list = queue(1, 2, 3)

        assertNull(QueueReorderPolicy.move(list, 0, from = 0, to = 0))
        assertNull(QueueReorderPolicy.move(list, 0, from = -1, to = 1))
        assertNull(QueueReorderPolicy.move(list, 0, from = 1, to = 3))
        assertNull(QueueReorderPolicy.move(emptyList(), 0, from = 0, to = 0))
    }

    @Test
    fun singleItemQueueCannotMove() {
        val list = queue(9)

        assertNull(QueueReorderPolicy.move(list, 0, 0, 0))
        assertNull(QueueReorderPolicy.move(list, 0, 0, 1))
    }

    @Test
    fun moveDoesNotMutateInputList() {
        val list = queue(1, 2, 3)
        val snapshot = list.toList()
        val movedFirst = list[0]

        val result = QueueReorderPolicy.move(list, currentIndex = 1, from = 0, to = 2)!!

        assertEquals(snapshot, list)
        assertSame(movedFirst, result.queue.last())
    }
}
