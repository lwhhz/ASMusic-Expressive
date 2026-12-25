package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/**
 * QQ / 酷狗 专辑与歌手详情（走假本地 Node 服务）：
 * - QQ 专辑列表 singer 是单对象、封面用 singername、取流 mediaId 用 strMediaMid；
 * - QQ 歌手专辑第一页必须 page=0，简介 JSON 中的 XML CDATA 正确还原换行；
 * - 酷狗详情所有请求都带 Authorization 头，封面/头像升 https，嵌套字段正确映射。
 */
class PlatformMediaTest {
    private data class Recorded(
        val path: String,
        val query: String,
        val authorization: String?,
    )

    private class FakeServer(
        private val respond: (path: String, query: String) -> Pair<Int, String>,
    ) : AutoCloseable {
        val requests = CopyOnWriteArrayList<Recorded>()
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

        init {
            server.createContext("/") { exchange ->
                val path = exchange.requestURI.path
                val query = exchange.requestURI.rawQuery.orEmpty()
                requests.add(Recorded(path, query, exchange.requestHeaders.getFirst("Authorization")))
                val (code, body) = respond(path, query)
                val bytes = body.toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                exchange.sendResponseHeaders(code, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            server.start()
        }

        val baseUrl: String get() = "http://127.0.0.1:" + server.address.port

        override fun close() {
            server.stop(0)
        }
    }

    @Test
    fun qqAlbumMapsSingnameAndStrMediaMid() =
        runBlocking {
            FakeServer { _, _ ->
                200 to
                    """
                    {"response":{"code":0,"data":{
                      "mid":"002fRO0N4FftzY","name":"自传","singername":"五月天",
                      "aDate":"2016-07-21","desc":"五月天第九张专辑",
                      "list":[{
                        "songmid":"002Zkt5S2z8Zx9","songname":"如果我们不曾相遇",
                        "strMediaMid":"004cUlpT1p5nNG","songid":102065756,"interval":202,
                        "albumname":"自传","albummid":"002fRO0N4FftzY",
                        "singer":{"mid":"000Sp0Bz4JXH33","name":"五月天"}
                      }]
                    }}}
                    """.trimIndent()
            }.use { server ->
                val album = PlatformMedia.album(MusicPlatform.QQMusic, "002fRO0N4FftzY", qqBase = server.baseUrl)

                assertNotNull(album)
                val a = album!!
                assertEquals("自传", a.name)
                assertEquals("五月天", a.artist)
                assertEquals("2016-07-21", a.publishDate)
                assertEquals("https://y.gtimg.cn/music/photo_new/T002R300x300M000002fRO0N4FftzY.jpg", a.coverUrl)
                val s = a.songs.single()
                assertEquals("如果我们不曾相遇", s.name)
                assertEquals("五月天", s.artist)
                assertEquals("000Sp0Bz4JXH33", s.artistSourceId)
                assertEquals("004cUlpT1p5nNG", s.platformExtra)
                assertEquals("002fRO0N4FftzY", s.albumSourceId)
                assertEquals(202_000L, s.durationMs)
                assertEquals("https://y.gtimg.cn/music/photo_new/T002R300x300M000002fRO0N4FftzY.jpg", s.coverUrl)
            }
        }

    @Test
    fun qqArtistRequestsPageZeroAndDecodesCdataDescription() =
        runBlocking {
            FakeServer { path, _ ->
                when (path) {
                    "/getSingerHotsong" -> {
                        200 to
                            """
                            {"response":{"singer":{"data":{"songlist":[
                              {"mid":"0039MnYb0qxYhV","name":"晴天","interval":269,
                               "singer":[{"mid":"0025NhlN2yWrP4","name":"周杰伦"}],
                               "album":{"mid":"002fRO0N4FftzY","name":"叶惠美"},
                               "file":{"media_mid":"003Qui1q2u1Zho"}}
                            ]}}}}
                            """.trimIndent()
                    }

                    "/getSingerAlbum" -> {
                        200 to
                            """
                            {"response":{"singer":{"data":{"total":43,"albumList":[
                              {"albumMid":"000MkMni19ClKG","albumName":"最伟大的作品","singerName":"周杰伦","publishDate":"2022-07-15"}
                            ]}}}}
                            """.trimIndent()
                    }

                    "/getSingerDesc" -> {
                        200 to
                            """{"response":"<result><info><id>4558</id><name>周杰伦</name><desc><![CDATA[华语流行男歌手\n第二行]]></desc></info></result>"}"""
                    }

                    else -> {
                        404 to "{}"
                    }
                }
            }.use { server ->
                val artist = PlatformMedia.artist(MusicPlatform.QQMusic, "0025NhlN2yWrP4", qqBase = server.baseUrl)

                assertNotNull(artist)
                val a = artist!!
                assertEquals("周杰伦", a.name)
                assertEquals("0025NhlN2yWrP4", a.sourceId)
                assertEquals("https://y.gtimg.cn/music/photo_new/T001R300x300M0000025NhlN2yWrP4.jpg", a.avatarUrl)
                assertEquals("华语流行男歌手\n第二行", a.desc)
                assertEquals(43, a.albumCount)
                assertEquals(1, a.songCount)
                val hot = a.hotSongs.single()
                assertEquals("003Qui1q2u1Zho", hot.platformExtra)
                assertEquals("002fRO0N4FftzY", hot.albumSourceId)
                assertEquals("0025NhlN2yWrP4", hot.artistSourceId)
                val album = a.albums.single()
                assertEquals("000MkMni19ClKG", album.sourceId)
                assertEquals("2022-07-15", album.publishDate)
                assertEquals("https://y.gtimg.cn/music/photo_new/T002R300x300M000000MkMni19ClKG.jpg", album.coverUrl)

                val albumRequest = server.requests.single { it.path == "/getSingerAlbum" }
                assertTrue("getSingerAlbum 第一页必须 page=0", albumRequest.query.contains("page=0"))
            }
        }

    @Test
    fun kugouDetailsSendAuthorizationOnEveryRequestAndUpgradeCovers() =
        runBlocking {
            FakeServer { path, _ ->
                when (path) {
                    "/album/detail" -> {
                        200 to
                            """
                            {"status":1,"data":[{
                              "album_name":"最伟大的作品","author_name":"周杰伦","publish_date":"2022-07-15",
                              "sizable_cover":"http://imge.kugou.com/stdmusic/{size}/album.jpg","intro":"专辑简介"
                            }]}
                            """.trimIndent()
                    }

                    "/album/songs" -> {
                        200 to
                            """
                            {"status":1,"data":{"songs":[{
                              "base":{"audio_name":"最伟大的作品","album_id":960399,"album_audio_id":32042818,"author_name":"周杰伦","timelength":271000},
                              "album_info":{"album_name":"最伟大的作品","cover":"http://imge.kugou.com/stdmusic/{size}/cover.jpg"},
                              "audio_info":{"hash":"HASH_ALBUM","duration":271151},
                              "authors":{"author_id":3520,"author_name":"周杰伦"}
                            }]}}
                            """.trimIndent()
                    }

                    "/artist/detail" -> {
                        200 to
                            """
                            {"status":1,"data":{
                              "author_name":"周杰伦","sizable_avatar":"http://singerimg.kugou.com/uploadpic/softhead/{size}/avatar.jpg",
                              "album_count":43,"song_count":1904,
                              "long_intro":[{"content":"华语流行男歌手"},{"content":"第二段"}]
                            }}
                            """.trimIndent()
                    }

                    "/artist/audios" -> {
                        200 to
                            """
                            {"status":1,"data":[{
                              "audio_name":"晴天 (Live)","author_name":"周杰伦","timelength":269000,
                              "hash":"HASH_LIVE","album_id":960399,"album_name":"最伟大的作品","album_audio_id":32100650
                            }]}
                            """.trimIndent()
                    }

                    "/artist/albums" -> {
                        200 to
                            """
                            {"status":1,"data":{
                              "1":{"album_id":960400,"album_name":"十二新作","publish_date":"2012-12-28",
                                   "sizable_cover":"http://imge.kugou.com/stdmusic/{size}/b.jpg"},
                              "0":{"album_id":960399,"album_name":"最伟大的作品","publish_date":"2022-07-15",
                                   "sizable_cover":"http://imge.kugou.com/stdmusic/{size}/a.jpg"}
                            }}
                            """.trimIndent()
                    }

                    else -> {
                        404 to "{}"
                    }
                }
            }.use { server ->
                val cookie = "token=t1;userid=42;dfid=abc"
                val album = PlatformMedia.album(MusicPlatform.Kugou, "960399", kugouCookie = cookie, kgBase = server.baseUrl)
                assertNotNull(album)
                val a = album!!
                assertEquals("最伟大的作品", a.name)
                assertEquals("周杰伦", a.artist)
                assertEquals("2022-07-15", a.publishDate)
                assertEquals("专辑简介", a.desc)
                assertEquals("https://imge.kugou.com/stdmusic/400/album.jpg", a.coverUrl)
                val s = a.songs.single()
                assertEquals("最伟大的作品", s.name)
                assertEquals("周杰伦", s.artist)
                assertEquals("3520", s.artistSourceId)
                assertEquals("960399", s.albumSourceId)
                assertEquals("32042818", s.platformExtra)
                assertEquals(271_000L, s.durationMs)
                assertEquals("https://imge.kugou.com/stdmusic/400/cover.jpg", s.coverUrl)

                val artist = PlatformMedia.artist(MusicPlatform.Kugou, "3520", kugouCookie = cookie, kgBase = server.baseUrl)
                assertNotNull(artist)
                val ar = artist!!
                assertEquals("周杰伦", ar.name)
                assertEquals("https://singerimg.kugou.com/uploadpic/softhead/400/avatar.jpg", ar.avatarUrl)
                assertEquals("华语流行男歌手\n第二段", ar.desc)
                assertEquals(43, ar.albumCount)
                assertEquals(1904, ar.songCount)
                val live = ar.hotSongs.single()
                assertEquals("晴天 (Live)", live.name)
                assertEquals("3520", live.artistSourceId)
                assertEquals("32100650", live.platformExtra)
                assertEquals("960399", live.albumSourceId)
                assertEquals(269_000L, live.durationMs)
                // array-like 对象按键值数值顺序读取，不被字符串排序打乱
                assertEquals(listOf("最伟大的作品", "十二新作"), ar.albums.map { it.name })
                assertEquals("https://imge.kugou.com/stdmusic/400/a.jpg", ar.albums[0].coverUrl)

                assertEquals(5, server.requests.size)
                assertTrue(
                    "酷狗详情所有请求都要带 Authorization",
                    server.requests.all { it.authorization == cookie },
                )
                assertTrue(server.requests.none { it.query.contains("token") || it.query.contains("dfid") })
            }
        }

    @Test
    fun kugouArtistFallsBackToIntroWhenLongIntroIsEmpty() =
        runBlocking {
            FakeServer { path, _ ->
                when (path) {
                    "/artist/detail" -> {
                        200 to
                            """
                            {"status":1,"data":{
                              "author_name":"周杰伦音乐集","long_intro":[],"intro":"周杰伦音乐集",
                              "sizable_avatar":"http://singerimg.kugou.com/uploadpic/softhead/{size}/avatar.jpg"
                            }}
                            """.trimIndent()
                    }

                    "/artist/audios" -> {
                        200 to """{"status":1,"data":[]}"""
                    }

                    "/artist/albums" -> {
                        200 to """{"status":1,"data":[]}"""
                    }

                    else -> {
                        404 to "{}"
                    }
                }
            }.use { server ->
                val artist = PlatformMedia.artist(MusicPlatform.Kugou, "9895911", kgBase = server.baseUrl)

                assertNotNull(artist)
                assertEquals("周杰伦音乐集", artist!!.desc)
                assertEquals("周杰伦音乐集", artist.brief)
                assertTrue(artist.hotSongs.isEmpty())
                assertTrue(artist.albums.isEmpty())
            }
        }
}
