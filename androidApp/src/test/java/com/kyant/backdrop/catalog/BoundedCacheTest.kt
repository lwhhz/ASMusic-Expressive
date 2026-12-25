package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.BoundedCache
import com.kyant.backdrop.catalog.appstore.music.MusicBridge
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * `MusicState.songCache` / `platformIndex` are written from IO coroutines (search, playback)
 * and read from the main thread (detail page, isForeignSong). These tests cover the bounded
 * FIFO semantics and concurrent read/write safety of [BoundedCache].
 */
class BoundedCacheTest {
    private fun song(
        id: Long,
        platform: MusicPlatform = MusicPlatform.QQMusic,
    ) = Song(
        id = id,
        name = "曲目 $id",
        artist = "测试歌手",
        platform = platform,
        sourceId = "src-$id",
    )

    @Test
    fun updatingExistingKeyKeepsPositionAndDoesNotEvict() {
        val cache = BoundedCache<Long, String>(maxSize = 3)
        cache.put(1L, "a")
        cache.put(2L, "b")
        cache.put(3L, "c")

        cache.put(2L, "b2")

        assertEquals(3, cache.size)
        assertEquals("a", cache[1L])
        assertEquals("b2", cache[2L])
        assertEquals("c", cache[3L])

        cache.put(4L, "d")
        assertEquals(3, cache.size)
        assertNull(cache[1L])
        assertEquals(listOf(2L, 3L, 4L), cache.keys())
    }

    @Test
    fun entriesSnapshotDoesNotChangeAfterLaterWrites() {
        val cache = BoundedCache<Long, String>(maxSize = 4)
        cache.put(1L, "a")
        val snapshot = cache.entries()

        cache.put(2L, "b")
        cache.clear()

        assertEquals(listOf(1L to "a"), snapshot)
        assertEquals(0, cache.size)
    }

    @Test
    fun concurrentWritesAndReadsStayBoundedWithoutExceptions() {
        val state = MusicState()
        val writers = 6
        val readers = 2
        val perWriter = 1_500
        val errors = CopyOnWriteArrayList<Throwable>()
        val ready = CountDownLatch(1)
        val done = CountDownLatch(writers + readers)
        val pool = Executors.newFixedThreadPool(writers + readers)
        val base = 3_000_000L

        repeat(writers) { w ->
            pool.execute {
                try {
                    ready.await()
                    for (i in 0 until perWriter) {
                        val id = base + w * perWriter + i
                        val s = song(id)
                        state.cacheSong(s)
                        state.rememberPlatform(id, s.platform, s.sourceId)
                        // Other writers may evict this entry immediately (global capacity is small),
                        // but a present entry must always be the one we wrote — never a torn value.
                        state.songOf(id)?.let { check(it.id == id) }
                        state.platformIndex[id]?.let { check(it.sourceId == "src-$id") }
                    }
                } catch (t: Throwable) {
                    errors.add(t)
                } finally {
                    done.countDown()
                }
            }
        }
        repeat(readers) {
            pool.execute {
                try {
                    ready.await()
                    repeat(4_000) {
                        state.songCache.keys()
                        state.songCache.entries()
                        state.platformIndex.keys()
                        state.platformIndex.entries()
                        state.songCache.size
                        state.platformIndex.size
                    }
                } catch (t: Throwable) {
                    errors.add(t)
                } finally {
                    done.countDown()
                }
            }
        }

        ready.countDown()
        assertTrue("并发读写超时", done.await(60, TimeUnit.SECONDS))
        pool.shutdownNow()

        assertTrue("并发读写抛出异常: $errors", errors.isEmpty())
        assertEquals(300, state.songCache.size)
        assertEquals(2_000, state.platformIndex.size)
    }

    @Test
    fun concurrentRememberSongThroughBridgeKeepsCacheConsistent() {
        val bridge = object : MusicBridge {}
        val writers = 4
        val perWriter = 1_000
        val errors = CopyOnWriteArrayList<Throwable>()
        val ready = CountDownLatch(1)
        val done = CountDownLatch(writers)
        val pool = Executors.newFixedThreadPool(writers)
        val base = 4_000_000L

        repeat(writers) { w ->
            pool.execute {
                try {
                    ready.await()
                    for (i in 0 until perWriter) {
                        val id = base + w * perWriter + i
                        val s = song(id)
                        bridge.rememberSong(s)
                        bridge.platformOf(id)?.let { check(it == MusicPlatform.QQMusic) }
                        // May already be evicted by a concurrent writer; if present it must be intact.
                        bridge.state.songOf(id)?.let { check(it.id == id) }
                    }
                } catch (t: Throwable) {
                    errors.add(t)
                } finally {
                    done.countDown()
                }
            }
        }

        ready.countDown()
        assertTrue("并发 rememberSong 超时", done.await(60, TimeUnit.SECONDS))
        pool.shutdownNow()

        assertTrue("并发 rememberSong 抛出异常: $errors", errors.isEmpty())
        assertTrue(bridge.state.songCache.size <= 300)
        assertTrue(bridge.state.platformIndex.size <= 2_000)
    }
}
