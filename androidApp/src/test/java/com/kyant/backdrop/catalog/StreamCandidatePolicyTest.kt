package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 音源脚本取流规则：探测码判定（2xx/3xx 可用，416 需改 HEAD 重探）、候选去空去重按延迟排序、
 * 脚本查询 JSON 的平台字段 / 本地歌曲短路 / sourceId 回落与 cover 兜底。
 */
class StreamCandidatePolicyTest {
    @Test
    fun acceptableProbeCodeIsAny2xxOr3xx() {
        assertFalse(StreamCandidatePolicy.isAcceptableProbeCode(null))
        assertFalse(StreamCandidatePolicy.isAcceptableProbeCode(199))
        assertTrue(StreamCandidatePolicy.isAcceptableProbeCode(200))
        assertTrue(StreamCandidatePolicy.isAcceptableProbeCode(206))
        assertTrue(StreamCandidatePolicy.isAcceptableProbeCode(302))
        assertTrue(StreamCandidatePolicy.isAcceptableProbeCode(399))
        assertFalse(StreamCandidatePolicy.isAcceptableProbeCode(400))
        assertFalse(StreamCandidatePolicy.isAcceptableProbeCode(416))
        assertFalse(StreamCandidatePolicy.isAcceptableProbeCode(404))
    }

    @Test
    fun only416RetriesWithHead() {
        assertTrue(StreamCandidatePolicy.shouldRetryWithHead(416))
        assertFalse(StreamCandidatePolicy.shouldRetryWithHead(200))
        assertFalse(StreamCandidatePolicy.shouldRetryWithHead(403))
        assertFalse(StreamCandidatePolicy.shouldRetryWithHead(null))
    }

    @Test
    fun orderCandidatesDropsBlanksSortsByLatencyAndDeduplicates() {
        val results =
            listOf(
                NodeScriptResult("a", "https://slow", null, latencyMs = 300),
                NodeScriptResult("b", null, "error", latencyMs = 50),
                NodeScriptResult("c", " ", "error", latencyMs = 60),
                NodeScriptResult("d", "https://fast", null, latencyMs = 100),
                NodeScriptResult("e", "https://mid", null, latencyMs = 200),
                NodeScriptResult("f", "https://fast", null, latencyMs = 250),
            )

        assertEquals(
            listOf("https://fast", "https://mid", "https://slow"),
            StreamCandidatePolicy.orderCandidates(results),
        )
    }

    @Test
    fun orderCandidatesUpgradesPlainHttpStreamUrlToHttps() {
        val results =
            listOf(
                NodeScriptResult("a", "http://ws.stream.qqmusic.qq.com/a.mp3", null, latencyMs = 100),
                NodeScriptResult("b", "https://ws.stream.qqmusic.qq.com/a.mp3", null, latencyMs = 200),
                NodeScriptResult("c", "http://fsandroid.tx.kugou.com/b.mp3", null, latencyMs = 300),
                NodeScriptResult("d", "  HTTPS://cdn.example.com/c.mp3  ", null, latencyMs = 400),
            )

        assertEquals(
            listOf(
                "https://ws.stream.qqmusic.qq.com/a.mp3",
                "https://fsandroid.tx.kugou.com/b.mp3",
                "HTTPS://cdn.example.com/c.mp3",
            ),
            StreamCandidatePolicy.orderCandidates(results),
        )
    }

    @Test
    fun localSongHasNoScriptQuery() {
        val local = Song(id = 1, name = "local", artist = "a", platform = MusicPlatform.Local)

        assertNull(StreamCandidatePolicy.songQuery(local))
    }

    @Test
    fun neteaseQueryFallsBackToIdAndEmptyCover() {
        val song =
            Song(
                id = 186016,
                name = "晴天",
                artist = "周杰伦",
                album = "叶惠美",
                albumId = 18905,
                durationMs = 269_000,
                coverUrl = null,
                platform = MusicPlatform.Netease,
                sourceId = "",
            )

        val json = JSONObject(StreamCandidatePolicy.songQuery(song)!!)

        assertEquals(186016L, json.getLong("id"))
        assertEquals("晴天", json.getString("name"))
        assertEquals("周杰伦", json.getString("artist"))
        assertEquals("叶惠美", json.getString("album"))
        assertEquals(269_000L, json.getLong("duration"))
        assertEquals("", json.getString("cover"))
        assertEquals("wy", json.getString("source"))
        assertEquals("186016", json.getString("sourceId"))
        assertEquals("186016", json.getString("songmid"))
        assertEquals("186016", json.getString("hash"))
        assertEquals(18905L, json.getLong("albumId"))
    }

    @Test
    fun platformSongUsesSourceIdForAllThreeIdFields() {
        val song =
            Song(
                id = 42,
                name = "q",
                artist = "a",
                album = "b",
                durationMs = 123_000,
                coverUrl = "https://cover/x.jpg",
                platform = MusicPlatform.QQMusic,
                sourceId = "003abc",
                platformExtra = "003media",
            )

        val json = JSONObject(StreamCandidatePolicy.songQuery(song)!!)

        assertEquals("tx", json.getString("source"))
        assertEquals("003abc", json.getString("sourceId"))
        assertEquals("003abc", json.getString("songmid"))
        assertEquals("003abc", json.getString("hash"))
        assertEquals("003media", json.getString("platformExtra"))
        assertEquals("003media", json.getString("mediaId"))
        assertEquals("003media", json.getString("strMediaMid"))
        assertEquals("", json.getString("albumAudioId"))
        assertEquals("https://cover/x.jpg", json.getString("cover"))
    }

    @Test
    fun kugouQueryMapsPlatformExtraToAlbumAudioId() {
        val song =
            Song(
                id = 43,
                name = "k",
                artist = "a",
                album = "b",
                platform = MusicPlatform.Kugou,
                sourceId = "HASH123",
                platformExtra = "107",
            )

        val json = JSONObject(StreamCandidatePolicy.songQuery(song)!!)

        assertEquals("kg", json.getString("source"))
        assertEquals("HASH123", json.getString("hash"))
        assertEquals("107", json.getString("platformExtra"))
        assertEquals("107", json.getString("albumAudioId"))
        assertEquals("", json.getString("strMediaMid"))
    }
}
