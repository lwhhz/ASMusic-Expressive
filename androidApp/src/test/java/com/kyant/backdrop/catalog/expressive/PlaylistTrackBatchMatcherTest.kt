package com.kyant.backdrop.catalog.expressive

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class PlaylistTrackBatchMatcherTest {
    private class MemoryStorage : OnlineMatchStorage {
        val values = mutableMapOf<String, String>()

        override fun read(key: String): String? = values[key]

        override fun write(
            key: String,
            value: String,
        ) {
            values[key] = value
        }
    }

    private class FakeMetadataSource(
        override val platform: MusicPlatform,
        private val sourceLookup: suspend (String) -> TrackMetadataCandidate? = { null },
        private val isrcLookup: suspend (String) -> TrackMetadataCandidate? = { null },
        private val searchProvider: suspend (String) -> List<TrackMetadataCandidate> = { emptyList() },
    ) : MetadataSource {
        val queries: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val sourceLookupCalls = AtomicInteger(0)
        val isrcLookupCalls = AtomicInteger(0)

        override suspend fun search(query: String): List<TrackMetadataCandidate> {
            queries += query
            return searchProvider(query)
        }

        override suspend fun lookupBySourceId(sourceId: String): TrackMetadataCandidate? {
            sourceLookupCalls.incrementAndGet()
            return sourceLookup(sourceId)
        }

        override suspend fun lookupByIsrc(isrc: String): TrackMetadataCandidate? {
            isrcLookupCalls.incrementAndGet()
            return isrcLookup(isrc)
        }
    }

    @Test
    fun normalizationHandlesCaseWidthPunctuationAndMultiArtistMatching() =
        runBlocking {
            assertEquals("abc123", TrackMetadataMatcher.normalize(" ＡＢＣ　１２３！！"))
            val source =
                FakeMetadataSource(MusicPlatform.Netease) {
                    listOf(
                        candidate(
                            platformId = "wy",
                            sourceId = "1",
                            name = "ＮＩＧＨＴ　ＳＩＧＮＡＬ",
                            artist = "ＬＩＮ ＷＵ / B",
                            album = "夜航",
                            durationMs = 211_000L,
                        ),
                    )
                }
            val matcher = TrackMetadataMatcher(MetadataSourceRegistry(listOf(source)))
            val outcome =
                matcher.matchOutcome(
                    TrackMetadataQuery(
                        name = "night signal!",
                        artist = "Lin Wu & B",
                        album = "夜航",
                        durationMs = 210_000L,
                    ),
                ) as TrackMatchOutcome.Matched
            assertEquals(TrackMatchConfidence.HIGH, outcome.match.confidence)
            assertTrue(
                outcome.match.reasons.containsAll(
                    listOf(
                        TrackMatchReason.TITLE_EXACT,
                        TrackMatchReason.ARTIST_MATCH,
                        TrackMatchReason.DURATION_CLOSE,
                        TrackMatchReason.ALBUM_CLOSE,
                    ),
                ),
            )
            assertEquals(1, source.queries.size)

            val stringQueryMatch =
                TrackMetadataMatcher.scoreDetailed(
                    query = TrackMetadataQuery(name = "夜航信号", artist = "林雾 & 别的", durationMs = 210_000L),
                    candidate = candidate("wy", "2", "夜航信号", "林雾、别的", durationMs = 211_000L),
                )
            assertTrue(stringQueryMatch.accepted)
            assertEquals(TrackMatchConfidence.HIGH, stringQueryMatch.confidence)
            assertTrue(stringQueryMatch.reasons.contains(TrackMatchReason.ARTIST_MATCH))
        }

    @Test
    fun rejectsVersionArtistAndDurationConflicts() =
        runBlocking {
            val conflictTitles =
                listOf(
                    "夜航信号 (Live)",
                    "夜航信号 Remix",
                    "夜航信号 伴奏",
                    "夜航信号 DJ",
                    "夜航信号 翻唱",
                )
            for (candidateTitle in conflictTitles) {
                val source =
                    FakeMetadataSource(MusicPlatform.Netease) {
                        listOf(candidate("wy", "1", candidateTitle, "林雾", durationMs = 210_000L))
                    }
                val outcome =
                    TrackMetadataMatcher(MetadataSourceRegistry(listOf(source)))
                        .matchOutcome(TrackMetadataQuery("夜航信号", "林雾", durationMs = 210_000L))
                assertTrue("$candidateTitle 应被版本冲突拒配", outcome is TrackMatchOutcome.Unmatched)
                assertEquals(TrackMatchReason.VERSION_CONFLICT, (outcome as TrackMatchOutcome.Unmatched).reason)
            }

            val artistSource =
                FakeMetadataSource(MusicPlatform.Netease) {
                    listOf(candidate("wy", "1", "夜航信号", "别的歌手", durationMs = 210_000L))
                }
            val artistOutcome =
                TrackMetadataMatcher(MetadataSourceRegistry(listOf(artistSource)))
                    .matchOutcome(TrackMetadataQuery("夜航信号", "林雾", durationMs = 210_000L))
            assertEquals(
                TrackMatchReason.ARTIST_CONFLICT,
                (artistOutcome as TrackMatchOutcome.Unmatched).reason,
            )

            val durationSource =
                FakeMetadataSource(MusicPlatform.Netease) {
                    listOf(candidate("wy", "1", "夜航信号", "林雾", durationMs = 226_000L))
                }
            val durationOutcome =
                TrackMetadataMatcher(MetadataSourceRegistry(listOf(durationSource)))
                    .matchOutcome(TrackMetadataQuery("夜航信号", "林雾", durationMs = 210_000L))
            assertEquals(
                TrackMatchReason.DURATION_CONFLICT,
                (durationOutcome as TrackMatchOutcome.Unmatched).reason,
            )

            val withinLimitSource =
                FakeMetadataSource(MusicPlatform.Netease) {
                    listOf(candidate("wy", "1", "夜航信号", "林雾", durationMs = 224_000L))
                }
            val withinLimitOutcome =
                TrackMetadataMatcher(MetadataSourceRegistry(listOf(withinLimitSource)))
                    .matchOutcome(TrackMetadataQuery("夜航信号", "林雾", durationMs = 210_000L))
            assertTrue(withinLimitOutcome is TrackMatchOutcome.LowConfidence)
        }

    @Test
    fun lowConfidenceCandidateIsNotAutoAdopted() =
        runBlocking {
            val source =
                FakeMetadataSource(MusicPlatform.Netease) {
                    listOf(candidate("wy", "1", "夜航信号", "林雾", durationMs = 0L))
                }
            val matcher = TrackMetadataMatcher(MetadataSourceRegistry(listOf(source)))
            val query = TrackMetadataQuery(name = "夜航信号", artist = "", durationMs = 0L)
            val outcome = matcher.matchOutcome(query)
            assertTrue(outcome is TrackMatchOutcome.LowConfidence)
            val low = outcome as TrackMatchOutcome.LowConfidence
            assertEquals(TrackMatchConfidence.MEDIUM, low.match.confidence)
            assertTrue(low.match.score >= TrackMetadataMatcher.ACCEPT_SCORE)
            assertNull(matcher.match(query))

            val batchMatcher = PlaylistTrackBatchMatcher(matcher, maxConcurrency = 1)
            val item =
                batchMatcher
                    .matchAll(
                        listOf(SourcePlaylistEntry(title = "夜航信号", artists = emptyList(), durationMs = 0L)),
                        "wy",
                    ).single()
            assertEquals(PlaylistTrackMatchStatus.LOW_CONFIDENCE, item.status)
            assertTrue(item.match?.reasons?.contains(TrackMatchReason.TITLE_EXACT) == true)
        }

    @Test
    fun exactSourceIdLookupWinsWithoutSearchingOrUsingIsrc() =
        runBlocking {
            val source =
                FakeMetadataSource(
                    platform = MusicPlatform.Netease,
                    searchProvider = { error("不应在源 ID 直连命中后继续搜索") },
                    sourceLookup = { id ->
                        if (id == "42") {
                            candidate("wy", "42", "完全不同的标题", "别的歌手", durationMs = 999_000L)
                        } else {
                            null
                        }
                    },
                    isrcLookup = { error("源 ID 已命中时不应再查 ISRC") },
                )
            val outcome =
                TrackMetadataMatcher(MetadataSourceRegistry(listOf(source)))
                    .matchOutcome(
                        TrackMetadataQuery(
                            name = "夜航信号",
                            artist = "林雾",
                            isrc = "GBUM71505902",
                            sourcePlatform = "wy",
                            sourceTrackId = "42",
                        ),
                    ) as TrackMatchOutcome.Matched
            assertEquals("42", outcome.match.candidate.sourceId)
            assertEquals(TrackMatchConfidence.HIGH, outcome.match.confidence)
            assertTrue(outcome.match.reasons.contains(TrackMatchReason.EXACT_SOURCE_ID))
            assertEquals(TrackMetadataMatcher.EXACT_SOURCE_ID_SCORE, outcome.match.score, 0.001)
            assertTrue(source.queries.isEmpty())
            assertEquals(1, source.sourceLookupCalls.get())
            assertEquals(0, source.isrcLookupCalls.get())
        }

    @Test
    fun exactSourceIdFromSearchCandidatesBeatsHigherScoringTextMatches() =
        runBlocking {
            val source =
                FakeMetadataSource(MusicPlatform.Netease) {
                    listOf(
                        candidate("wy", "100", "夜航信号", "林雾", durationMs = 211_000L),
                        candidate("wy", "42", "完全不同的标题", "别的歌手", durationMs = 999_000L),
                    )
                }
            val outcome =
                TrackMetadataMatcher(MetadataSourceRegistry(listOf(source)))
                    .matchOutcome(
                        TrackMetadataQuery(
                            name = "夜航信号",
                            artist = "林雾",
                            durationMs = 210_000L,
                            sourcePlatform = "wy",
                            sourceTrackId = "42",
                        ),
                    ) as TrackMatchOutcome.Matched
            assertEquals("42", outcome.match.candidate.sourceId)
            assertTrue(outcome.match.reasons.contains(TrackMatchReason.EXACT_SOURCE_ID))
        }

    @Test
    fun exactIsrcLookupAndCandidateMatchBeatTextCandidates() =
        runBlocking {
            val lookupSource =
                FakeMetadataSource(
                    platform = MusicPlatform.Netease,
                    searchProvider = { error("ISRC 直连命中后不应搜索") },
                    isrcLookup = { isrc ->
                        if (normalizeIsrc(isrc) == "GBUM71505902") {
                            candidate("wy", "9", "不同标题", "别的歌手", durationMs = 500_000L, isrc = "GB-UM7-15-05902")
                        } else {
                            null
                        }
                    },
                )
            val lookupOutcome =
                TrackMetadataMatcher(MetadataSourceRegistry(listOf(lookupSource)))
                    .matchOutcome(
                        TrackMetadataQuery(
                            name = "Hey Jude",
                            artist = "The Beatles",
                            isrc = "GB-UM7-15-05902",
                            sourcePlatform = "deezer",
                            sourceTrackId = "123",
                        ),
                    ) as TrackMatchOutcome.Matched
            assertEquals("9", lookupOutcome.match.candidate.sourceId)
            assertTrue(lookupOutcome.match.reasons.contains(TrackMatchReason.EXACT_ISRC))
            assertEquals(TrackMetadataMatcher.EXACT_ISRC_SCORE, lookupOutcome.match.score, 0.001)
            assertTrue(lookupSource.queries.isEmpty())
            assertEquals(0, lookupSource.sourceLookupCalls.get())

            val searchSource =
                FakeMetadataSource(MusicPlatform.Netease) {
                    listOf(
                        candidate("wy", "200", "Hey Jude", "The Beatles", durationMs = 429_000L),
                        candidate("wy", "201", "不同标题", "别的歌手", durationMs = 500_000L, isrc = "GBUM71505902"),
                    )
                }
            val searchOutcome =
                TrackMetadataMatcher(MetadataSourceRegistry(listOf(searchSource)))
                    .matchOutcome(
                        TrackMetadataQuery(
                            name = "Hey Jude",
                            artist = "The Beatles",
                            durationMs = 429_000L,
                            isrc = "GB-UM7-15-05902",
                        ),
                    ) as TrackMatchOutcome.Matched
            assertEquals("201", searchOutcome.match.candidate.sourceId)
            assertTrue(searchOutcome.match.reasons.contains(TrackMatchReason.EXACT_ISRC))
        }

    @Test
    fun samePlatformHighConfidenceBeatsHigherScoringCrossPlatformCandidate() =
        runBlocking {
            val qqSource =
                FakeMetadataSource(MusicPlatform.QQMusic) {
                    listOf(
                        candidate(
                            platformId = "tx",
                            sourceId = "tx1",
                            name = "夜航信号",
                            artist = "林雾 & 别的",
                            album = "夜航",
                            durationMs = 212_000L,
                        ),
                    )
                }
            val neteaseSource =
                FakeMetadataSource(MusicPlatform.Netease) {
                    listOf(
                        candidate(
                            platformId = "wy",
                            sourceId = "wy1",
                            name = "夜航信号",
                            artist = "林雾",
                            album = "",
                            durationMs = 212_000L,
                        ),
                    )
                }
            val query =
                TrackMetadataQuery(
                    name = "夜航信号",
                    artist = "林雾 / 别的",
                    album = "夜航",
                    durationMs = 211_000L,
                    artists = listOf("林雾", "别的"),
                    sourcePlatform = "wy",
                )
            val crossScore =
                TrackMetadataMatcher.scoreDetailed(query, candidate("tx", "tx1", "夜航信号", "林雾 & 别的", "夜航", 212_000L))
            val samePlatformScore =
                TrackMetadataMatcher.scoreDetailed(query, candidate("wy", "wy1", "夜航信号", "林雾", "", 212_000L))
            assertEquals(TrackMatchConfidence.HIGH, crossScore.confidence)
            assertEquals(TrackMatchConfidence.HIGH, samePlatformScore.confidence)
            assertTrue(crossScore.score > samePlatformScore.score)

            val matcher = TrackMetadataMatcher(MetadataSourceRegistry(listOf(qqSource, neteaseSource)))
            val outcome = matcher.matchOutcome(query) as TrackMatchOutcome.Matched
            assertEquals(MusicPlatform.Netease, outcome.match.candidate.platform)
            assertEquals("wy1", outcome.match.candidate.sourceId)
            assertTrue(outcome.match.reasons.contains(TrackMatchReason.SAME_PLATFORM))
        }

    @Test
    fun equalScoreCandidatesPreferNeteaseThenQqThenKugouAndOnlyRegisteredSources() =
        runBlocking {
            val kugou = FakeMetadataSource(MusicPlatform.Kugou) { listOf(candidate("kg", "kg1", "夜航信号", "林雾", durationMs = 211_000L)) }
            val qq = FakeMetadataSource(MusicPlatform.QQMusic) { listOf(candidate("tx", "tx1", "夜航信号", "林雾", durationMs = 211_000L)) }
            val netease = FakeMetadataSource(MusicPlatform.Netease) { listOf(candidate("wy", "wy1", "夜航信号", "林雾", durationMs = 211_000L)) }
            val query = TrackMetadataQuery("夜航信号", "林雾", durationMs = 210_000L, sourcePlatform = "spotify")
            val all = TrackMetadataMatcher(MetadataSourceRegistry(listOf(kugou, qq, netease)))
            val best = all.matchOutcome(query) as TrackMatchOutcome.Matched
            assertEquals(MusicPlatform.Netease, best.match.candidate.platform)

            val withoutNetease = TrackMetadataMatcher(MetadataSourceRegistry(listOf(kugou, qq)))
            val second = withoutNetease.matchOutcome(query) as TrackMatchOutcome.Matched
            assertEquals(MusicPlatform.QQMusic, second.match.candidate.platform)

            val onlyKugou = FakeMetadataSource(MusicPlatform.Kugou) { listOf(candidate("kg", "kg2", "夜航信号", "林雾", durationMs = 211_000L)) }
            val kugouRegistry = MetadataSourceRegistry(listOf(onlyKugou))
            val outcome =
                TrackMetadataMatcher(kugouRegistry)
                    .matchOutcome(
                        TrackMetadataQuery("夜航信号", "林雾", durationMs = 210_000L, sourcePlatform = "wy"),
                    ) as TrackMatchOutcome.Matched
            assertEquals(MusicPlatform.Kugou, outcome.match.candidate.platform)
            assertEquals(listOf(MusicPlatform.Kugou), kugouRegistry.platforms)
            assertEquals(1, onlyKugou.queries.size)
        }

    @Test
    fun newFakeMetadataSourceOnlyNeedsRegistration() =
        runBlocking {
            class FakeLibrarySource : MetadataSource {
                override val platform: MusicPlatform = MusicPlatform.QQMusic

                override suspend fun search(query: String): List<TrackMetadataCandidate> =
                    listOf(
                        candidate(
                            platformId = "tx",
                            sourceId = "fake-1",
                            name = "夜航信号",
                            artist = "林雾",
                            album = "夜航",
                            durationMs = 210_000L,
                        ),
                    )
            }

            val matcher = TrackMetadataMatcher(MetadataSourceRegistry(listOf(FakeLibrarySource())))
            val outcome =
                matcher.matchOutcome(
                    TrackMetadataQuery(
                        name = "夜航信号",
                        artist = "林雾",
                        album = "夜航",
                        durationMs = 211_000L,
                        artists = listOf("林雾"),
                    ),
                ) as TrackMatchOutcome.Matched
            assertEquals(MusicPlatform.QQMusic, outcome.match.candidate.platform)
            assertEquals("fake-1", outcome.match.candidate.sourceId)
            assertEquals(TrackMatchConfidence.HIGH, outcome.match.confidence)
        }

    @Test
    fun matcherReusesSearchCacheUntilTtlExpires() =
        runBlocking {
            var now = 1_000L
            val searchCalls = AtomicInteger(0)
            val source =
                FakeMetadataSource(MusicPlatform.Netease) {
                    searchCalls.incrementAndGet()
                    listOf(candidate("wy", "1", "夜航信号", "林雾", durationMs = 210_000L))
                }
            val matcher =
                TrackMetadataMatcher(
                    sources = MetadataSourceRegistry(listOf(source)),
                    searchCacheTtlMs = 1_000L,
                    clock = { now },
                )
            val query = TrackMetadataQuery("夜航信号", "林雾", durationMs = 211_000L)
            assertTrue(matcher.matchOutcome(query) is TrackMatchOutcome.Matched)
            assertTrue(matcher.matchOutcome(query) is TrackMatchOutcome.Matched)
            assertEquals(1, searchCalls.get())
            now = 2_001L
            assertTrue(matcher.matchOutcome(query) is TrackMatchOutcome.Matched)
            assertEquals(2, searchCalls.get())

            val concurrentCalls = AtomicInteger(0)
            val burstSource =
                FakeMetadataSource(MusicPlatform.Netease) {
                    concurrentCalls.incrementAndGet()
                    delay(30L)
                    listOf(candidate("wy", "2", "夜航信号", "林雾", durationMs = 210_000L))
                }
            val burstMatcher = TrackMetadataMatcher(MetadataSourceRegistry(listOf(burstSource)))
            val outcomes = (1..3).map { async { burstMatcher.matchOutcome(query) } }.awaitAll()
            assertTrue(outcomes.all { it is TrackMatchOutcome.Matched })
            assertEquals(1, concurrentCalls.get())
        }

    @Test
    fun batchHonorsConcurrencyLimitProgressAndPreservesOrder() =
        runBlocking {
            val active = AtomicInteger(0)
            val maxActive = AtomicInteger(0)
            val source =
                FakeMetadataSource(MusicPlatform.Netease) { query ->
                    val current = active.incrementAndGet()
                    maxActive.accumulateAndGet(current, ::maxOf)
                    try {
                        delay(60L)
                        val title = query.substringBefore(' ')
                        listOf(
                            candidate(
                                platformId = "wy",
                                sourceId = query,
                                name = title,
                                artist = "林雾",
                                durationMs = 210_000L,
                            ),
                        )
                    } finally {
                        active.decrementAndGet()
                    }
                }
            val matcher = TrackMetadataMatcher(MetadataSourceRegistry(listOf(source)), searchPermits = 3)
            val batchMatcher = PlaylistTrackBatchMatcher(matcher, maxConcurrency = 3, perTrackTimeoutMs = 5_000L)
            val entries =
                (1..8).map { index ->
                    SourcePlaylistEntry(
                        title = "曲目$index",
                        artists = listOf("林雾"),
                        durationMs = 210_000L,
                    )
                }
            val progress = mutableListOf<Pair<Int, Int>>()
            val items =
                batchMatcher.matchAll(entries, sourcePlatform = "wy") { done, total ->
                    progress += done to total
                }
            assertEquals(8, items.size)
            assertEquals((0 until 8).toList(), items.map { it.index })
            assertTrue(items.all { it.status == PlaylistTrackMatchStatus.MATCHED })
            assertEquals(entries.map { it.title }, items.map { it.entry.title })
            assertEquals(8, progress.size)
            assertEquals((1..8).toList(), progress.map { it.first })
            assertTrue(progress.all { it.second == 8 })
            assertTrue("并发应被限制在 3 以内，实际 ${maxActive.get()}", maxActive.get() <= 3)
            assertTrue("批量匹配应实际并发执行，实际 ${maxActive.get()}", maxActive.get() >= 2)
        }

    @Test
    fun batchTimesOutSingleTrackAndContinuesOthers() =
        runBlocking {
            val source =
                FakeMetadataSource(MusicPlatform.Netease) { query ->
                    if (query.startsWith("慢歌")) delay(5_000L)
                    listOf(candidate("wy", query, "快歌", "林雾", durationMs = 210_000L))
                }
            val matcher = TrackMetadataMatcher(MetadataSourceRegistry(listOf(source)))
            val batchMatcher = PlaylistTrackBatchMatcher(matcher, maxConcurrency = 2, perTrackTimeoutMs = 60L)
            val entries =
                listOf(
                    SourcePlaylistEntry(title = "慢歌", artists = listOf("林雾"), durationMs = 210_000L),
                    SourcePlaylistEntry(title = "快歌", artists = listOf("林雾"), durationMs = 210_000L),
                )
            val progress = mutableListOf<Int>()
            val items = batchMatcher.matchAll(entries, sourcePlatform = "wy") { done, _ -> progress += done }
            assertEquals(2, items.size)
            assertEquals(PlaylistTrackMatchStatus.UNMATCHED, items[0].status)
            assertEquals(TrackMatchReason.TIMEOUT, items[0].reason)
            assertEquals(PlaylistTrackMatchStatus.MATCHED, items[1].status)
            assertEquals(2, progress.size)
        }

    @Test
    fun batchCancellationCancelsWholeJob() =
        runBlocking {
            withTimeout(2_000L) {
                val source =
                    FakeMetadataSource(MusicPlatform.Netease) {
                        delay(10_000L)
                        emptyList()
                    }
                val matcher = TrackMetadataMatcher(MetadataSourceRegistry(listOf(source)))
                val batchMatcher = PlaylistTrackBatchMatcher(matcher, maxConcurrency = 2, perTrackTimeoutMs = 10_000L)
                val entries =
                    (1..4).map { index ->
                        SourcePlaylistEntry(title = "曲目$index", artists = listOf("林雾"), durationMs = 210_000L)
                    }
                var progressCalls = 0
                val job =
                    launch {
                        batchMatcher.matchAll(entries, sourcePlatform = "wy") { _, _ ->
                            progressCalls++
                        }
                    }
                delay(100L)
                job.cancel()
                job.join()
                assertTrue(job.isCancelled)
                assertEquals(0, progressCalls)
            }
        }

    @Test
    fun batchDeduplicatesSameMatchedCandidateAndReportsSourceErrors() =
        runBlocking {
            val shared = candidate("wy", "same", "夜航信号", "林雾", durationMs = 210_000L)
            val source = FakeMetadataSource(MusicPlatform.Netease) { listOf(shared) }
            val batchMatcher =
                PlaylistTrackBatchMatcher(
                    TrackMetadataMatcher(MetadataSourceRegistry(listOf(source))),
                    maxConcurrency = 1,
                )
            val entries =
                listOf(
                    SourcePlaylistEntry(title = "夜航信号", artists = listOf("林雾"), durationMs = 210_000L),
                    SourcePlaylistEntry(title = "夜航信号", artists = listOf("林雾"), durationMs = 210_000L),
                )
            val items = batchMatcher.matchAll(entries, sourcePlatform = "wy")
            assertEquals(PlaylistTrackMatchStatus.MATCHED, items[0].status)
            assertEquals(PlaylistTrackMatchStatus.UNMATCHED, items[1].status)
            assertEquals(TrackMatchReason.DUPLICATE, items[1].reason)
            assertEquals(0, items[1].duplicateOfIndex)
            assertNull(items[1].match)

            val failingSource =
                FakeMetadataSource(MusicPlatform.Netease) {
                    throw IllegalStateException("曲库异常")
                }
            val failedItems =
                PlaylistTrackBatchMatcher(
                    TrackMetadataMatcher(MetadataSourceRegistry(listOf(failingSource))),
                    maxConcurrency = 1,
                ).matchAll(
                    listOf(SourcePlaylistEntry(title = "夜航信号", artists = listOf("林雾"), durationMs = 210_000L)),
                    sourcePlatform = "wy",
                )
            assertEquals(PlaylistTrackMatchStatus.UNMATCHED, failedItems.single().status)
            assertEquals(TrackMatchReason.SOURCE_ERROR, failedItems.single().reason)
            assertTrue(
                failedItems
                    .single()
                    .message
                    .orEmpty()
                    .contains("曲库查询失败"),
            )
        }

    @Test
    fun sourcePlaylistEntryConvertsToDetailedQuery() {
        val query =
            SourcePlaylistEntry(
                title = "Hey Jude",
                artists = listOf("The Beatles"),
                album = "1",
                durationMs = 429_000L,
                isrc = "GBUM71505902",
                platformTrackId = "1440857781",
            ).toTrackMetadataQuery("deezer")
        assertEquals("Hey Jude", query.name)
        assertEquals("The Beatles", query.artist)
        assertEquals(listOf("The Beatles"), query.artists)
        assertEquals("1", query.album)
        assertEquals(429_000L, query.durationMs)
        assertEquals("GBUM71505902", query.isrc)
        assertEquals("deezer", query.sourcePlatform)
        assertEquals("1440857781", query.sourceTrackId)
    }

    @Test
    fun adaptationCachePersistsIsrcConfidenceAndReasons() {
        val storage = MemoryStorage()
        val cache = AdaptationMatchCache(storage)
        val fingerprint = TrackFileFingerprint.of("content://tree/import.mp3", 1024L, 1000L)
        cache.storeMatch(
            fingerprint,
            TrackMetadataMatch(
                candidate =
                    candidate(
                        platformId = "wy",
                        sourceId = "42",
                        name = "夜航信号",
                        artist = "林雾",
                        durationMs = 210_000L,
                        isrc = "GBUM71505902",
                    ),
                score = 115.0,
                confidence = TrackMatchConfidence.MEDIUM,
                reasons = listOf(TrackMatchReason.TITLE_EXACT, TrackMatchReason.DURATION_CLOSE),
            ),
        )
        val restored = AdaptationMatchCache(storage).lookup(fingerprint) as AdaptationCacheLookup.Matched
        assertEquals("GBUM71505902", restored.match.candidate.isrc)
        assertEquals(TrackMatchConfidence.MEDIUM, restored.match.confidence)
        assertEquals(
            listOf(TrackMatchReason.TITLE_EXACT, TrackMatchReason.DURATION_CLOSE),
            restored.match.reasons,
        )
        assertNotNull(restored.match.candidate.sourceId)
    }

    private fun candidate(
        platformId: String,
        sourceId: String,
        name: String,
        artist: String,
        album: String = "",
        durationMs: Long,
        isrc: String = "",
        coverUrl: String? = null,
    ): TrackMetadataCandidate =
        TrackMetadataCandidate(
            platform = MusicPlatform.fromId(platformId) ?: MusicPlatform.Netease,
            sourceId = sourceId,
            name = name,
            artist = artist,
            album = album,
            durationMs = durationMs,
            coverUrl = coverUrl,
            isrc = isrc,
        )
}
