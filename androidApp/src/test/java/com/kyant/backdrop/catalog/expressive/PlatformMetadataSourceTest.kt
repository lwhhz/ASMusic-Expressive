package com.kyant.backdrop.catalog.expressive

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.SearchPlatformError
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QQ / 酷狗元数据来源（4.4.2）：
 * - 未登录/未启用时不发搜索请求，异常被注册表记为不可用，不影响网易云匹配；
 * - 已登录时复用单平台聚合搜索，把 Song 转成统一候选；
 * - 搜索返回平台错误（如酷狗 152）且无歌曲时抛错，不伪装成“没匹配到”。
 */
class PlatformMetadataSourceTest {
    private fun qqSong() =
        Song(
            id = 9001L,
            name = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            durationMs = 269_000L,
            coverUrl = "https://y.gtimg.cn/cover.jpg",
            platform = MusicPlatform.QQMusic,
            sourceId = "0039MnYb0qxYhV",
            platformExtra = "003Qui1q2u1Zho",
        )

    private val neteaseSource =
        NeteaseMetadataSource(
            searchProvider = {
                SearchResults(
                    songs =
                        listOf(
                            Song(
                                id = 42L,
                                name = "晴天",
                                artist = "周杰伦",
                                album = "叶惠美",
                                durationMs = 269_000L,
                                platform = MusicPlatform.Netease,
                            ),
                        ),
                )
            },
        )

    @Test
    fun disabledPlatformSourceSkipsSearchAndRegistryStillUsesNetease() =
        runBlocking {
            var qqCalls = 0
            val qqSource =
                PlatformMetadataSource(
                    platform = MusicPlatform.QQMusic,
                    isAvailable = { false },
                    searchProvider = { _, _ ->
                        qqCalls++
                        SearchResults(songs = listOf(qqSong()))
                    },
                )
            val unavailable = ArrayList<MusicPlatform>()
            val registry =
                MetadataSourceRegistry(
                    sources = listOf(neteaseSource, qqSource),
                    onSourceUnavailable = { platform, _ -> unavailable += platform },
                )

            assertThrows(IllegalStateException::class.java) {
                runBlocking { qqSource.search("晴天") }
            }
            assertEquals(0, qqCalls)

            val results = registry.search("晴天 周杰伦")
            assertEquals(1, results.size)
            assertEquals(MusicPlatform.Netease, results.single().platform)
            assertEquals(0, qqCalls)
            assertEquals(listOf(MusicPlatform.QQMusic), unavailable)
        }

    @Test
    fun enabledPlatformSourceConvertsSongsAndUsesSinglePlatformProvider() =
        runBlocking {
            val calls = ArrayList<Pair<MusicPlatform, String>>()
            val source =
                PlatformMetadataSource(
                    platform = MusicPlatform.Kugou,
                    isAvailable = { true },
                    searchProvider = { platform, query ->
                        calls += platform to query
                        SearchResults(songs = listOf(qqSong().copy(platform = MusicPlatform.Kugou, sourceId = "HASH1")))
                    },
                )

            val results = source.search("晴天 周杰伦")
            assertEquals(listOf(MusicPlatform.Kugou to "晴天 周杰伦"), calls)
            val candidate = results.single()
            assertEquals(MusicPlatform.Kugou, candidate.platform)
            assertEquals("HASH1", candidate.sourceId)
            assertEquals("晴天", candidate.name)
            assertEquals("周杰伦", candidate.artist)
            assertEquals("叶惠美", candidate.album)
            assertEquals(269_000L, candidate.durationMs)
        }

    @Test
    fun platformErrorWithoutSongsIsReportedAndDoesNotBreakNetease() =
        runBlocking {
            val failingKugou =
                PlatformMetadataSource(
                    platform = MusicPlatform.Kugou,
                    isAvailable = { true },
                    searchProvider = { _, _ ->
                        SearchResults(
                            platformErrors =
                                listOf(SearchPlatformError(MusicPlatform.Kugou, "酷狗登录已失效，请重新登录")),
                        )
                    },
                )
            val unavailable = ArrayList<Pair<MusicPlatform, String>>()
            val registry =
                MetadataSourceRegistry(
                    sources = listOf(neteaseSource, failingKugou),
                    onSourceUnavailable = { platform, error ->
                        unavailable += platform to (error.message ?: "")
                    },
                )

            val error =
                assertThrows(IllegalStateException::class.java) {
                    runBlocking { failingKugou.search("晴天") }
                }
            assertEquals("酷狗登录已失效，请重新登录", error.message)

            val results = registry.search("晴天 周杰伦")
            assertTrue(results.isNotEmpty())
            assertEquals(MusicPlatform.Netease, results.first().platform)
            assertEquals(listOf(MusicPlatform.Kugou), unavailable.map { it.first })
            assertEquals("酷狗登录已失效，请重新登录", unavailable.single().second)
        }
}
