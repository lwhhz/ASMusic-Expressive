package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 假本地 Node 服务验证真实 HTTP 行为：
 * - 酷狗 search（song/album/author）请求都带 Authorization 头，URL 不含 token/dfid；
 * - `type=song` 使用 pagesize；分组请求失败只降级为空分组；
 * - 上游 152（HTTP 502 + JSON）映射为“登录已失效”异常。
 */
class NodeSearchHttpTest {
    private data class Recorded(
        val pathAndQuery: String,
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
                requests.add(
                    Recorded(
                        path + (if (query.isEmpty()) "" else "?$query"),
                        exchange.requestHeaders.getFirst("Authorization"),
                    ),
                )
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

    private val songsJson =
        """
        {"status":1,"data":{"lists":[{
          "FileHash":"HASH1","SongName":"晴天","SingerName":"周杰伦","AlbumName":"叶惠美",
          "AlbumID":"12345","MixSongID":"999","Duration":269,
          "Image":"http://imge.kugou.com/stdmusic/{size}/cover.jpg","SingerId":[3520]
        }]}}
        """.trimIndent()

    private val albumsJson =
        """
        {"status":1,"data":{"lists":[{
          "albumid":960399,"albumname":"最伟大的作品","singer":"周杰伦",
          "img":"http://imge.kugou.com/stdmusic/{size}/album.jpg"
        }]}}
        """.trimIndent()

    private val artistsJson =
        """
        {"status":1,"data":{"lists":[{
          "AuthorId":3520,"AuthorName":"周杰伦",
          "Avatar":"http://singerimg.kugou.com/uploadpic/softhead/{size}/avatar.jpg"
        }]}}
        """.trimIndent()

    @Test
    fun kugouResultsSendsCookieHeaderAndLoadsAllGroups() =
        runBlocking {
            FakeServer { _, query ->
                when {
                    query.contains("type=album") -> 200 to albumsJson
                    query.contains("type=author") -> 200 to artistsJson
                    else -> 200 to songsJson
                }
            }.use { server ->
                val cookie = "token=t1;userid=42;dfid=abc"
                val result =
                    NodeSearch.kugouResults(
                        keyword = "周杰伦",
                        limit = 5,
                        cookie = cookie,
                        baseUrl = server.baseUrl,
                    )!!

                assertEquals(1, result.songs.size)
                assertEquals("晴天", result.songs.single().name)
                assertEquals(1, result.albums.size)
                assertEquals("960399", result.albums.single().sourceId)
                assertEquals("https://imge.kugou.com/stdmusic/240/album.jpg", result.albums.single().coverUrl)
                assertEquals(1, result.artists.size)
                assertEquals("3520", result.artists.single().sourceId)
                assertEquals(MusicPlatform.Kugou, result.artists.single().platform)

                assertEquals(3, server.requests.size)
                assertTrue(server.requests.all { it.authorization == cookie })
                val songRequest = server.requests.first { it.pathAndQuery.contains("type=song") }
                assertTrue(songRequest.pathAndQuery.contains("pagesize=5"))
                assertTrue(songRequest.pathAndQuery.contains("page=1"))
                // 关键词编码后传入，凭据不能出现在 URL 中
                assertTrue(songRequest.pathAndQuery.contains("keywords=%E5%91%A8%E6%9D%B0%E4%BC%A6"))
                assertTrue(server.requests.none { it.pathAndQuery.contains("token") || it.pathAndQuery.contains("dfid") })
            }
        }

    @Test
    fun kugouGroupFailureDegradesToEmptyGroupsWithoutDroppingSongs() =
        runBlocking {
            FakeServer { _, query ->
                when {
                    query.contains("type=album") -> {
                        502 to """{"status":0,"error_code":152,"error_msg":"token expired"}"""
                    }

                    query.contains("type=author") -> {
                        502 to """{"status":0,"error_code":500,"error_msg":"boom"}"""
                    }

                    else -> {
                        200 to songsJson
                    }
                }
            }.use { server ->
                val result =
                    NodeSearch.kugouResults(
                        keyword = "周杰伦",
                        cookie = "token=t1;userid=42",
                        baseUrl = server.baseUrl,
                    )!!

                assertEquals(1, result.songs.size)
                assertTrue(result.albums.isEmpty())
                assertTrue(result.artists.isEmpty())
            }
        }

    @Test
    fun kugou152OnSongsMapsToLoginExpiredMessage() {
        FakeServer { _, _ ->
            502 to """{"status":0,"error_code":152,"error_msg":"login expired"}"""
        }.use { server ->
            val error =
                assertThrows(PlatformSearchException::class.java) {
                    runBlocking {
                        NodeSearch.kugouResults(
                            keyword = "周杰伦",
                            cookie = "token=expired;userid=42",
                            baseUrl = server.baseUrl,
                        )
                    }
                }
            assertEquals("酷狗登录已失效，请重新登录", error.message)
            assertEquals(NodeSearch.KUGOU_LOGIN_EXPIRED_MESSAGE, error.message)
        }
    }

    @Test
    fun kugouNon152BusinessErrorReturnsNull() {
        FakeServer { _, _ ->
            502 to """{"status":0,"error_code":20028,"error_msg":"pkg failed"}"""
        }.use { server ->
            val result =
                runBlocking {
                    NodeSearch.kugouResults(keyword = "周杰伦", baseUrl = server.baseUrl)
                }
            assertNull(result)
            val single =
                runBlocking {
                    NodeSearch.kugou(keyword = "周杰伦", baseUrl = server.baseUrl)
                }
            assertNull(single)
        }
    }
}
