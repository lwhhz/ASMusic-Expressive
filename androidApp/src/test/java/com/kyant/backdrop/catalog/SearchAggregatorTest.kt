package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.AlbumBrief
import com.kyant.backdrop.catalog.appstore.music.ArtistBrief
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.SearchPlatformError
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 聚合搜索：合并去重规则（SearchMerger）+ 并发编排与缓存策略（SearchAggregator）。
 *
 * 所有网络调用替换为假实现，重点验证：
 * - 同名+同歌手+时长差 ≤3s 才合并，并合并来源 tag / variants；
 * - 全部或部分平台失败时带错误返回且不写聚合缓存；
 * - 缓存命中时不再请求上游；单平台网易云直通。
 */
class SearchAggregatorTest {
    private fun song(
        name: String,
        artist: String = "Artist",
        durationMs: Long = 200_000L,
        platform: MusicPlatform = MusicPlatform.Netease,
        id: Long = 1L,
        sourceId: String = "",
        album: String = "",
        albumSourceId: String = "",
        artistSourceId: String = "",
    ) = Song(
        id = id,
        name = name,
        artist = artist,
        durationMs = durationMs,
        platform = platform,
        sourceId = sourceId,
        album = album,
        albumSourceId = albumSourceId,
        artistSourceId = artistSourceId,
    )

    // ---- SearchMerger ----

    @Test
    fun mergeDeduplicatesSameNameArtistWithinThreeSeconds() {
        val wy = song("晴天", "周杰伦", 269_000L, MusicPlatform.Netease, id = 10L)
        val qq = song("晴 天", "周杰伦", 271_500L, MusicPlatform.QQMusic, id = 20L, sourceId = "mid1")
        val kg = song("晴天", "周杰伦", 280_000L, MusicPlatform.Kugou, id = 30L, sourceId = "hash1")

        val merged =
            SearchMerger.merge(
                listOf(
                    MusicPlatform.Netease to SearchResults(songs = listOf(wy)),
                    MusicPlatform.QQMusic to SearchResults(songs = listOf(qq)),
                    MusicPlatform.Kugou to SearchResults(songs = listOf(kg)),
                ),
            )

        // wy 与 qq 合并；kg 时长差 11s 不合并
        assertEquals(2, merged.songs.size)
        val first = merged.songs[0]
        assertEquals(MusicPlatform.Netease, first.platform)
        assertEquals(listOf(MusicPlatform.Netease, MusicPlatform.QQMusic), first.tags)
        assertEquals(2, first.variants.size)
        assertEquals(listOf(MusicPlatform.Netease, MusicPlatform.QQMusic), first.variants.map { it.platform })
        assertEquals(listOf(MusicPlatform.Kugou), merged.songs[1].tags)
    }

    @Test
    fun mergeNormalizesCaseAndPunctuationAndCapsAtSixty() {
        val a = song("Hello, World!", "The Band", 180_000L, MusicPlatform.Netease, id = 1L)
        val b = song("hello world", "the band", 180_500L, MusicPlatform.QQMusic, id = 2L, sourceId = "m")

        val merged =
            SearchMerger.merge(
                listOf(
                    MusicPlatform.Netease to SearchResults(songs = listOf(a)),
                    MusicPlatform.QQMusic to SearchResults(songs = listOf(b)),
                ),
            )
        assertEquals(1, merged.songs.size)
        assertEquals(2, merged.songs[0].tags.size)

        val many = (1L..70L).map { song("song$it", id = it) }
        val capped = SearchMerger.merge(listOf(MusicPlatform.Netease to SearchResults(songs = many)))
        assertEquals(60, capped.songs.size)
    }

    @Test
    fun mergeKeepsUpstreamGroupsAndAppendsDerivedAlbumAndArtist() {
        val netease =
            song("N", "A", platform = MusicPlatform.Netease, id = 1L, album = "Al", albumSourceId = "ignored", artistSourceId = "ignored")
        val qq =
            song(
                "Q1",
                "周杰伦/方文山",
                platform = MusicPlatform.QQMusic,
                id = 2L,
                sourceId = "m1",
                album = "叶惠美",
                albumSourceId = "alb1",
                artistSourceId = "art1",
            )
        val qq2 =
            song(
                "Q2",
                "周杰伦",
                platform = MusicPlatform.QQMusic,
                id = 3L,
                sourceId = "m2",
                album = "叶惠美",
                albumSourceId = "alb1",
                artistSourceId = "art1",
            )
        val upstreamArtist = ArtistBrief(id = 5L, name = "上游艺人", coverUrl = null, platform = MusicPlatform.QQMusic, sourceId = "u1")
        val upstreamAlbum =
            AlbumBrief(id = 6L, name = "上游专辑", artist = "x", coverUrl = null, platform = MusicPlatform.QQMusic, sourceId = "u2")

        val merged =
            SearchMerger.merge(
                listOf(
                    MusicPlatform.Netease to SearchResults(songs = listOf(netease)),
                    MusicPlatform.QQMusic to
                        SearchResults(
                            songs = listOf(qq, qq2),
                            artists = listOf(upstreamArtist),
                            albums = listOf(upstreamAlbum),
                        ),
                ),
            )

        // 上游分组保留；QQ 反推 1 个专辑（同 albumSourceId 去重）与 1 个艺人（同 artistSourceId 去重）；网易云不反推
        assertEquals(2, merged.albums.size)
        assertTrue(merged.albums.any { it.sourceId == "alb1" && it.platform == MusicPlatform.QQMusic })
        assertEquals(2, merged.artists.size)
        val derived = merged.artists.first { it.sourceId == "art1" }
        assertEquals("周杰伦", derived.name)
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T001R300x300M000art1.jpg",
            derived.coverUrl,
        )
    }

    @Test
    fun mergeCombinesGroupsFromEveryPlatformAndDeduplicatesBySourceId() {
        val wySong =
            song(
                "七里香",
                "周杰伦",
                platform = MusicPlatform.Netease,
                id = 1L,
                album = "七里香",
                albumSourceId = "wy-alb",
                artistSourceId = "wy-art",
            )
        val kgSong =
            song(
                "七里香",
                "周杰伦",
                platform = MusicPlatform.Kugou,
                id = 2L,
                sourceId = "hash1",
                album = "七里香",
                albumSourceId = "960399",
                artistSourceId = "3520",
            )
        val wyArtist = ArtistBrief(10L, "网易云周杰伦", "https://wy/a.jpg", MusicPlatform.Netease, "wy-art")
        val wyAlbum = AlbumBrief(11L, "七里香", "周杰伦", "https://wy/b.jpg", MusicPlatform.Netease, "wy-alb")
        val kgArtist = ArtistBrief(3520L, "周杰伦", "https://imge.kugou.com/avatar.jpg", MusicPlatform.Kugou, "3520")
        // 酷狗上游专辑 id 是真实 albumid；反推的同一专辑 id 是合成歌曲 id，按 platform+sourceId 去重后应只留上游分组。
        val kgUpstreamAlbum = AlbumBrief(960399L, "七里香（精装）", "周杰伦", "https://imge.kugou.com/cover.jpg", MusicPlatform.Kugou, "960399")
        val kgDerivedSameAlbum = AlbumBrief(2L, "七里香", "周杰伦", "https://imge.kugou.com/cover2.jpg", MusicPlatform.Kugou, "960399")

        val merged =
            SearchMerger.merge(
                listOf(
                    MusicPlatform.Netease to
                        SearchResults(songs = listOf(wySong), albums = listOf(wyAlbum), artists = listOf(wyArtist)),
                    MusicPlatform.Kugou to
                        SearchResults(songs = listOf(kgSong), albums = listOf(kgUpstreamAlbum), artists = listOf(kgArtist)),
                ),
            )

        assertEquals(listOf("wy-art", "3520"), merged.artists.map { it.sourceId })
        assertEquals(listOf("wy-alb", "960399"), merged.albums.map { it.sourceId })
        // 同 sourceId 上游分组优先，不被反推结果覆盖
        assertEquals("七里香（精装）", merged.albums.first { it.sourceId == "960399" }.name)
        assertTrue(merged.albums.none { it.id == kgDerivedSameAlbum.id })
        assertEquals(1, merged.songs.size)
        assertEquals(listOf(MusicPlatform.Netease, MusicPlatform.Kugou), merged.songs.single().tags)
    }

    @Test
    fun kugouGroupsSurviveAggregatedCacheRoundTrip() =
        runBlocking {
            val f = Fakes()
            val agg = aggregator(f)
            val kgAlbum = AlbumBrief(960399L, "最伟大的作品", "周杰伦", "https://imge.kugou.com/cover.jpg", MusicPlatform.Kugou, "960399")
            val kgArtist = ArtistBrief(3520L, "周杰伦", "https://imge.kugou.com/avatar.jpg", MusicPlatform.Kugou, "3520")
            f.kugou = {
                SearchResults(
                    songs =
                        listOf(
                            Song(
                                id = 30L,
                                name = "晴天",
                                artist = "周杰伦",
                                platform = MusicPlatform.Kugou,
                                sourceId = "hash1",
                                platformExtra = "mix-30",
                                albumSourceId = "960399",
                                artistSourceId = "3520",
                            ),
                        ),
                    albums = listOf(kgAlbum),
                    artists = listOf(kgArtist),
                )
            }

            val first = agg.searchMulti("周杰伦", listOf(MusicPlatform.Kugou))
            assertEquals(listOf("search13:kg:周杰伦"), f.cacheWrites)
            assertEquals(listOf("960399"), first.albums.map { it.sourceId })
            assertEquals(listOf("3520"), first.artists.map { it.sourceId })

            // 重新从 JSON 读出，分组字段（platform/sourceId/coverUrl）不能丢
            val restored = searchFromJson(f.cache["search13:kg:周杰伦"]!!)
            assertEquals("周杰伦", restored.artists.single().name)
            assertEquals(MusicPlatform.Kugou, restored.artists.single().platform)
            assertEquals("https://imge.kugou.com/avatar.jpg", restored.artists.single().coverUrl)
            assertEquals("最伟大的作品", restored.albums.single().name)
            assertEquals("960399", restored.albums.single().sourceId)
            val restoredSong = restored.songs.single()
            assertEquals("mix-30", restoredSong.platformExtra)
            assertEquals("960399", restoredSong.albumSourceId)
            assertEquals("3520", restoredSong.artistSourceId)

            f.kugouCalls.clear()
            val second = agg.searchMulti("周杰伦", listOf(MusicPlatform.Kugou))
            assertTrue("第二次应命中 search13 缓存", f.kugouCalls.isEmpty())
            assertEquals("最伟大的作品", second.albums.single().name)
        }

    // ---- SearchAggregator ----

    private class Fakes {
        val cache = HashMap<String, JSONObject>()
        val cacheWrites = CopyOnWriteArrayList<String>()
        val remembered = CopyOnWriteArrayList<Int>()
        val neteaseCalls = CopyOnWriteArrayList<String>()
        val qqCalls = CopyOnWriteArrayList<String>()
        val kugouCalls = CopyOnWriteArrayList<String>()
        var netease: suspend (String) -> SearchResults = { SearchResults() }
        var qq: suspend (String) -> SearchResults? = { SearchResults() }
        var kugou: suspend (String) -> SearchResults? = { SearchResults() }
        var nodeReady = true
        var effective: List<MusicPlatform> = listOf(MusicPlatform.Netease)
    }

    private fun aggregator(f: Fakes) =
        SearchAggregator(
            readCache = { key -> f.cache[key] },
            writeCache = { key, data ->
                f.cacheWrites.add(key)
                f.cache[key] = data
            },
            rememberSongs = { songs -> f.remembered.add(songs.size) },
            searchNetease = { q ->
                f.neteaseCalls.add(q)
                f.netease(q)
            },
            ensureNodeReady = { f.nodeReady },
            searchQq = { q ->
                f.qqCalls.add(q)
                f.qq(q)
            },
            searchKugou = { q ->
                f.kugouCalls.add(q)
                f.kugou(q)
            },
            effectivePlatforms = { f.effective },
        )

    @Test
    fun blankQueryShortCircuitsAndSingleNeteaseBypassesAggregationCache() =
        runBlocking {
            val f = Fakes()
            val agg = aggregator(f)
            f.netease = { q -> SearchResults(songs = listOf(song("hit:$q"))) }

            assertTrue(agg.searchMulti("   ", emptyList()).isEmpty)
            assertTrue(f.neteaseCalls.isEmpty())

            val result = agg.searchMulti("晴天", listOf(MusicPlatform.Netease))
            assertEquals("hit:晴天", result.songs.single().name)
            assertEquals(listOf("晴天"), f.neteaseCalls)
            assertTrue("单平台直通不应读写聚合缓存", f.cacheWrites.isEmpty())
        }

    @Test
    fun aggregatedCacheHitSkipsUpstreamCalls() =
        runBlocking {
            val f = Fakes()
            val agg = aggregator(f)
            val cachedSong = song("缓存命中")
            f.cache["search13:wy+tx:晴天"] = searchToJson(SearchResults(songs = listOf(cachedSong)))

            val result = agg.searchMulti("晴天", listOf(MusicPlatform.QQMusic, MusicPlatform.Netease))

            assertEquals("缓存命中", result.songs.single().name)
            assertEquals(listOf(1), f.remembered)
            assertTrue(f.neteaseCalls.isEmpty())
            assertTrue(f.qqCalls.isEmpty())
            assertTrue(f.cacheWrites.isEmpty())
        }

    @Test
    fun multiPlatformSuccessWritesCacheAndRemembersSongs() =
        runBlocking {
            val f = Fakes()
            val agg = aggregator(f)
            f.netease = { SearchResults(songs = listOf(song("晴天", durationMs = 200_000L, id = 1L))) }
            f.qq = {
                SearchResults(
                    songs = listOf(song("晴天", durationMs = 201_000L, platform = MusicPlatform.QQMusic, id = 2L, sourceId = "mid")),
                )
            }

            val result = agg.searchMulti(" 晴天 ", listOf(MusicPlatform.QQMusic, MusicPlatform.Netease))

            assertEquals(listOf("晴天"), f.neteaseCalls)
            assertEquals(listOf("晴天"), f.qqCalls)
            assertEquals(1, result.songs.size)
            assertEquals(listOf(MusicPlatform.Netease, MusicPlatform.QQMusic), result.songs[0].tags)
            assertEquals(listOf("search13:wy+tx:晴天"), f.cacheWrites)
            assertEquals(listOf(1), f.remembered)
            assertTrue(result.platformErrors.isEmpty())
        }

    @Test
    fun partialFailureKeepsResultsAndErrorButDoesNotCache() =
        runBlocking {
            val f = Fakes()
            val agg = aggregator(f)
            f.netease = { SearchResults(songs = listOf(song("晴天", id = 1L))) }
            f.nodeReady = false
            f.qq = { error("QQ 不应被调用") }

            val result = agg.searchMulti("晴天", listOf(MusicPlatform.Netease, MusicPlatform.QQMusic))

            assertEquals(1, result.songs.size)
            assertEquals(1, result.platformErrors.size)
            assertEquals(MusicPlatform.QQMusic, result.platformErrors.first().platform)
            assertEquals("QQ 音乐搜索失败，请检查网络或本地服务", result.platformErrors.first().message)
            assertTrue(f.qqCalls.isEmpty())
            assertTrue("有平台失败时不写聚合缓存", f.cacheWrites.isEmpty())
            assertEquals(listOf(1), f.remembered)
        }

    @Test
    fun allPlatformsFailReturnsErrorsWithoutFallback() =
        runBlocking {
            val f = Fakes()
            val agg = aggregator(f)
            f.netease = { throw IllegalStateException("boom") }
            f.kugou = { null }

            val result = agg.searchMulti("晴天", listOf(MusicPlatform.Netease, MusicPlatform.Kugou))

            assertTrue(result.songs.isEmpty())
            assertEquals(2, result.platformErrors.size)
            // 网易云异常保留原消息；酷狗空结果给出友好错误
            assertEquals("boom", result.platformErrors.first { it.platform == MusicPlatform.Netease }.message)
            assertEquals(
                "酷狗音乐搜索失败，请检查网络或本地服务",
                result.platformErrors.first { it.platform == MusicPlatform.Kugou }.message,
            )
            assertTrue(f.cacheWrites.isEmpty())
            assertTrue(f.remembered.isEmpty())
        }

    @Test
    fun neteaseEmptyResultWithPlatformErrorSurfacesAsError() =
        runBlocking {
            val f = Fakes()
            val agg = aggregator(f)
            f.netease = {
                SearchResults(platformErrors = listOf(SearchPlatformError(MusicPlatform.Netease, "登录已失效")))
            }
            f.qq = { SearchResults() }

            val result = agg.searchMulti("晴天", listOf(MusicPlatform.Netease, MusicPlatform.QQMusic))

            val neteaseError = result.platformErrors.first { it.platform == MusicPlatform.Netease }
            assertEquals("登录已失效", neteaseError.message)
            // QQ 正常返回空结果不算错误
            assertEquals(1, result.platformErrors.size)
            assertFalse(result.platformErrors.any { it.platform == MusicPlatform.QQMusic })
            assertTrue(f.cacheWrites.isEmpty())
        }

    @Test
    fun emptyPlatformsFallBackToEffectiveOrNetease() =
        runBlocking {
            val f = Fakes()
            val agg = aggregator(f)
            f.effective = emptyList()
            f.netease = { q -> SearchResults(songs = listOf(song(q))) }

            val result = agg.searchMulti("晴天", emptyList())
            assertEquals(1, result.songs.size)
            assertEquals(listOf("晴天"), f.neteaseCalls)
        }
}
