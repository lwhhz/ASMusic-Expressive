package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 取流编排：QQ/酷狗仅走已启用 JS 音源且绝不请求官方，网易云脚本优先+官方兜底，缓存保留实际档位。 */
class StreamResolverTest {
    private fun song(
        platform: MusicPlatform,
        id: Long = 1L,
        sourceId: String = "mid1",
        extra: String = "media1",
    ): Song =
        Song(
            id = id,
            name = "测试歌曲",
            artist = "测试歌手",
            platform = platform,
            sourceId = sourceId,
            platformExtra = extra,
        )

    private class Counters {
        var scriptCalls: Int = 0
        var officialCalls: Int = 0
    }

    @Test
    fun qqUsesContractScriptsAndCachesEffectiveLevelWithoutOfficialRequests() =
        runBlocking {
            val cache = HashMap<String, CachedStream>()
            val counters = Counters()
            var now = 1_000L
            var seenJson: JSONObject? = null
            val resolver =
                StreamResolver(
                    scope = this,
                    cachedUrl = { cache[it] },
                    putCachedUrl = { key, value -> cache[key] = value },
                    isPlayable = { true },
                    hasEnabledScripts = { true },
                    candidatesFor = { json, _ ->
                        counters.scriptCalls++
                        seenJson = JSONObject(json)
                        listOf("https://js.example/q.mp3")
                    },
                    firstPlayable = { candidates, _ -> candidates.firstOrNull() },
                    officialUrl = { _, _ ->
                        counters.officialCalls++
                        ResolvedStream("https://official.example/should-not-be-used.mp3", "standard")
                    },
                    now = { now },
                )
            val first = resolver.resolveOutcome(song(MusicPlatform.QQMusic, extra = "media1"), "exhigh")
            assertEquals("https://js.example/q.mp3", first.stream?.url)
            assertEquals("exhigh", first.stream?.effectiveLevel)
            assertEquals(1, counters.scriptCalls)
            assertEquals(0, counters.officialCalls)
            val query = seenJson!!
            assertEquals("tx", query.getString("source"))
            assertEquals("mid1", query.getString("songmid"))
            assertEquals("media1", query.getString("mediaId"))
            assertEquals("media1", query.getString("strMediaMid"))
            assertEquals("", query.getString("albumAudioId"))
            val cached = cache["1:exhigh"]
            assertNotNull(cached)
            assertEquals("exhigh", cached?.effectiveLevel)
            // 缓存命中必须保留实际生效档位，且不重新取流。
            val second = resolver.resolveOutcome(song(MusicPlatform.QQMusic), "exhigh")
            assertEquals("exhigh", second.stream?.effectiveLevel)
            assertEquals(1, counters.scriptCalls)
            // 超过 10 分钟有效期后必须重新取流。
            now += StreamResolver.CACHE_TTL_MS + 1
            resolver.resolveOutcome(song(MusicPlatform.QQMusic), "exhigh")
            assertEquals(2, counters.scriptCalls)
            assertEquals(0, counters.officialCalls)
        }

    @Test
    fun kugouUsesOnlyEnabledScriptsWithoutOfficialRequests() =
        runBlocking {
            val counters = Counters()
            var seenJson: JSONObject? = null
            val resolver =
                StreamResolver(
                    scope = this,
                    cachedUrl = { null },
                    putCachedUrl = { _, _ -> },
                    isPlayable = { true },
                    hasEnabledScripts = { true },
                    candidatesFor = { json, quality ->
                        counters.scriptCalls++
                        seenJson = JSONObject(json)
                        assertEquals("lossless", quality)
                        listOf("https://js.example/kg.mp3")
                    },
                    firstPlayable = { candidates, _ -> candidates.firstOrNull() },
                    officialUrl = { _, _ ->
                        counters.officialCalls++
                        ResolvedStream("https://official.example/kg.mp3", "lossless")
                    },
                )
            val outcome = resolver.resolveOutcome(song(MusicPlatform.Kugou, sourceId = "HASH", extra = "107"), "lossless")
            assertEquals("https://js.example/kg.mp3", outcome.stream?.url)
            assertEquals("lossless", outcome.stream?.effectiveLevel)
            assertEquals(1, counters.scriptCalls)
            assertEquals(0, counters.officialCalls)
            val query = seenJson!!
            assertEquals("kg", query.getString("source"))
            assertEquals("HASH", query.getString("hash"))
            assertEquals("107", query.getString("albumAudioId"))
            assertEquals("", query.getString("strMediaMid"))
        }

    @Test
    fun qqAndKugouWithoutEnabledScriptsFailWithSourceRequiredAndNeverTouchCandidatesOrOfficial() =
        runBlocking {
            for (platform in listOf(MusicPlatform.QQMusic, MusicPlatform.Kugou)) {
                val counters = Counters()
                val resolver =
                    StreamResolver(
                        scope = this,
                        cachedUrl = { null },
                        putCachedUrl = { _, _ -> },
                        isPlayable = { true },
                        hasEnabledScripts = { false },
                        candidatesFor = { _, _ ->
                            counters.scriptCalls++
                            listOf("https://js.example/unused.mp3")
                        },
                        firstPlayable = { candidates, _ -> candidates.firstOrNull() },
                        officialUrl = { _, _ ->
                            counters.officialCalls++
                            ResolvedStream("https://official.example/should-not-be-used.mp3", "standard")
                        },
                    )
                val outcome = resolver.resolveOutcome(song(platform), "lossless")
                assertNull(outcome.stream)
                assertEquals(StreamFailureReason.SourceRequired, outcome.failure)
                assertEquals(0, counters.scriptCalls)
                assertEquals(0, counters.officialCalls)
            }
        }

    @Test
    fun qqScriptWithNoPlayableCandidateFailsUnavailableWithoutOfficialRequests() =
        runBlocking {
            val counters = Counters()
            val resolver =
                StreamResolver(
                    scope = this,
                    cachedUrl = { null },
                    putCachedUrl = { _, _ -> },
                    isPlayable = { true },
                    hasEnabledScripts = { true },
                    candidatesFor = { _, _ ->
                        counters.scriptCalls++
                        listOf("https://js.example/dead.mp3")
                    },
                    firstPlayable = { _, _ -> null },
                    officialUrl = { _, _ ->
                        counters.officialCalls++
                        ResolvedStream("https://official.example/q.mp3", "standard")
                    },
                )
            val outcome = resolver.resolveOutcome(song(MusicPlatform.QQMusic), "standard")
            assertNull(outcome.stream)
            assertEquals(StreamFailureReason.Unavailable, outcome.failure)
            assertEquals(1, counters.scriptCalls)
            assertEquals(0, counters.officialCalls)
        }

    @Test
    fun neteaseScriptsWinWhenAvailable() =
        runBlocking {
            val counters = Counters()
            val resolver =
                StreamResolver(
                    scope = this,
                    cachedUrl = { null },
                    putCachedUrl = { _, _ -> },
                    isPlayable = { true },
                    hasEnabledScripts = { true },
                    candidatesFor = { _, _ ->
                        counters.scriptCalls++
                        listOf("https://js.example/n.mp3")
                    },
                    firstPlayable = { candidates, _ -> candidates.firstOrNull() },
                    officialUrl = { _, _ ->
                        counters.officialCalls++
                        ResolvedStream("https://official.example/n.mp3", "lossless")
                    },
                )
            val outcome = resolver.resolveOutcome(song(MusicPlatform.Netease, sourceId = "123"), "lossless")
            assertEquals("https://js.example/n.mp3", outcome.stream?.url)
            assertEquals("lossless", outcome.stream?.effectiveLevel)
            assertEquals(1, counters.scriptCalls)
            assertEquals(0, counters.officialCalls)
        }

    @Test
    fun neteaseFallsBackToOfficialWhenScriptsUnavailable() =
        runBlocking {
            val cache = HashMap<String, CachedStream>()
            val counters = Counters()
            val resolver =
                StreamResolver(
                    scope = this,
                    cachedUrl = { cache[it] },
                    putCachedUrl = { key, value -> cache[key] = value },
                    isPlayable = { true },
                    hasEnabledScripts = { false },
                    candidatesFor = { _, _ -> emptyList() },
                    firstPlayable = { _, _ -> null },
                    officialUrl = { _, _ ->
                        counters.officialCalls++
                        ResolvedStream("https://official.example/n.mp3", "lossless")
                    },
                )
            val outcome = resolver.resolveOutcome(song(MusicPlatform.Netease, sourceId = "123"), "lossless")
            assertEquals("https://official.example/n.mp3", outcome.stream?.url)
            assertEquals("lossless", outcome.stream?.effectiveLevel)
            assertEquals(1, counters.officialCalls)
            assertEquals("lossless", cache["1:lossless"]?.effectiveLevel)
        }

    @Test
    fun cachedDeadUrlTriggersFreshScriptResolution() =
        runBlocking {
            val cache = HashMap<String, CachedStream>()
            val counters = Counters()
            val resolver =
                StreamResolver(
                    scope = this,
                    cachedUrl = { cache[it] },
                    putCachedUrl = { key, value -> cache[key] = value },
                    isPlayable = { url -> !url.contains("dead") },
                    hasEnabledScripts = { true },
                    candidatesFor = { _, _ ->
                        counters.scriptCalls++
                        if (counters.scriptCalls == 1) {
                            listOf("https://cdn.example/dead.mp3")
                        } else {
                            listOf("https://cdn.example/fresh.mp3")
                        }
                    },
                    firstPlayable = { candidates, _ -> candidates.firstOrNull() },
                    officialUrl = { _, _ ->
                        counters.officialCalls++
                        ResolvedStream("https://official.example/should-not-be-used.mp3", "standard")
                    },
                )
            val first = resolver.resolveOutcome(song(MusicPlatform.QQMusic), "standard")
            assertEquals("https://cdn.example/dead.mp3", first.stream?.url)
            val second = resolver.resolveOutcome(song(MusicPlatform.QQMusic), "standard")
            assertEquals("https://cdn.example/fresh.mp3", second.stream?.url)
            assertEquals(2, counters.scriptCalls)
            assertEquals(0, counters.officialCalls)
        }
}
