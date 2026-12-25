package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentBoundaryTest {
    @Test
    fun qqKugouAndLocalCommentsNeverCallNetease() =
        runBlocking {
            val calls = mutableListOf<Long>()
            val netease: suspend (Long) -> List<com.kyant.backdrop.catalog.appstore.music.CommentItem> = { id ->
                calls += id
                emptyList()
            }
            val qq =
                Song(
                    id = 1L,
                    name = "QQ 歌",
                    artist = "歌手",
                    platform = MusicPlatform.QQMusic,
                    sourceId = "qqMid",
                    platformExtra = "qqSongId",
                )
            val kugou =
                Song(
                    id = 2L,
                    name = "酷狗歌",
                    artist = "歌手",
                    platform = MusicPlatform.Kugou,
                    sourceId = "kgHash",
                    platformExtra = "mixId",
                )
            val local =
                Song(
                    id = 3L,
                    name = "本地歌",
                    artist = "歌手",
                    platform = MusicPlatform.Local,
                    sourceId = "file",
                )

            assertTrue(loadCommentsFor(qq, netease).isEmpty())
            assertTrue(loadCommentsFor(kugou, netease).isEmpty())
            assertTrue(loadCommentsFor(local, netease).isEmpty())
            assertTrue("QQ/酷狗/本地不得触发网易云评论请求", calls.isEmpty())
        }

    @Test
    fun neteaseCommentsKeepUsingSourceIdOrFallbackId() =
        runBlocking {
            val calls = mutableListOf<Long>()
            val netease: suspend (Long) -> List<com.kyant.backdrop.catalog.appstore.music.CommentItem> = { id ->
                calls += id
                emptyList()
            }
            val withSourceId =
                Song(
                    id = 10L,
                    name = "网易云歌",
                    artist = "歌手",
                    platform = MusicPlatform.Netease,
                    sourceId = "98765",
                )
            val fallbackId =
                Song(
                    id = 11L,
                    name = "网易云歌 2",
                    artist = "歌手",
                    platform = MusicPlatform.Netease,
                    sourceId = "local-cache-id",
                )

            assertTrue(loadCommentsFor(withSourceId, netease).isEmpty())
            assertTrue(loadCommentsFor(fallbackId, netease).isEmpty())
            assertEquals(listOf(98765L, 11L), calls)
        }
}
