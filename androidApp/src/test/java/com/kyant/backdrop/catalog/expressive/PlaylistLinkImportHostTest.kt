package com.kyant.backdrop.catalog.expressive

import com.kyant.backdrop.catalog.appstore.music.ArtistBrief
import com.kyant.backdrop.catalog.appstore.music.MusicBridge
import com.kyant.backdrop.catalog.appstore.music.MusicLoadError
import com.kyant.backdrop.catalog.appstore.music.MusicLoadErrorKind
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class PlaylistLinkImportHostTest {
    private class FakeBridge(
        private val result: suspend (Long) -> MusicLoadResult<List<Song>>,
    ) : MusicBridge {
        val requestedIds = mutableListOf<Long>()

        override suspend fun playlistSongsResult(id: Long): MusicLoadResult<List<Song>> {
            requestedIds += id
            return result(id)
        }
    }

    private class OneShotHttpServer(
        private val statusLine: String,
        private val headers: List<String>,
        private val body: String,
    ) : Closeable {
        private val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val captured = AtomicReference<List<String>>(emptyList())
        val port: Int get() = server.localPort

        private val worker =
            thread(isDaemon = true, name = "playlist-link-test-server") {
                try {
                    server.accept().use { socket ->
                        val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                        val lines = mutableListOf<String>()
                        reader.readLine()?.let { lines += it }
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            lines += line
                        }
                        captured.set(lines)
                        val bytes = body.toByteArray(Charsets.UTF_8)
                        val responseHead =
                            buildString {
                                append(statusLine).append("\r\n")
                                headers.forEach { append(it).append("\r\n") }
                                append("Content-Length: ").append(bytes.size).append("\r\n")
                                append("Connection: close\r\n\r\n")
                            }
                        val out = socket.getOutputStream()
                        out.write(responseHead.toByteArray(Charsets.US_ASCII))
                        out.write(bytes)
                        out.flush()
                    }
                } catch (_: Throwable) {
                    // 测试关闭服务或客户端提前断开时忽略。
                }
            }

        override fun close() {
            runCatching { server.close() }
            worker.join(2_000)
        }
    }

    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/playlistlinks/$name")) { "缺少 fixture：$name" }
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

    @Test
    fun hostResolvesNeteaseWithBridgeTracksAndConversion() =
        runBlocking {
            val transport =
                PlaylistHttpTransport { request ->
                    if (request.url.contains("api/v6/playlist/detail?id=3778678")) {
                        PlaylistHttpResponse(200, fixture("netease_playlist_detail.json"))
                    } else {
                        error("未预期请求：${request.url}")
                    }
                }
            val bridge =
                FakeBridge {
                    MusicLoadResult(
                        listOf(
                            Song(
                                id = 2163210456L,
                                name = "两 难",
                                artist = "加木",
                                album = "两 难",
                                durationMs = 170_000L,
                                platform = com.kyant.backdrop.catalog.appstore.music.MusicPlatform.Netease,
                                sourceId = "2163210456",
                            ),
                            Song(
                                id = 2L,
                                name = "伞",
                                artist = "江辰",
                                album = "相机",
                                durationMs = 209_017L,
                                artists = listOf(ArtistBrief(id = 0L, name = "江辰")),
                            ),
                            Song(id = 3L, name = "  ", artist = "无效"),
                        ),
                    )
                }
            val host = PlaylistLinkImportHost(bridge, transport)
            val result = host.resolve("分享 https://music.163.com/playlist?id=3778678") as PlaylistResolveResult.Success
            assertEquals(listOf(3778678L), bridge.requestedIds)
            assertEquals(2, result.playlist.entries.size)
            val first = result.playlist.entries[0]
            assertEquals("两 难", first.title)
            assertEquals(listOf("加木"), first.artists)
            assertEquals("两 难", first.album)
            assertEquals(170_000L, first.durationMs)
            assertEquals("2163210456", first.platformTrackId)
            val second = result.playlist.entries[1]
            assertEquals("伞", second.title)
            assertEquals(listOf("江辰"), second.artists)
            assertEquals(209_017L, second.durationMs)
            assertEquals("2", second.platformTrackId)

            val unsupported = host.identify("https://www.kuwo.cn/playlist_detail/1")
            assertTrue(unsupported is PlaylistLinkIdentity.Unsupported)
            val invalid = host.identify("随便一段文字")
            assertTrue(invalid is PlaylistLinkIdentity.Invalid)
        }

    @Test
    fun hostFallsBackToPublicTracksWhenBridgeFailsButDoesNotFakeSuccess() =
        runBlocking {
            val bridge =
                FakeBridge {
                    MusicLoadResult(
                        emptyList(),
                        MusicLoadError(MusicLoadErrorKind.Unknown, "歌单加载失败"),
                    )
                }
            val detailTransport =
                PlaylistHttpTransport {
                    PlaylistHttpResponse(200, fixture("netease_playlist_detail.json"))
                }
            val host = PlaylistLinkImportHost(bridge, detailTransport)
            val result = host.resolve("https://music.163.com/playlist?id=3778678") as PlaylistResolveResult.Success
            assertEquals(2, result.playlist.entries.size)
            assertEquals("两 难", result.playlist.entries[0].title)

            val incompleteTransport =
                PlaylistHttpTransport {
                    PlaylistHttpResponse(
                        200,
                        """{"playlist":{"name":"大歌单","trackCount":200,"tracks":[]}}""",
                    )
                }
            val incomplete =
                PlaylistLinkImportHost(bridge, incompleteTransport)
                    .resolve("https://music.163.com/playlist?id=3778678") as PlaylistResolveResult.Failed
            assertEquals(PlaylistResolveFailure.Parse, incomplete.kind)
        }

    @Test
    fun songConversionPrefersCreditedArtistsAndFallsBackToArtistText() {
        val credited =
            Song(
                id = 7L,
                name = "示例",
                artist = "甲、乙",
                album = "专辑",
                durationMs = 123_000L,
                platform = com.kyant.backdrop.catalog.appstore.music.MusicPlatform.QQMusic,
                sourceId = "0029ZA6u3rZBfb",
                artists = listOf(ArtistBrief(1L, "甲"), ArtistBrief(2L, "乙")),
            ).toSourcePlaylistEntry()
        assertNotNull(credited)
        assertEquals(listOf("甲", "乙"), credited?.artists)
        assertEquals("0029ZA6u3rZBfb", credited?.platformTrackId)

        val fallback =
            Song(id = 8L, name = "示例二", artist = "甲、乙", durationMs = 0L).toSourcePlaylistEntry()
        assertEquals(listOf("甲", "乙"), fallback?.artists)
        assertEquals("8", fallback?.platformTrackId)
        assertEquals(null, fallback?.durationMs)
        assertEquals(null, fallback?.album)

        val blank = Song(id = 9L, name = "   ", artist = "甲").toSourcePlaylistEntry()
        assertEquals(null, blank)
    }

    @Test
    fun okHttpTransportKeepsHeadersStripsCookiesAndDoesNotFollowRedirects() =
        runBlocking {
            OneShotHttpServer(
                statusLine = "HTTP/1.1 200 OK",
                headers = listOf("Content-Type: text/plain; charset=utf-8", "X-Test: yes"),
                body = "hello 世界",
            ).use { server ->
                val transport = OkHttpPlaylistHttpTransport()
                val response =
                    transport.execute(
                        PlaylistHttpRequest(
                            url = "http://127.0.0.1:${server.port}/hello?x=1",
                            headers =
                                mapOf(
                                    "Referer" to "https://y.qq.com/",
                                    "Cookie" to "MUSIC_U=secret",
                                    "Authorization" to "Bearer token",
                                    "X-Custom" to "ok",
                                ),
                        ),
                    )
                assertEquals(200, response.status)
                assertEquals("hello 世界", response.body)
                assertEquals("yes", response.header("X-Test"))
                val lines = server.captured.get()
                assertEquals("GET /hello?x=1 HTTP/1.1", lines.first())
                assertTrue(lines.any { it.equals("Referer: https://y.qq.com/", ignoreCase = true) })
                assertTrue(lines.any { it.equals("X-Custom: ok", ignoreCase = true) })
                assertFalse(lines.any { it.startsWith("Cookie:", ignoreCase = true) })
                assertFalse(lines.any { it.startsWith("Authorization:", ignoreCase = true) })
            }

            OneShotHttpServer(
                statusLine = "HTTP/1.1 302 Found",
                headers = listOf("Location: https://music.163.com/next"),
                body = "redirecting",
            ).use { server ->
                val transport = OkHttpPlaylistHttpTransport()
                val response =
                    transport.execute(
                        PlaylistHttpRequest(url = "http://127.0.0.1:${server.port}/start"),
                    )
                assertEquals(302, response.status)
                assertEquals("https://music.163.com/next", response.header("Location"))
            }
        }

    @Test
    fun okHttpTransportRejectsOversizedBodyAndClientMapsErrors() =
        runBlocking {
            OneShotHttpServer(
                statusLine = "HTTP/1.1 200 OK",
                headers = emptyList(),
                body = "0123456789",
            ).use { server ->
                val transport = OkHttpPlaylistHttpTransport(maxBodyBytes = 5)
                try {
                    transport.execute(PlaylistHttpRequest(url = "http://127.0.0.1:${server.port}/big"))
                    fail("超过上限的响应体应被拒绝")
                } catch (_: PlaylistResponseTooLargeException) {
                    // expected
                }
            }

            val tooLarge =
                PlaylistHttpClient(
                    PlaylistHttpTransport { throw PlaylistResponseTooLargeException() },
                    setOf("music.163.com"),
                ).get("https://music.163.com/big") as PlaylistFetchResult.Failure
            assertEquals(PlaylistFetchFailure.ResponseTooLarge, tooLarge.kind)

            val timeout =
                PlaylistHttpClient(
                    PlaylistHttpTransport { throw SocketTimeoutException("timeout") },
                    setOf("music.163.com"),
                ).get("https://music.163.com/slow") as PlaylistFetchResult.Failure
            assertEquals(PlaylistFetchFailure.Network, timeout.kind)
            assertTrue(timeout.message.contains("超时"))
        }
}
