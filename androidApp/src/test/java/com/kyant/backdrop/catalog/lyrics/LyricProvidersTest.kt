package com.kyant.backdrop.catalog.lyrics

import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.LyricWord
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricProvidersTest {
    private class FakeHttp(
        private val handler: (method: String, url: String, body: String) -> String,
    ) : LyricHttp {
        val requests = ArrayList<Triple<String, String, String>>()

        override suspend fun getText(
            url: String,
            headers: Map<String, String>,
            timeoutMs: Long,
        ): String {
            requests += Triple("GET", url, "")
            return handler("GET", url, "")
        }

        override suspend fun postJson(
            url: String,
            body: String,
            headers: Map<String, String>,
            timeoutMs: Long,
        ): String {
            requests += Triple("POST", url, body)
            return handler("POST", url, body)
        }
    }

    private val qrcXml = "<Lyric_1 LyricType=\"1\" LyricContent=\"[0,1000]A(0,300) B(300,700)\"/>"
    private val wordLines = listOf(LyricLine(0L, "ab", words = listOf(LyricWord(0L, 100L, "a"), LyricWord(100L, 100L, "b"))))

    private val neteaseQuery = LyricQuery(MusicPlatform.Netease, "186016", 7L, "晴天", "周杰伦", "叶惠美", 269_000L, numericId = "186016")
    private val qqQuery = LyricQuery(MusicPlatform.QQMusic, "0039MnYb0qxYhV", 8L, "晴天", "周杰伦", "叶惠美", 269_000L)
    private val crossQuery = LyricQuery(MusicPlatform.QQMusic, "0039MnYb0qxYhV", 8L, "晴天", "周杰伦", "叶惠美", 269_000L)

    @Test
    fun neteaseProviderFetchesExactNeteaseSongById() =
        runBlocking {
            val requested = ArrayList<Long>()
            val http = FakeHttp { _, url, _ -> error("http should not be called: $url") }
            val provider =
                NeteaseLyricProvider(
                    http = http,
                    fetchById = { id ->
                        requested += id
                        MusicLoadResult(wordLines)
                    },
                )
            val offer = provider.fetch(neteaseQuery)
            assertNotNull(offer)
            assertTrue(offer!!.exact)
            assertEquals("netease", offer.source)
            assertEquals(listOf(186016L), requested)
            assertTrue(http.requests.isEmpty())
        }

    @Test
    fun neteaseProviderSearchesPublicWebAndRejectsMismatchedCandidates() =
        runBlocking {
            val requested = ArrayList<Long>()
            val searchResponse =
                JSONObject()
                    .put(
                        "result",
                        JSONObject()
                            .put(
                                "songs",
                                JSONArray()
                                    .put(
                                        JSONObject()
                                            .put("id", 1L)
                                            .put("name", "晴天")
                                            .put("artists", JSONArray().put(JSONObject().put("name", "翻唱歌手")))
                                            .put("duration", 269_000L),
                                    ).put(
                                        JSONObject()
                                            .put("id", 2L)
                                            .put("name", "晴天 (Live)")
                                            .put("artists", JSONArray().put(JSONObject().put("name", "周杰伦")))
                                            .put("duration", 269_000L),
                                    ).put(
                                        JSONObject()
                                            .put("id", 186016L)
                                            .put("name", "晴天")
                                            .put("artists", JSONArray().put(JSONObject().put("name", "周杰伦")))
                                            .put("duration", 269_000L),
                                    ),
                            ),
                    ).toString()
            val http =
                FakeHttp { _, url, _ ->
                    assertTrue(url, url.contains("music.163.com/api/search/get/web"))
                    searchResponse
                }
            val provider =
                NeteaseLyricProvider(
                    http = http,
                    fetchById = { id ->
                        requested += id
                        MusicLoadResult(wordLines)
                    },
                )
            val offer = provider.fetch(crossQuery)
            assertNotNull(offer)
            assertFalse(offer!!.exact)
            assertEquals("netease", offer.source)
            assertEquals(listOf(186016L), requested)
            assertEquals(1, http.requests.size)
        }

    @Test
    fun neteaseProviderPrefersLoggedInSearchCallbackWithoutHttp() =
        runBlocking {
            val requested = ArrayList<Long>()
            var searchedKeyword = ""
            val http = FakeHttp { _, url, _ -> error("http should not be called: $url") }
            val provider =
                NeteaseLyricProvider(
                    http = http,
                    fetchById = { id ->
                        requested += id
                        MusicLoadResult(wordLines)
                    },
                    searchSongs = { keyword ->
                        searchedKeyword = keyword
                        listOf(
                            Song(
                                id = 99L,
                                name = "晴天",
                                artist = "周杰伦",
                                platform = MusicPlatform.Netease,
                                sourceId = "186016",
                                durationMs = 269_000L,
                            ),
                            Song(
                                id = 100L,
                                name = "晴天 (Live)",
                                artist = "周杰伦",
                                platform = MusicPlatform.Netease,
                                sourceId = "999",
                                durationMs = 269_000L,
                            ),
                        )
                    },
                )
            val offer = provider.fetch(crossQuery)
            assertNotNull(offer)
            assertEquals("晴天 周杰伦", searchedKeyword)
            assertEquals(listOf(186016L), requested)
            assertFalse(offer!!.exact)
            assertTrue(http.requests.isEmpty())
        }

    @Test
    fun qqProviderRequestsQrcByMidAndNumericIdAndParsesPayload() =
        runBlocking {
            var postedParam: JSONObject? = null
            val http =
                FakeHttp { method, url, body ->
                    assertEquals("POST", method)
                    assertEquals("https://u.y.qq.com/cgi-bin/musicu.fcg", url)
                    val root = JSONObject(body)
                    val req = root.getJSONObject("req_0")
                    assertEquals("music.musichallSong.PlayLyricInfo", req.getString("module"))
                    assertEquals("GetPlayLyricInfo", req.getString("method"))
                    postedParam = req.getJSONObject("param")
                    JSONObject()
                        .put(
                            "req_0",
                            JSONObject()
                                .put(
                                    "data",
                                    JSONObject()
                                        .put("lyric", qrcXml)
                                        .put("trans", "[0,500]甲"),
                                ),
                        ).toString()
                }
            val provider = QqLyricProvider(http)
            val query = qqQuery.copy(numericId = "97773")
            val offer = provider.fetch(query)
            assertNotNull(offer)
            assertTrue(offer!!.exact)
            assertEquals("qq", offer.source)
            val param = postedParam!!
            assertEquals("0039MnYb0qxYhV", param.getString("songMID"))
            assertEquals(97773L, param.getLong("songID"))
            assertEquals("晴天", Base64Codec.decodeText(param.getString("songName")))
            assertEquals(1, offer.lines.size)
            assertEquals("A B", offer.lines[0].text)
            assertEquals("甲", offer.lines[0].translation)
            assertEquals(2, offer.lines[0].words.size)
        }

    @Test
    fun qqProviderFallsBackToPublicSearchForCrossPlatformSong() =
        runBlocking {
            val searchResponse =
                JSONObject()
                    .put(
                        "data",
                        JSONObject()
                            .put(
                                "song",
                                JSONObject()
                                    .put(
                                        "list",
                                        JSONArray()
                                            .put(
                                                JSONObject()
                                                    .put("mid", "0039MnYb0qxYhV")
                                                    .put("id", 97773L)
                                                    .put("name", "晴天")
                                                    .put("singer", JSONArray().put(JSONObject().put("name", "周杰伦")))
                                                    .put("album", JSONObject().put("name", "叶惠美"))
                                                    .put("interval", 269L),
                                            ),
                                    ),
                            ),
                    ).toString()
            val http =
                FakeHttp { method, url, body ->
                    if (method == "GET") {
                        assertTrue(url, url.contains("client_search_cp"))
                        searchResponse
                    } else {
                        val param = JSONObject(body).getJSONObject("req_0").getJSONObject("param")
                        assertEquals("0039MnYb0qxYhV", param.getString("songMID"))
                        assertEquals(97773L, param.getLong("songID"))
                        JSONObject()
                            .put("req_0", JSONObject().put("data", JSONObject().put("lyric", qrcXml)))
                            .toString()
                    }
                }
            val provider = QqLyricProvider(http)
            val offer = provider.fetch(neteaseQuery)
            assertNotNull(offer)
            assertFalse(offer!!.exact)
            assertEquals("qq", offer.source)
            assertEquals("A B", offer.lines[0].text)
            assertEquals(2, http.requests.size)
        }

    @Test
    fun kugouProviderSkipsMismatchedCandidateAndDecodesBestDownload() =
        runBlocking {
            val lrc = Base64Codec.encodeText("[00:01.00]<00:01.00>晴<00:01.20>天<00:01.40>")
            val candidates =
                JSONObject()
                    .put(
                        "candidates",
                        JSONArray()
                            .put(
                                JSONObject()
                                    .put("id", "bad")
                                    .put("accesskey", "k1")
                                    .put("song", "晴天 (Live)")
                                    .put("singer", "周杰伦")
                                    .put("duration", 269_000L),
                            ).put(
                                JSONObject()
                                    .put("id", "good")
                                    .put("accesskey", "k2")
                                    .put("song", "晴天")
                                    .put("singer", "周杰伦")
                                    .put("duration", 269_000L),
                            ),
                    ).toString()
            val downloadUrls = ArrayList<String>()
            val fullHttp =
                FakeHttp { _, url, _ ->
                    if (url.contains("krcs.kugou.com/search")) {
                        assertTrue(url, url.contains("keyword="))
                        assertTrue(url, url.contains("duration=269000"))
                        candidates
                    } else {
                        downloadUrls += url
                        JSONObject().put("content", lrc).put("contenttype", 2).toString()
                    }
                }
            val provider = KugouLyricProvider(fullHttp)
            val offer = provider.fetch(crossQuery)
            assertNotNull(offer)
            assertFalse(offer!!.exact)
            assertEquals("kugou", offer.source)
            assertEquals("晴天", offer.lines[0].text)
            assertEquals(listOf(1_000L, 1_200L), offer.lines[0].words.map { it.timeMs })
            assertEquals(1, downloadUrls.size)
            assertTrue(downloadUrls[0], downloadUrls[0].contains("id=good"))
            assertTrue(downloadUrls[0], downloadUrls[0].contains("accesskey=k2"))
        }

    @Test
    fun kugouProviderAcceptsExactHashCandidateWithMissingMetadata() =
        runBlocking {
            val lrc = Base64Codec.encodeText("[00:01.00]<00:01.00>晴<00:01.20>天<00:01.40>")
            val candidates =
                JSONObject()
                    .put(
                        "candidates",
                        JSONArray().put(JSONObject().put("id", "good").put("accesskey", "k")),
                    ).toString()
            val downloadUrls = ArrayList<String>()
            val http =
                FakeHttp { _, url, _ ->
                    if (url.contains("krcs.kugou.com/search")) {
                        assertTrue(url, url.contains("hash=abcdef"))
                        assertTrue(url, url.contains("&hash="))
                        candidates
                    } else {
                        downloadUrls += url
                        JSONObject().put("content", lrc).put("contenttype", 2).toString()
                    }
                }
            val provider = KugouLyricProvider(http)
            val query = LyricQuery(MusicPlatform.Kugou, "abcdef", 9L, "晴天", "周杰伦", "", 269_000L)
            val offer = provider.fetch(query)
            assertNotNull(offer)
            assertTrue(offer!!.exact)
            assertEquals("kugou", offer.source)
            assertEquals(1, downloadUrls.size)
        }

    @Test
    fun amllProviderUsesExactPlatformIdsAndParsesTtml() =
        runBlocking {
            val ttml =
                "<tt><body>" +
                    "<p begin=\"00:01.000\" end=\"00:02.000\">" +
                    "<span begin=\"00:01.000\" end=\"00:01.500\">晴</span>" +
                    "<span begin=\"00:01.500\" end=\"00:02.000\">天</span></p>" +
                    "<p begin=\"00:01.000\" end=\"00:02.000\" ttm:role=\"x-translation\">Sunny</p>" +
                    "</body></tt>"
            val searchItems =
                JSONObject()
                    .put(
                        "data",
                        JSONObject().put(
                            "items",
                            JSONArray().put(
                                JSONObject()
                                    .put("id", "7192686136682066")
                                    .put("musicNames", JSONArray().put("晴天"))
                                    .put("artistNames", JSONArray().put("周杰伦"))
                                    .put("ncmMusicIds", JSONArray().put(186016L))
                                    .put("qqMusicIds", JSONArray().put("97773")),
                            ),
                        ),
                    ).toString()
            val detail = JSONObject().put("data", JSONObject().put("lyrics", ttml)).toString()
            val http =
                FakeHttp { _, url, _ ->
                    if (url.contains("/lyrics/search")) {
                        assertTrue(url, url.contains("musicName="))
                        assertTrue(url, url.contains("artistName="))
                        searchItems
                    } else {
                        assertTrue(url, url.contains("/lyrics/get?id=7192686136682066"))
                        assertTrue(url, url.contains("format=ttml"))
                        detail
                    }
                }
            val provider = AmllLyricProvider(http)
            val neteaseOffer = provider.fetch(neteaseQuery)
            assertNotNull(neteaseOffer)
            assertTrue(neteaseOffer!!.exact)
            assertEquals("amll", neteaseOffer.source)
            assertEquals("晴天", neteaseOffer.lines[0].text)
            assertEquals("Sunny", neteaseOffer.lines[0].translation)
            assertEquals(2, neteaseOffer.lines[0].words.size)

            val qqExact = provider.fetch(qqQuery.copy(numericId = "97773"))
            assertNotNull(qqExact)
            assertTrue(qqExact!!.exact)
        }

    @Test
    fun amllProviderMatchesByMetadataWhenPlatformIdsDoNotOverlap() =
        runBlocking {
            val ttml = "<tt><body><p begin=\"00:01.000\" end=\"00:02.000\">晴天</p></body></tt>"
            val searchItems =
                JSONObject()
                    .put(
                        "data",
                        JSONObject().put(
                            "items",
                            JSONArray().put(
                                JSONObject()
                                    .put("id", "42")
                                    .put("musicNames", JSONArray().put("晴天"))
                                    .put("artistNames", JSONArray().put("周杰伦"))
                                    .put("ncmMusicIds", JSONArray())
                                    .put("qqMusicIds", JSONArray()),
                            ),
                        ),
                    ).toString()
            val detail = JSONObject().put("data", JSONObject().put("lyrics", ttml)).toString()
            val http = FakeHttp { _, url, _ -> if (url.contains("/lyrics/search")) searchItems else detail }
            val provider = AmllLyricProvider(http)
            val query = LyricQuery(MusicPlatform.Kugou, "abcdef", 9L, "晴天", "周杰伦", "", 269_000L)
            val offer = provider.fetch(query)
            assertNotNull(offer)
            assertFalse(offer!!.exact)
            assertEquals("amll", offer.source)
            assertEquals("晴天", offer.lines[0].text)
        }
}
