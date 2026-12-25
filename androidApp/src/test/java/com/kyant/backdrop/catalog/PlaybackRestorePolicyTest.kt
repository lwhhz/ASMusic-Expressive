package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.PlayMode
import com.kyant.backdrop.catalog.appstore.music.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * 启动播放恢复决策：新快照优先且不碰旧字段；新快照缺失或损坏时回落旧版字段并标记迁移；
 * 两者都没有、或旧版歌曲解析失败时返回 null。
 */
class PlaybackRestorePolicyTest {
    private fun song(id: Long) = Song(id = id, name = "song-$id", artist = "artist-$id", durationMs = 200_000L)

    @Test
    fun validSnapshotIsPreferredOverLegacyFields() {
        val snapshot =
            PlaybackSnapshot(
                currentSong = song(2),
                queue = listOf(song(1), song(2), song(3)),
                queueIndex = 1,
                playMode = PlayMode.Shuffle,
                positionMs = 42_500L,
            )
        val legacyParseCalls = AtomicInteger(0)

        val restored =
            PlaybackRestorePolicy.resolve(
                snapshotJson = PlaybackSnapshotCodec.encode(snapshot),
                legacySongJson = "{\"legacy\":true}",
                legacyQueueJson = "",
                legacyQueueIndex = 0,
                legacyPositionMs = 0L,
                legacyPlayMode = "Sequential",
                parseLegacySong = {
                    legacyParseCalls.incrementAndGet()
                    song(99)
                },
            )!!

        assertFalse(restored.restoredFromLegacy)
        assertEquals(0, legacyParseCalls.get())
        assertEquals(2L, restored.snapshot.currentSong.id)
        assertEquals(listOf(1L, 2L, 3L), restored.snapshot.queue.map { it.id })
        assertEquals(1, restored.snapshot.queueIndex)
        assertEquals(PlayMode.Shuffle, restored.snapshot.playMode)
        assertEquals(42_500L, restored.snapshot.positionMs)
    }

    @Test
    fun invalidSnapshotFallsBackToLegacyFields() {
        val restored =
            PlaybackRestorePolicy.resolve(
                snapshotJson = "not-json",
                legacySongJson = "{\"id\":7}",
                legacyQueueJson = "",
                legacyQueueIndex = 0,
                legacyPositionMs = 5_000L,
                legacyPlayMode = PlayMode.Shuffle.name,
                parseLegacySong = { song(7) },
            )!!

        assertTrue(restored.restoredFromLegacy)
        assertEquals(7L, restored.snapshot.currentSong.id)
        assertEquals(listOf(7L), restored.snapshot.queue.map { it.id })
        assertEquals(0, restored.snapshot.queueIndex)
        assertEquals(PlayMode.Shuffle, restored.snapshot.playMode)
        assertEquals(5_000L, restored.snapshot.positionMs)
    }

    @Test
    fun legacyUnknownPlayModeFallsBackToLoopAll() {
        val restored =
            PlaybackRestorePolicy.resolve(
                snapshotJson = "",
                legacySongJson = "{\"id\":7}",
                legacyQueueJson = "",
                legacyQueueIndex = 0,
                legacyPositionMs = 0L,
                legacyPlayMode = "bogus-mode",
                parseLegacySong = { song(7) },
            )!!

        assertEquals(PlayMode.LoopAll, restored.snapshot.playMode)
    }

    @Test
    fun legacyNearEndPositionResetsToStart() {
        val restored =
            PlaybackRestorePolicy.resolve(
                snapshotJson = "",
                legacySongJson = "{\"id\":7}",
                legacyQueueJson = "",
                legacyQueueIndex = 0,
                legacyPositionMs = 199_500L,
                legacyPlayMode = PlayMode.Sequential.name,
                parseLegacySong = { song(7) },
            )!!

        assertEquals(0L, restored.snapshot.positionMs)
    }

    @Test
    fun blankLegacySongReturnsNullWithoutParsing() {
        val calls = AtomicInteger(0)

        val restored =
            PlaybackRestorePolicy.resolve(
                snapshotJson = "",
                legacySongJson = "   ",
                legacyQueueJson = "",
                legacyQueueIndex = 0,
                legacyPositionMs = 0L,
                legacyPlayMode = "LoopAll",
                parseLegacySong = {
                    calls.incrementAndGet()
                    song(1)
                },
            )

        assertNull(restored)
        assertEquals(0, calls.get())
    }

    @Test
    fun unparsableLegacySongReturnsNull() {
        val restored =
            PlaybackRestorePolicy.resolve(
                snapshotJson = "{\"queue\":[]}",
                legacySongJson = "corrupt",
                legacyQueueJson = "",
                legacyQueueIndex = 0,
                legacyPositionMs = 0L,
                legacyPlayMode = "LoopAll",
                parseLegacySong = { null },
            )

        assertNull(restored)
    }
}
