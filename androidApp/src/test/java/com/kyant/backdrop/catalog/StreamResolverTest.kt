package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 取流编排：QQ/酷狗内置优先、脚本仅兜底、网易云脚本优先+官方兜底、缓存保留实际档位。 */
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
        var platformCalls: Int = 0
        var scriptCalls: Int = 0
        var officialCalls: Int = 0
    }

    @Test
    fun qqPlatformSuccessSkipsScriptsAndCachesEffectiveLevel() =
        runBlocking {
            val cache = HashMap<String, CachedStream>()
            val counters = Counters()
            var now = 1_000L
            val resolver =
                StreamResolver(
                    scope = this,
                    cachedUrl = { cache[it] },
                    putCachedUrl = { key, value -> cache[key] = value },
                    isPlayable = { true },
                    hasEnabledScripts = { true },
                    candidatesFor = { _, _ ->
                        counters.scriptCalls++
                        listOf("https://js.example/q.mp3")
                    },
                    firstPlayable = { candidates, _ -> candidates.firstOrNull() },
                    officialUrl = { _, _ -> null },
                    platformStream = { _, _ ->
                        counters.platformCalls++
                        StreamOutcome.success("https://cdn.example/q.mp3", "standard")
                    },
                    now = { now },
                )
            val first = resolver.resolveOutcome(song(MusicPlatform.QQMusic), "exhigh")
            assertEquals("https://cdn.example/q.mp3", first.stream?.url)
            assertEquals("standard", first.stream?.effectiveLevel)
            assertEquals(1, counters.platformCalls)
            assertEquals(0, counters.scriptCalls)
            val cached = cache["1:exhigh"]
            assertNotNull(cached)
            assertEquals("standard", cached?.effectiveLevel)
            // 缓存命中必须保留实际生效档位（exhigh 请求回退到 128 → standard），且不重新取流。
            val second = resolver.resolveOutcome(song(MusicPlatform.QQMusic), "exhigh")
            assertEquals("standard", second.stream?.effectiveLevel)
            assertEquals(1, counters.platformCalls)
            // 超过 10 分钟有效期后必须重新取流。
            now += StreamResolver.CACHE_TTL_MS + 1
            resolver.resolveOutcome(song(MusicPlatform.QQMusic), "exhigh")
            assertEquals(2, counters.platformCalls)
        }

    @Test
    fun qqPlatformFailureWithoutScriptsKeepsReasonAndSkipsScripts() =
        runBlocking {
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
                        listOf("https://js.example/q.mp3")
                    },
                    firstPlayable = { candidates, _ -> candidates.firstOrNull() },
                    officialUrl = { _, _ -> null },
                    platformStream = { _, _ ->
                        counters.platformCalls++
                        StreamOutcome.failure(StreamFailureReason.NoPermission)
                    },
                )
            val outcome = resolver.resolveOutcome(song(MusicPlatform.QQMusic), "lossless")
            assertNull(outcome.stream)
            assertEquals(StreamFailureReason.NoPermission, outcome.failure)
            assertEquals(1, counters.platformCalls)
            assertEquals(0, counters.scriptCalls)
        }

    @Test
    fun qqPlatformFailureFallsBackToScriptsOnlyWhenEnabled() =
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
                        listOf("https://js.example/q.mp3")
                    },
                    firstPlayable = { candidates, _ -> candidates.firstOrNull() },
                    officialUrl = { _, _ -> null },
                    platformStream = { _, _ ->
                        counters.platformCalls++
                        StreamOutcome.failure(StreamFailureReason.LoginExpired)
                    },
                )
            val outcome = resolver.resolveOutcome(song(MusicPlatform.Kugou, sourceId = "HASH", extra = "107"), "lossless")
            assertEquals("https://js.example/q.mp3", outcome.stream?.url)
            assertEquals("lossless", outcome.stream?.effectiveLevel)
            assertEquals(1, counters.platformCalls)
            assertEquals(1, counters.scriptCalls)
        }

    @Test
    fun qqScriptFallbackFailureKeepsPlatformReason() =
        runBlocking {
            val resolver =
                StreamResolver(
                    scope = this,
                    cachedUrl = { null },
                    putCachedUrl = { _, _ -> },
                    isPlayable = { true },
                    hasEnabledScripts = { true },
                    candidatesFor = { _, _ -> listOf("https://js.example/q.mp3") },
                    firstPlayable = { _, _ -> null },
                    officialUrl = { _, _ -> null },
                    platformStream = { _, _ -> StreamOutcome.failure(StreamFailureReason.NoPermission) },
                )
            val outcome = resolver.resolveOutcome(song(MusicPlatform.QQMusic), "standard")
            assertNull(outcome.stream)
            assertEquals(StreamFailureReason.NoPermission, outcome.failure)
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
    fun cachedDeadUrlTriggersFreshResolution() =
        runBlocking {
            val cache = HashMap<String, CachedStream>()
            var platformCalls = 0
            val resolver =
                StreamResolver(
                    scope = this,
                    cachedUrl = { cache[it] },
                    putCachedUrl = { key, value -> cache[key] = value },
                    isPlayable = { url -> !url.contains("dead") },
                    hasEnabledScripts = { false },
                    candidatesFor = { _, _ -> emptyList() },
                    firstPlayable = { _, _ -> null },
                    officialUrl = { _, _ -> null },
                    platformStream = { _, _ ->
                        platformCalls++
                        if (platformCalls == 1) {
                            StreamOutcome.success("https://cdn.example/dead.mp3", "standard")
                        } else {
                            StreamOutcome.success("https://cdn.example/fresh.mp3", "standard")
                        }
                    },
                )
            val first = resolver.resolveOutcome(song(MusicPlatform.QQMusic), "standard")
            assertEquals("https://cdn.example/dead.mp3", first.stream?.url)
            val second = resolver.resolveOutcome(song(MusicPlatform.QQMusic), "standard")
            assertEquals("https://cdn.example/fresh.mp3", second.stream?.url)
            assertEquals(2, platformCalls)
        }
}
