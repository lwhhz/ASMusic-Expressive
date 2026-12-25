package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** QQ / 酷狗原生取流：档位回退、Authorization、HTTPS 升级与原因映射。 */
class PlatformStreamResolverTest {
    private class FakePlatform {
        var ready: Boolean = true
        val loggedIn: MutableSet<MusicPlatform> = mutableSetOf(MusicPlatform.QQMusic, MusicPlatform.Kugou)
        var auth: String? = "token=kg-token;userid=123;dfid=abc"
        val requests: MutableList<Pair<String, Map<String, String>>> = ArrayList()
        val probes: MutableList<List<String>> = ArrayList()
        var responder: (String, Map<String, String>) -> NodeHttpResponse? = { _, _ -> null }
        var picker: (List<String>) -> String? = { it.firstOrNull() }

        val resolver: PlatformStreamResolver =
            PlatformStreamResolver(
                ensureReady = { ready },
                isLoggedIn = { it in loggedIn },
                kugouAuth = { auth },
                firstPlayable = { candidates, _ ->
                    probes += candidates
                    picker(candidates)
                },
                fetch = { url, headers ->
                    requests += url to headers
                    responder(url, headers)
                },
                qqBase = "http://qq.test",
                kgBase = "http://kg.test",
                probeBudgetMs = 10L,
            )
    }

    private fun song(
        platform: MusicPlatform,
        sourceId: String,
        extra: String = "",
    ): Song =
        Song(
            id = 1L,
            name = "测试歌曲",
            artist = "测试歌手",
            platform = platform,
            sourceId = sourceId,
            platformExtra = extra,
        )

    private fun qualityOf(url: String): String? = Regex("[?&]quality=([^&]+)").find(url)?.groupValues?.get(1)

    private fun jsonResponse(
        raw: String,
        code: Int = 200,
    ): NodeHttpResponse = NodeHttpResponse(code, JSONObject(raw))

    private fun qqSuccess(
        mid: String,
        primaryUrl: String = "http://aqqmusic.tc.qq.com/M500$mid.mp3?vkey=1",
        sip: String = "http://aqqmusic.tc.qq.com/",
        purl: String = "M500$mid.mp3?vkey=1",
    ): NodeHttpResponse =
        jsonResponse(
            JSONObject()
                .put(
                    "data",
                    JSONObject()
                        .put("playUrl", JSONObject().put(mid, JSONObject().put("url", primaryUrl).put("error", false)))
                        .put(
                            "req_0",
                            JSONObject().put(
                                "data",
                                JSONObject()
                                    .put("sip", JSONArray().put(sip))
                                    .put(
                                        "midurlinfo",
                                        JSONArray().put(JSONObject().put("result", 0).put("purl", purl)),
                                    ),
                            ),
                        ),
                ).toString(),
        )

    private fun qqPaid(
        mid: String,
        result: Int = 104003,
    ): NodeHttpResponse =
        jsonResponse(
            JSONObject()
                .put(
                    "data",
                    JSONObject()
                        .put("playUrl", JSONObject().put(mid, JSONObject().put("url", "").put("error", "暂无播放链接")))
                        .put(
                            "req_0",
                            JSONObject().put(
                                "data",
                                JSONObject()
                                    .put("sip", JSONArray())
                                    .put(
                                        "midurlinfo",
                                        JSONArray().put(JSONObject().put("result", result).put("purl", "")),
                                    ),
                            ),
                        ),
                ).toString(),
        )

    @Test
    fun qqStandardRequests128WithMediaIdAndUsesHttpsCandidate() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { url, _ ->
                when {
                    qualityOf(url) == "128" -> qqSuccess("mid1", primaryUrl = "http://aqqmusic.tc.qq.com/M500mid1.mp3?vkey=1")
                    else -> error("unexpected quality $url")
                }
            }
            val outcome = fake.resolver.resolve(song(MusicPlatform.QQMusic, "mid1", "media1"), "standard")
            val stream = outcome.stream
            assertNotNull(stream)
            assertEquals("https://aqqmusic.tc.qq.com/M500mid1.mp3?vkey=1", stream?.url)
            assertEquals("standard", stream?.effectiveLevel)
            assertEquals(1, fake.requests.size)
            val (requestUrl, headers) = fake.requests.single()
            assertTrue(requestUrl.contains("songmid=mid1"))
            assertTrue(requestUrl.contains("mediaId=media1"))
            assertTrue(requestUrl.contains("quality=128"))
            assertTrue(requestUrl.contains("resType=full"))
            assertTrue(headers.isEmpty())
            assertTrue(fake.probes.single().all { it.startsWith("https://") })
        }

    @Test
    fun qqMediaIdFallsBackToSongMidWhenExtraBlank() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { _, _ -> qqSuccess("mid1") }
            val stream = fake.resolver.resolve(song(MusicPlatform.QQMusic, "mid1", ""), "standard").stream
            assertNotNull(stream)
            assertTrue(
                fake.requests
                    .single()
                    .first
                    .contains("mediaId=mid1"),
            )
        }

    @Test
    fun qqMissingSourceIdFailsBeforeRequest() =
        runBlocking {
            val fake = FakePlatform()
            val outcome = fake.resolver.resolve(song(MusicPlatform.QQMusic, ""), "standard")
            assertEquals(StreamFailureReason.MissingMedia, outcome.failure)
            assertTrue(fake.requests.isEmpty())
        }

    @Test
    fun qqNotLoggedInFailsWithLoginRequired() =
        runBlocking {
            val fake = FakePlatform()
            fake.loggedIn.remove(MusicPlatform.QQMusic)
            val outcome = fake.resolver.resolve(song(MusicPlatform.QQMusic, "mid1", "media1"), "standard")
            assertEquals(StreamFailureReason.LoginRequired, outcome.failure)
            assertTrue(fake.requests.isEmpty())
        }

    @Test
    fun qqServiceNotReadyFailsBeforeRequest() =
        runBlocking {
            val fake = FakePlatform()
            fake.ready = false
            val outcome = fake.resolver.resolve(song(MusicPlatform.QQMusic, "mid1", "media1"), "standard")
            assertEquals(StreamFailureReason.ServiceNotReady, outcome.failure)
            assertTrue(fake.requests.isEmpty())
        }

    @Test
    fun exhighFallsBackFrom320To128WithinLadder() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { url, _ ->
                if (qualityOf(url) == "320") qqPaid("mid1") else qqSuccess("mid1")
            }
            val outcome = fake.resolver.resolve(song(MusicPlatform.QQMusic, "mid1", "media1"), "exhigh")
            val stream = outcome.stream
            assertNotNull(stream)
            assertEquals("standard", stream?.effectiveLevel)
            assertEquals(listOf("320", "128"), fake.requests.map { qualityOf(it.first) })
        }

    @Test
    fun losslessWalksFlac320128AndReportsNoPermissionWhenPaid() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { url, _ ->
                if (qualityOf(url) == "128") qqPaid("mid1") else qqPaid("mid1")
            }
            val outcome = fake.resolver.resolve(song(MusicPlatform.QQMusic, "mid1", "media1"), "lossless")
            assertEquals(StreamFailureReason.NoPermission, outcome.failure)
            assertEquals(listOf("flac", "320", "128"), fake.requests.map { qualityOf(it.first) })
            assertNull(outcome.stream)
        }

    @Test
    fun standardTargetNeverRequestsHigherQuality() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { _, _ -> qqPaid("mid1") }
            val outcome = fake.resolver.resolve(song(MusicPlatform.QQMusic, "mid1", "media1"), "standard")
            assertEquals(StreamFailureReason.NoPermission, outcome.failure)
            assertEquals(listOf("128"), fake.requests.map { qualityOf(it.first) })
        }

    @Test
    fun qqHttpOnlyCandidateThatFailsHttpsProbeIsBlocked() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { _, _ ->
                qqSuccess("mid1", primaryUrl = "http://aqqmusic.tc.qq.com/M500mid1.mp3?vkey=1", sip = "http://aqqmusic.tc.qq.com/")
            }
            fake.picker = { null }
            val outcome = fake.resolver.resolve(song(MusicPlatform.QQMusic, "mid1", "media1"), "standard")
            assertEquals(StreamFailureReason.HttpsUnavailable, outcome.failure)
            val probed = fake.probes.single()
            assertTrue(probed.isNotEmpty())
            assertTrue(probed.all { it.startsWith("https://") })
            assertFalse(probed.any { it.startsWith("http://") })
        }

    @Test
    fun qqMalformedDataIsUnavailable() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { _, _ -> jsonResponse("{\"data\":{}}") }
            val outcome = fake.resolver.resolve(song(MusicPlatform.QQMusic, "mid1", "media1"), "standard")
            assertEquals(StreamFailureReason.Unavailable, outcome.failure)
        }

    @Test
    fun kugouSendsAuthorizationHeaderAndAlbumAudioIdWithoutLeakingCookie() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { _, _ ->
                jsonResponse(
                    JSONObject()
                        .put("status", 1)
                        .put(
                            "url",
                            JSONArray()
                                .put("http://fsandroid.tx.kugou.com/fail.mp3")
                                .put("http://fsmobile.kugou.com/ok.mp3"),
                        ).put("backupUrl", JSONArray().put("http://fsmobile.kugou.com/backup.mp3"))
                        .toString(),
                )
            }
            fake.picker = { candidates -> candidates.firstOrNull { it.contains("fsmobile.kugou.com/ok.mp3") } }
            val outcome =
                fake.resolver.resolve(song(MusicPlatform.Kugou, "HASH123", "40118502"), "exhigh")
            val stream = outcome.stream
            assertNotNull(stream)
            assertEquals("https://fsmobile.kugou.com/ok.mp3", stream?.url)
            assertEquals("exhigh", stream?.effectiveLevel)
            assertEquals(listOf("320"), fake.requests.map { qualityOf(it.first) })
            val (requestUrl, headers) = fake.requests.single()
            assertTrue(requestUrl.startsWith("http://kg.test/song/url?"))
            assertTrue(requestUrl.contains("hash=HASH123"))
            assertTrue(requestUrl.contains("album_audio_id=40118502"))
            assertEquals("token=kg-token;userid=123;dfid=abc", headers["Authorization"])
            assertFalse(requestUrl.contains("token="))
            assertFalse(requestUrl.contains("dfid="))
            val probed = fake.probes.single()
            assertTrue(probed.all { it.startsWith("https://") })
            assertTrue(probed.any { it.contains("backup.mp3") })
        }

    @Test
    fun kugouFlacFallsBackTo320() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { url, _ ->
                if (qualityOf(url) == "flac") {
                    jsonResponse(JSONObject().put("status", 2).put("fail_process", JSONArray().put("pkg").put("buy")).toString())
                } else {
                    jsonResponse(
                        JSONObject()
                            .put("status", 1)
                            .put("url", JSONArray().put("http://fsmobile.kugou.com/320.mp3"))
                            .toString(),
                    )
                }
            }
            val outcome = fake.resolver.resolve(song(MusicPlatform.Kugou, "HASH123", "107"), "lossless")
            val stream = outcome.stream
            assertNotNull(stream)
            assertEquals("exhigh", stream?.effectiveLevel)
            assertEquals(listOf("flac", "320"), fake.requests.map { qualityOf(it.first) })
        }

    @Test
    fun kugou152InHttp502BodyMapsToLoginExpiredAndStopsLadder() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { _, _ ->
                NodeHttpResponse(502, JSONObject().put("error_code", 152).put("error_msg", "login expired"))
            }
            val outcome = fake.resolver.resolve(song(MusicPlatform.Kugou, "HASH123", "107"), "lossless")
            assertEquals(StreamFailureReason.LoginExpired, outcome.failure)
            assertEquals(listOf("flac"), fake.requests.map { qualityOf(it.first) })
        }

    @Test
    fun kugouPaidLoggedInReturnsNoPermission() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { _, _ ->
                jsonResponse(
                    JSONObject()
                        .put("status", 2)
                        .put("fail_process", JSONArray().put("pkg").put("buy"))
                        .put("url", JSONArray())
                        .put("backupUrl", JSONArray())
                        .toString(),
                )
            }
            val outcome = fake.resolver.resolve(song(MusicPlatform.Kugou, "HASH123", "107"), "standard")
            assertEquals(StreamFailureReason.NoPermission, outcome.failure)
            assertEquals(listOf("128"), fake.requests.map { qualityOf(it.first) })
        }

    @Test
    fun kugouPaidLoggedOutReturnsLoginRequired() =
        runBlocking {
            val fake = FakePlatform()
            fake.loggedIn.clear()
            fake.responder = { _, _ ->
                jsonResponse(
                    JSONObject()
                        .put("status", 2)
                        .put("fail_process", JSONArray().put("pkg").put("buy"))
                        .put("url", JSONArray())
                        .toString(),
                )
            }
            val outcome = fake.resolver.resolve(song(MusicPlatform.Kugou, "HASH123", "107"), "standard")
            assertEquals(StreamFailureReason.LoginRequired, outcome.failure)
        }

    @Test
    fun kugouStatusOneWithEmptyUrlsReturnsQualityUnavailable() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { _, _ ->
                jsonResponse(
                    JSONObject()
                        .put("status", 1)
                        .put("url", JSONArray())
                        .put("backupUrl", JSONArray())
                        .toString(),
                )
            }
            val outcome = fake.resolver.resolve(song(MusicPlatform.Kugou, "HASH123", "107"), "standard")
            assertEquals(StreamFailureReason.QualityUnavailable, outcome.failure)
        }

    @Test
    fun kugouErrcode20028MapsToLoginExpired() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { _, _ ->
                jsonResponse(
                    JSONObject()
                        .put("status", 2)
                        .put("errcode", 20028)
                        .put("error", "本次请求需要验证")
                        .put("fail_process", JSONArray().put("pkg"))
                        .toString(),
                )
            }
            val outcome = fake.resolver.resolve(song(MusicPlatform.Kugou, "HASH123", "107"), "lossless")
            assertEquals(StreamFailureReason.LoginExpired, outcome.failure)
            assertEquals(listOf("flac"), fake.requests.map { qualityOf(it.first) })
        }

    @Test
    fun kugouHttpOnlyPlaylistThatFailsHttpsProbeIsBlocked() =
        runBlocking {
            val fake = FakePlatform()
            fake.responder = { _, _ ->
                jsonResponse(
                    JSONObject()
                        .put("status", 1)
                        .put("url", JSONArray().put("http://fsmobile.kugou.com/only-http.mp3"))
                        .toString(),
                )
            }
            fake.picker = { null }
            val outcome = fake.resolver.resolve(song(MusicPlatform.Kugou, "HASH123", "107"), "standard")
            assertEquals(StreamFailureReason.HttpsUnavailable, outcome.failure)
            assertTrue(fake.probes.single().all { it.startsWith("https://") })
        }

    @Test
    fun kugouServiceNotReadyFailsBeforeRequest() =
        runBlocking {
            val fake = FakePlatform()
            fake.ready = false
            val outcome = fake.resolver.resolve(song(MusicPlatform.Kugou, "HASH123", "107"), "standard")
            assertEquals(StreamFailureReason.ServiceNotReady, outcome.failure)
            assertTrue(fake.requests.isEmpty())
        }

    @Test
    fun kugouMissingHashFailsBeforeRequest() =
        runBlocking {
            val fake = FakePlatform()
            val outcome = fake.resolver.resolve(song(MusicPlatform.Kugou, ""), "standard")
            assertEquals(StreamFailureReason.MissingMedia, outcome.failure)
            assertTrue(fake.requests.isEmpty())
        }

    @Test
    fun failureMessagesAreReasonAwareAndDoNotAskToImportJs() =
        runBlocking {
            val login = PlatformStreamPolicy.failureMessage(MusicPlatform.QQMusic, StreamFailureReason.LoginRequired)
            assertTrue(login.contains("请先登录QQ 音乐"))
            val expired = PlatformStreamPolicy.failureMessage(MusicPlatform.Kugou, StreamFailureReason.LoginExpired)
            assertTrue(expired.contains("酷狗音乐登录已失效"))
            val noPermission =
                PlatformStreamPolicy.failureMessage(
                    MusicPlatform.QQMusic,
                    StreamFailureReason.NoPermission,
                    switchingQuality = true,
                )
            assertTrue(noPermission.startsWith("无法解析当前音质："))
            assertTrue(noPermission.contains("无版权或当前账号无会员权限"))
            val httpOnly = PlatformStreamPolicy.failureMessage(MusicPlatform.Kugou, StreamFailureReason.HttpsUnavailable)
            assertTrue(httpOnly.contains("HTTPS"))
            listOf(login, expired, noPermission, httpOnly).forEach { assertFalse(it.contains("JS 音源")) }
        }
}
