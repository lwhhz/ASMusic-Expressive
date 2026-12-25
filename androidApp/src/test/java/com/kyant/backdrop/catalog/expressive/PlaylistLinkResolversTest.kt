package com.kyant.backdrop.catalog.expressive

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistLinkResolversTest {
    private class RouteTransport(
        private val routes: List<Pair<(PlaylistHttpRequest) -> Boolean, PlaylistHttpResponse>>,
    ) : PlaylistHttpTransport {
        val requests = mutableListOf<PlaylistHttpRequest>()

        override suspend fun execute(request: PlaylistHttpRequest): PlaylistHttpResponse {
            requests += request
            val route = routes.firstOrNull { it.first(request) } ?: error("未预期的请求：${request.url}")
            return route.second
        }
    }

    private class FakeExampleResolver : PlaylistLinkResolver {
        override val platformId: String = "fixture"
        override val platformName: String = "示例平台"
        override val allowedDomains: Set<String> = setOf("music.example.com")

        override fun matches(url: PlaylistUrl): Boolean = url.isHostUnder("music.example.com")

        override suspend fun resolve(
            url: PlaylistUrl,
            http: PlaylistHttpClient,
        ): PlaylistResolveResult {
            val fetched =
                http.get(url.raw) as? PlaylistFetchResult.Success
                    ?: return PlaylistResolveResult.Failed(PlaylistResolveFailure.Network, "假平台请求失败")
            return PlaylistResolveResult.Success(
                SourcePlaylist(
                    platform = platformId,
                    platformName = platformName,
                    playlistId = "42",
                    title = fetched.body.trim(),
                    entries =
                        listOf(
                            SourcePlaylistEntry(
                                title = "示例歌曲",
                                artists = listOf("示例歌手"),
                                durationMs = 1_000L,
                                platformTrackId = "t1",
                            ),
                        ),
                    sourceUrl = url.raw,
                ),
            )
        }
    }

    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/playlistlinks/$name")) { "缺少 fixture：$name" }
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

    private fun route(
        match: (PlaylistHttpRequest) -> Boolean,
        response: PlaylistHttpResponse,
    ): Pair<(PlaylistHttpRequest) -> Boolean, PlaylistHttpResponse> = match to response

    private fun routeUrl(
        fragment: String,
        response: PlaylistHttpResponse,
    ): Pair<(PlaylistHttpRequest) -> Boolean, PlaylistHttpResponse> = route({ it.url.contains(fragment) }, response)

    @Test
    fun extractorFindsFirstLinkTrimsPunctuationAndRejectsUnsafeUrls() {
        val found = PlaylistLinkExtractor.extract("分享歌单：https://music.163.com/playlist?id=3778678，快来听")
        assertTrue(found is PlaylistLinkExtraction.Found)
        val url = (found as PlaylistLinkExtraction.Found).url
        assertEquals("music.163.com", url.host)
        assertEquals("3778678", url.queryValue("id"))

        val fragment = PlaylistLinkExtractor.extract("https://music.163.com/#/playlist?id=12345")
        assertTrue(fragment is PlaylistLinkExtraction.Found)
        val fragmentUrl = (fragment as PlaylistLinkExtraction.Found).url
        assertEquals("/playlist", fragmentUrl.effectivePath)
        assertEquals("12345", fragmentUrl.queryValue("id"))

        val multi = PlaylistLinkExtractor.extract("先看 http://music.163.com/playlist?id=1 再看 https://music.163.com/playlist?id=2")
        val rejected = multi as PlaylistLinkExtraction.Rejected
        assertTrue(rejected.message.contains("HTTPS"))

        assertTrue(PlaylistLinkExtractor.extract("没有链接，只是文字") is PlaylistLinkExtraction.Missing)
        val unsafeUrls =
            listOf(
                "https://127.0.0.1/playlist?id=1",
                "https://localhost/playlist?id=1",
                "https://music.163.com:8443/playlist?id=1",
                "https://user:pass@music.163.com/playlist?id=1",
            )
        unsafeUrls.forEach { raw ->
            val rejectedUrl = PlaylistLinkExtractor.extract(raw)
            assertTrue("应拒绝 $raw", rejectedUrl is PlaylistLinkExtraction.Rejected)
        }
    }

    @Test
    fun registryIdentifiesSupportedUnsupportedAndUnknownPlatforms() {
        val registry = defaultPlaylistLinkResolverRegistry()
        assertEquals(
            listOf("网易云音乐", "QQ 音乐", "酷狗音乐", "Spotify", "Apple Music", "Deezer", "YouTube Music"),
            registry.supportedPlatforms,
        )
        val supported =
            registry.identify("分享 https://y.music.163.com/m/playlist?id=3778678") as PlaylistLinkIdentity.Supported
        assertEquals(SourcePlaylistPlatforms.NETEASE, supported.platformId)

        val kuwo = registry.identify("https://www.kuwo.cn/playlist_detail/2762987123") as PlaylistLinkIdentity.Unsupported
        assertEquals("酷我音乐", kuwo.platformName)
        assertTrue(kuwo.message.contains("暂不支持该平台链接"))
        val qishui = registry.identify("https://music.douyin.com/qishui/share/playlist?x=1") as PlaylistLinkIdentity.Unsupported
        assertEquals("汽水音乐", qishui.platformName)

        val unknown = registry.identify("https://example.com/playlist/1") as PlaylistLinkIdentity.Unsupported
        assertNull(unknown.platformName)
        assertEquals("暂不支持该平台链接", unknown.message)

        val invalid = registry.identify("看看这个") as PlaylistLinkIdentity.Invalid
        assertTrue(invalid.message.contains("没有找到链接"))
    }

    @Test
    fun neteaseFixtureParsesPlaylistAndRequiresCompleteTracks() =
        runBlocking {
            val transport =
                RouteTransport(
                    listOf(
                        routeUrl(
                            "api/v6/playlist/detail?id=3778678",
                            PlaylistHttpResponse(200, fixture("netease_playlist_detail.json")),
                        ),
                    ),
                )
            val result =
                defaultPlaylistLinkResolverRegistry()
                    .resolve("分享《热歌榜》https://music.163.com/playlist?id=3778678", transport)
            val source = (result as PlaylistResolveResult.Success).playlist
            assertEquals(SourcePlaylistPlatforms.NETEASE, source.platform)
            assertEquals("网易云音乐", source.platformName)
            assertEquals("3778678", source.playlistId)
            assertEquals("热歌榜", source.title)
            assertEquals(
                "https://p1.music.126.net/0SUEG8yDACfx0Bw2MYFv4Q==/109951170048519512.jpg",
                source.coverUrl,
            )
            assertEquals(2, source.entries.size)
            val first = source.entries[0]
            assertEquals("两 难", first.title)
            assertEquals(listOf("加木"), first.artists)
            assertEquals("两 难", first.album)
            assertEquals(170_000L, first.durationMs)
            assertEquals("2163210456", first.platformTrackId)
            assertEquals("伞", source.entries[1].title)
            assertEquals(listOf("江辰"), source.entries[1].artists)
            assertEquals("https://music.163.com/", transport.requests.single().headers["Referer"])

            val fragmentTransport =
                RouteTransport(
                    listOf(
                        routeUrl(
                            "api/v6/playlist/detail?id=3778678",
                            PlaylistHttpResponse(200, fixture("netease_playlist_detail.json")),
                        ),
                    ),
                )
            assertTrue(
                defaultPlaylistLinkResolverRegistry()
                    .resolve("https://music.163.com/#/playlist?id=3778678", fragmentTransport) is PlaylistResolveResult.Success,
            )

            val reachedIds = mutableListOf<Long>()
            val provider =
                NeteasePlaylistTracksProvider { id ->
                    reachedIds += id
                    listOf(SourcePlaylistEntry("由宿主补齐", listOf("歌手"), platformTrackId = "9"))
                }
            val withProvider =
                defaultPlaylistLinkResolverRegistry(provider)
                    .resolve("https://music.163.com/playlist?id=3778678", transport)
            val provided = (withProvider as PlaylistResolveResult.Success).playlist
            assertEquals(listOf(3778678L), reachedIds)
            assertEquals(listOf("由宿主补齐"), provided.entries.map { it.title })

            val incomplete =
                defaultPlaylistLinkResolverRegistry()
                    .resolve(
                        "https://music.163.com/playlist?id=3778678",
                        RouteTransport(
                            listOf(
                                routeUrl(
                                    "playlist/detail",
                                    PlaylistHttpResponse(200, """{"playlist":{"name":"大歌单","trackCount":200,"tracks":[]}}"""),
                                ),
                            ),
                        ),
                    ) as PlaylistResolveResult.Failed
            assertEquals(PlaylistResolveFailure.Parse, incomplete.kind)

            val empty =
                defaultPlaylistLinkResolverRegistry()
                    .resolve(
                        "https://music.163.com/playlist?id=3778678",
                        RouteTransport(
                            listOf(
                                routeUrl(
                                    "playlist/detail",
                                    PlaylistHttpResponse(200, """{"playlist":{"name":"空歌单","trackCount":0,"tracks":[]}}"""),
                                ),
                            ),
                        ),
                    ) as PlaylistResolveResult.Failed
            assertEquals(PlaylistResolveFailure.Empty, empty.kind)
        }

    @Test
    fun neteaseShortLinkFollowsRedirectAndDoesNotSendCookies() =
        runBlocking {
            val transport =
                RouteTransport(
                    listOf(
                        routeUrl(
                            "https://163cn.tv/abc",
                            PlaylistHttpResponse(
                                status = 302,
                                headers = mapOf("Location" to "https://music.163.com/playlist?id=3778678"),
                            ),
                        ),
                        routeUrl(
                            "https://music.163.com/playlist?id=3778678",
                            PlaylistHttpResponse(200, "<html></html>"),
                        ),
                        routeUrl(
                            "api/v6/playlist/detail?id=3778678",
                            PlaylistHttpResponse(200, fixture("netease_playlist_detail.json")),
                        ),
                    ),
                )
            val result =
                defaultPlaylistLinkResolverRegistry()
                    .resolve("短链分享 https://163cn.tv/abc", transport)
            val source = (result as PlaylistResolveResult.Success).playlist
            assertEquals("3778678", source.playlistId)
            assertEquals(3, transport.requests.size)
            assertEquals("https://163cn.tv/abc", transport.requests[0].url)
            assertTrue(transport.requests[2].url.contains("api/v6/playlist/detail?id=3778678"))
            transport.requests.forEach { request ->
                assertTrue(request.headers.keys.none { it.equals("Cookie", ignoreCase = true) })
            }
        }

    @Test
    fun qqFixtureAndShortLinkRedirectParseWithReferer() =
        runBlocking {
            val transport =
                RouteTransport(
                    listOf(
                        routeUrl(
                            "fcg_ucc_getcdinfo_byids_cp.fcg",
                            PlaylistHttpResponse(200, fixture("qq_playlist.json")),
                        ),
                    ),
                )
            val result =
                defaultPlaylistLinkResolverRegistry()
                    .resolve(
                        "【QQ音乐】分享歌单：https://i.y.qq.com/n2/m/share/details/taoge.html?id=8033861539",
                        transport,
                    )
            val source = (result as PlaylistResolveResult.Success).playlist
            assertEquals(SourcePlaylistPlatforms.QQ, source.platform)
            assertEquals("8033861539", source.playlistId)
            assertEquals("\u3164\u3164的新发风向", source.title)
            assertEquals(
                "https://qpic.y.qq.com/music_cover/2pm5Nb2cMaPlwgenzP7GKvt7IoTrqqwNicwqAlVLMqstW47MBJlY2icg/300",
                source.coverUrl,
            )
            assertEquals(2, source.entries.size)
            val first = source.entries[0]
            assertEquals("我不难过", first.title)
            assertEquals(listOf("李荣浩"), first.artists)
            assertEquals("我不难过", first.album)
            assertEquals(298_000L, first.durationMs)
            assertEquals("0029ZA6u3rZBfb", first.platformTrackId)
            assertEquals("DEPENDS", source.entries[1].title)
            assertEquals(listOf("XG"), source.entries[1].artists)
            assertEquals(185_000L, source.entries[1].durationMs)
            assertEquals("https://y.qq.com/", transport.requests.single().headers["Referer"])
            assertTrue(
                transport.requests
                    .single()
                    .url
                    .contains("disstid=8033861539"),
            )

            val shortTransport =
                RouteTransport(
                    listOf(
                        routeUrl(
                            "https://c6.y.qq.com/base/fcgi-bin/u?__=abc",
                            PlaylistHttpResponse(
                                status = 302,
                                headers = mapOf("Location" to "https://y.qq.com/n/ryqq_v2/playlist/8033861539"),
                            ),
                        ),
                        routeUrl(
                            "https://y.qq.com/n/ryqq_v2/playlist/8033861539",
                            PlaylistHttpResponse(200, "<html></html>"),
                        ),
                        routeUrl(
                            "fcg_ucc_getcdinfo_byids_cp.fcg",
                            PlaylistHttpResponse(200, fixture("qq_playlist.json")),
                        ),
                    ),
                )
            val shortResult =
                defaultPlaylistLinkResolverRegistry()
                    .resolve("https://c6.y.qq.com/base/fcgi-bin/u?__=abc", shortTransport) as PlaylistResolveResult.Success
            assertEquals("8033861539", shortResult.playlist.playlistId)
            assertEquals(3, shortTransport.requests.size)
        }

    @Test
    fun kugouFixtureParsesPageInfoAndMobileTrackApi() =
        runBlocking {
            val transport =
                RouteTransport(
                    listOf(
                        routeUrl(
                            "www.kugou.com/yy/special/single/9956973.html",
                            PlaylistHttpResponse(200, fixture("kugou_special_page.html")),
                        ),
                        routeUrl(
                            "mobiles.kugou.com/api/v3/special/song",
                            PlaylistHttpResponse(200, fixture("kugou_special_song.json")),
                        ),
                    ),
                )
            val result =
                defaultPlaylistLinkResolverRegistry()
                    .resolve("https://www.kugou.com/yy/special/single/9956973.html", transport)
            val source = (result as PlaylistResolveResult.Success).playlist
            assertEquals(SourcePlaylistPlatforms.KUGOU, source.platform)
            assertEquals("9956973", source.playlistId)
            assertEquals("抖音刷屏流行热歌｜全网爆款旋律合集", source.title)
            assertEquals("https://c1.kgimg.com/custom/150/20261127/20261127165022602939.jpg", source.coverUrl)
            assertEquals(3, source.entries.size)
            val first = source.entries[0]
            assertEquals("北京没有你", first.title)
            assertEquals(listOf("z阿康"), first.artists)
            assertEquals(247_000L, first.durationMs)
            assertEquals("84F2B52A45C39FC1C1AB1D883FCAA7BF", first.platformTrackId)
            assertEquals("慌啥子嘛", source.entries[1].title)
            assertEquals(listOf("村口吴老二"), source.entries[1].artists)
            assertEquals("时过境迁", source.entries[2].title)
            assertEquals(listOf("苏艺馨Chency"), source.entries[2].artists)
            assertTrue(!source.truncated)
            assertTrue(transport.requests[1].url.contains("specialid=9956973&page=1&pagesize=100"))

            val mobileUrl = PlaylistUrl.parseOrNull("https://m.kugou.com/plist/list/9956973")!!
            assertEquals("9956973", KugouPlaylistLinkResolver.extractSpecialId(mobileUrl))
        }

    @Test
    fun spotifyFixtureParsesEntityAndShortTrackIsRejected() =
        runBlocking {
            val transport =
                RouteTransport(
                    listOf(
                        routeUrl(
                            "https://open.spotify.com/embed/playlist/37i9dQZF1DXcBWIGoYBM5M",
                            PlaylistHttpResponse(200, fixture("spotify_embed_playlist.html")),
                        ),
                    ),
                )
            val result =
                defaultPlaylistLinkResolverRegistry()
                    .resolve("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc", transport)
            val source = (result as PlaylistResolveResult.Success).playlist
            assertEquals(SourcePlaylistPlatforms.SPOTIFY, source.platform)
            assertEquals("37i9dQZF1DXcBWIGoYBM5M", source.playlistId)
            assertEquals("Today’s Top Hits", source.title)
            assertEquals("https://i.scdn.co/image/ab67706f000000029b225159885d147e0f77859c", source.coverUrl)
            assertEquals(3, source.entries.size)
            val first = source.entries[0]
            assertEquals("BbY WOW", first.title)
            assertEquals(listOf("KAROL G", "Judeline", "rusowsky"), first.artists)
            assertEquals(225_834L, first.durationMs)
            assertEquals("3h5T5JypYU7huFiVYhv1dr", first.platformTrackId)
            assertEquals("Stop The Wedding!", source.entries[1].title)
            assertEquals(listOf("Ashe"), source.entries[1].artists)
            assertEquals("Housewife", source.entries[2].title)
            assertEquals(listOf("Tate McRae"), source.entries[2].artists)

            val noNetwork =
                PlaylistHttpTransport { error("单曲链接不应发起网络请求") }
            val single =
                defaultPlaylistLinkResolverRegistry()
                    .resolve("https://open.spotify.com/track/3h5T5JypYU7huFiVYhv1dr", noNetwork) as PlaylistResolveResult.Failed
            assertEquals(PlaylistResolveFailure.SingleTrack, single.kind)
        }

    @Test
    fun appleMusicFixtureParsesHeaderAndTrackLockups() =
        runBlocking {
            val shareUrl =
                "https://music.apple.com/us/playlist/todays-hits/pl.f4d106fed2bd41149aaacabb233eb5eb"
            val transport = RouteTransport(listOf(routeUrl(shareUrl, PlaylistHttpResponse(200, fixture("apple_playlist.html")))))
            val result = defaultPlaylistLinkResolverRegistry().resolve(shareUrl, transport)
            val source = (result as PlaylistResolveResult.Success).playlist
            assertEquals(SourcePlaylistPlatforms.APPLE_MUSIC, source.platform)
            assertEquals("f4d106fed2bd41149aaacabb233eb5eb", source.playlistId)
            assertEquals("Today’s Hits", source.title)
            assertNotNull(source.coverUrl)
            assertTrue(source.coverUrl!!.startsWith("https://is1-ssl.mzstatic.com/"))
            assertTrue(source.coverUrl!!.endsWith("/1000x1000bb.jpg"))
            assertEquals(3, source.entries.size)
            val first = source.entries[0]
            assertEquals("Housewife", first.title)
            assertEquals(listOf("Tate McRae"), first.artists)
            assertEquals("Housewife - Single", first.album)
            assertEquals(208_810L, first.durationMs)
            assertEquals("6822497774", first.platformTrackId)
            assertEquals("Nicole Kidman", source.entries[1].title)
            assertEquals(listOf("ADÉLA"), source.entries[1].artists)
            assertEquals("Stop The Wedding!", source.entries[2].title)
            assertEquals(listOf("Ashe"), source.entries[2].artists)
            assertTrue(!source.truncated)
        }

    @Test
    fun deezerFixtureAndNextPageParsing() =
        runBlocking {
            val fixtureTransport =
                RouteTransport(
                    listOf(
                        routeUrl(
                            "https://api.deezer.com/playlist/908622995",
                            PlaylistHttpResponse(200, fixture("deezer_playlist.json")),
                        ),
                    ),
                )
            val result =
                defaultPlaylistLinkResolverRegistry()
                    .resolve("https://www.deezer.com/en/playlist/908622995", fixtureTransport)
            val source = (result as PlaylistResolveResult.Success).playlist
            assertEquals(SourcePlaylistPlatforms.DEEZER, source.platform)
            assertEquals("908622995", source.playlistId)
            assertEquals("En mode 60", source.title)
            assertEquals(
                "https://cdn-images.dzcdn.net/images/playlist/4fd375a41c7779ed7deab64fb1194099/1000x1000-000000-80-0-0.jpg",
                source.coverUrl,
            )
            assertEquals(2, source.entries.size)
            val first = source.entries[0]
            assertEquals("Hey Jude (Remastered 2015)", first.title)
            assertEquals(listOf("The Beatles"), first.artists)
            assertEquals("1 (Remastered 2015)", first.album)
            assertEquals(429_000L, first.durationMs)
            assertEquals("GBUM71505902", first.isrc)
            assertEquals("116348632", first.platformTrackId)
            assertEquals("What a Wonderful World (Remastered)", source.entries[1].title)
            assertEquals(listOf("Louis Armstrong"), source.entries[1].artists)
            assertTrue(!source.truncated)

            val page1 =
                """{"id":111,"title":"分页歌单","nb_tracks":2,"tracks":{"data":[{"id":1,"title":"第一首","duration":100,"artist":{"name":"甲"},"album":{"title":"专辑"},"isrc":"AAA"}],"next":"https://api.deezer.com/playlist/111/tracks?index=1"}}"""
            val page2 =
                """{"data":[{"id":2,"title":"第二首","duration":120,"artist":{"name":"乙"},"album":{"title":"专辑二"},"isrc":"BBB"}],"next":null}"""
            val pagedTransport =
                RouteTransport(
                    listOf(
                        route({ it.url == "https://api.deezer.com/playlist/111" }, PlaylistHttpResponse(200, page1)),
                        routeUrl("tracks?index=1", PlaylistHttpResponse(200, page2)),
                    ),
                )
            val paged =
                defaultPlaylistLinkResolverRegistry()
                    .resolve("https://www.deezer.com/en/playlist/111", pagedTransport) as PlaylistResolveResult.Success
            assertEquals(listOf("第一首", "第二首"), paged.playlist.entries.map { it.title })
            assertEquals(2, pagedTransport.requests.size)
            assertTrue(!paged.playlist.truncated)
        }

    @Test
    fun youtubeMusicFixtureParsesInitialDataAndMarksContinuation() =
        runBlocking {
            val transport =
                RouteTransport(
                    listOf(
                        routeUrl(
                            "https://music.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI",
                            PlaylistHttpResponse(200, fixture("youtube_music_playlist.html")),
                        ),
                    ),
                )
            val result =
                defaultPlaylistLinkResolverRegistry()
                    .resolve("https://music.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", transport)
            val source = (result as PlaylistResolveResult.Success).playlist
            assertEquals(SourcePlaylistPlatforms.YOUTUBE_MUSIC, source.platform)
            assertEquals("PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", source.playlistId)
            assertEquals("Popular Music Videos", source.title)
            assertTrue(source.coverUrl!!.startsWith("https://yt3.googleusercontent.com/"))
            assertEquals(3, source.entries.size)
            val first = source.entries[0]
            assertEquals("BELLAKEO", first.title)
            assertEquals(listOf("Peso Pluma & Anitta"), first.artists)
            assertEquals(235_000L, first.durationMs)
            assertEquals("fOT0BUpITw8", first.platformTrackId)
            assertEquals("FN8", source.entries[1].title)
            assertEquals(listOf("Arcangel"), source.entries[1].artists)
            assertEquals(650_000L, source.entries[1].durationMs)
            assertEquals("NFvDHYMzj9U", source.entries[1].platformTrackId)
            val third = source.entries[2]
            assertTrue(third.title.startsWith("POR EL CONTRARIO"))
            assertEquals(listOf("Becky G", "Leonardo Aguilar & Ángela Aguilar"), third.artists)
            assertEquals(235_000L, third.durationMs)
            assertEquals("8c7KOGxeY3w", third.platformTrackId)
            assertTrue(!source.truncated)

            val withContinuation =
                fixture("youtube_music_playlist.html")
                    .replace(
                        "\\x22microformat\\x22",
                        "\\x22continuations\\x22:\\x5b\\x7b\\x22continuationCommand\\x22:\\x7b\\x22token\\x22:\\x22next\\x22\\x7d\\x7d\\x5d,\\x22microformat\\x22",
                    )
            assertTrue(withContinuation != fixture("youtube_music_playlist.html"))
            val truncatedTransport =
                RouteTransport(
                    listOf(
                        routeUrl(
                            "music.youtube.com/playlist",
                            PlaylistHttpResponse(200, withContinuation),
                        ),
                    ),
                )
            val truncated =
                defaultPlaylistLinkResolverRegistry()
                    .resolve(
                        "https://music.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI",
                        truncatedTransport,
                    ) as PlaylistResolveResult.Success
            assertTrue(truncated.playlist.truncated)

            val single =
                defaultPlaylistLinkResolverRegistry()
                    .resolve(
                        "https://music.youtube.com/watch?v=fOT0BUpITw8&list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI",
                        PlaylistHttpTransport { error("单曲链接不应发起网络请求") },
                    ) as PlaylistResolveResult.Failed
            assertEquals(PlaylistResolveFailure.SingleTrack, single.kind)
        }

    @Test
    fun singleTrackLinksAreRejectedWithoutNetwork() =
        runBlocking {
            val links =
                listOf(
                    "https://music.163.com/song?id=2163210456",
                    "https://y.qq.com/n/ryqq/songDetail/0029ZA6u3rZBfb",
                    "https://www.kugou.com/mixsong/abc.html",
                    "https://open.spotify.com/track/3h5T5JypYU7huFiVYhv1dr",
                    "https://music.apple.com/us/song/housewife/6822497774",
                    "https://www.deezer.com/en/track/116348632",
                    "https://youtu.be/fOT0BUpITw8",
                )
            val registry = defaultPlaylistLinkResolverRegistry()
            val noNetwork = PlaylistHttpTransport { error("单曲链接不应发起网络请求") }
            links.forEach { link ->
                val result = registry.resolve(link, noNetwork)
                assertTrue("应拒绝单曲 $link", result is PlaylistResolveResult.Failed)
                assertEquals("应提示单曲 $link", PlaylistResolveFailure.SingleTrack, (result as PlaylistResolveResult.Failed).kind)
                assertTrue(result.message.contains("单曲"))
            }
        }

    @Test
    fun registeringFakePlatformResolverIsEnoughForRegistry() =
        runBlocking {
            val registry = PlaylistLinkResolverRegistry(listOf(FakeExampleResolver()))
            assertEquals(listOf("示例平台"), registry.supportedPlatforms)
            val identity = registry.identify("https://music.example.com/playlist/42") as PlaylistLinkIdentity.Supported
            assertEquals("fixture", identity.platformId)
            assertEquals("示例平台", identity.platformName)
            val result =
                registry.resolve(
                    "https://music.example.com/playlist/42",
                    PlaylistHttpTransport { PlaylistHttpResponse(200, "来自假平台") },
                )
            val source = (result as PlaylistResolveResult.Success).playlist
            assertEquals("fixture", source.platform)
            assertEquals("来自假平台", source.title)
            assertEquals("42", source.playlistId)
            assertEquals("示例歌曲", source.entries.single().title)
        }

    @Test
    fun httpClientHandlesManualRedirectsSafelyAndLimitsBody() =
        runBlocking {
            var hops = 0
            val loopTransport =
                PlaylistHttpTransport { _ ->
                    hops++
                    PlaylistHttpResponse(302, headers = mapOf("Location" to "https://music.163.com/step/$hops"))
                }
            val tooMany =
                PlaylistHttpClient(loopTransport, setOf("music.163.com"), maxRedirects = 5)
                    .get("https://music.163.com/start") as PlaylistFetchResult.Failure
            assertEquals(PlaylistFetchFailure.TooManyRedirects, tooMany.kind)
            assertEquals(6, hops)

            val insecure =
                PlaylistHttpClient(
                    PlaylistHttpTransport {
                        PlaylistHttpResponse(302, headers = mapOf("Location" to "http://music.163.com/next"))
                    },
                    setOf("music.163.com"),
                ).get("https://music.163.com/start") as PlaylistFetchResult.Failure
            assertEquals(PlaylistFetchFailure.InsecureScheme, insecure.kind)

            val disallowed =
                PlaylistHttpClient(
                    PlaylistHttpTransport {
                        PlaylistHttpResponse(302, headers = mapOf("Location" to "https://evil.example.com/next"))
                    },
                    setOf("music.163.com"),
                ).get("https://music.163.com/start") as PlaylistFetchResult.Failure
            assertEquals(PlaylistFetchFailure.DisallowedHost, disallowed.kind)

            var captured: PlaylistHttpRequest? = null
            val headerClient =
                PlaylistHttpClient(
                    PlaylistHttpTransport { request ->
                        captured = request
                        PlaylistHttpResponse(200, "ok")
                    },
                    setOf("music.163.com"),
                )
            val ok =
                headerClient.get(
                    "https://music.163.com/ok",
                    mapOf(
                        "Cookie" to "MUSIC_U=secret",
                        "Authorization" to "Bearer token",
                        "Referer" to "https://y.qq.com/",
                    ),
                )
            assertTrue(ok is PlaylistFetchResult.Success)
            assertEquals(mapOf("Referer" to "https://y.qq.com/"), captured?.headers)

            val tooLarge =
                PlaylistHttpClient(
                    PlaylistHttpTransport { PlaylistHttpResponse(200, "x".repeat(11)) },
                    setOf("music.163.com"),
                    maxBodyBytes = 10,
                ).get("https://music.163.com/big") as PlaylistFetchResult.Failure
            assertEquals(PlaylistFetchFailure.ResponseTooLarge, tooLarge.kind)

            val privateResult =
                PlaylistHttpClient(
                    PlaylistHttpTransport { error("内网地址不应发起请求") },
                    setOf("music.163.com"),
                ).get("https://127.0.0.1/playlist")
            assertTrue(privateResult is PlaylistFetchResult.Failure)

            var cancelled = false
            val cancellingClient =
                PlaylistHttpClient(
                    PlaylistHttpTransport { throw CancellationException("cancel") },
                    setOf("music.163.com"),
                )
            try {
                cancellingClient.get("https://music.163.com/cancel")
            } catch (_: CancellationException) {
                cancelled = true
            }
            assertTrue(cancelled)
        }
}
