package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.port.ImportFlowArguments
import com.asmusic.expressive.ui.port.ImportFlowIds
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowRequest
import com.asmusic.expressive.ui.port.ImportFlowResult
import com.asmusic.expressive.ui.port.ImportFlowUpdate
import com.asmusic.expressive.ui.port.ImportSaveRequestUi
import com.asmusic.expressive.ui.port.ImportStepStateUi
import com.asmusic.expressive.ui.port.ImportedPlaylistCapabilities
import com.asmusic.expressive.ui.port.ImportedPlaylistMeta
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylistOrigin
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

class PlaylistLinkImportFlowTest {
    private class FakeMetadataSource(
        override val platform: MusicPlatform = MusicPlatform.Netease,
        private val sourceLookup: suspend (String) -> TrackMetadataCandidate? = { null },
        private val isrcLookup: suspend (String) -> TrackMetadataCandidate? = { null },
        private val searchProvider: suspend (String) -> List<TrackMetadataCandidate> = { emptyList() },
    ) : MetadataSource {
        val queries: MutableList<String> = Collections.synchronizedList(mutableListOf())

        override suspend fun search(query: String): List<TrackMetadataCandidate> {
            queries += query
            return searchProvider(query)
        }

        override suspend fun lookupBySourceId(sourceId: String): TrackMetadataCandidate? = sourceLookup(sourceId)

        override suspend fun lookupByIsrc(isrc: String): TrackMetadataCandidate? = isrcLookup(isrc)
    }

    private data class CreatedPlaylistCall(
        val name: String,
        val coverUrl: String?,
        val originId: String,
        val metadata: Map<String, String>,
        val songs: List<Song>,
    )

    private val registry = defaultPlaylistLinkResolverRegistry()
    private val fixedNow = 1_700_000_000_000L
    private val linkText = "分享《测试歌单》 https://music.163.com/playlist?id=123"
    private val linkRequest =
        ImportFlowRequest(
            flowId = ImportFlowIds.PLAYLIST_LINK_IMPORT,
            arguments = mapOf(ImportFlowArguments.INPUT_TEXT to linkText),
        )

    @Test
    fun flowSpecAndInspectRecognizePlatformTitleUnsupportedAndCache() =
        runBlocking {
            var resolveCalls = 0
            val playlist = sourcePlaylist(title = "夜航精选", entries = listOf(entry("晴天", listOf("周杰伦"), 269_000L)))
            val flow =
                flow(
                    resolve = {
                        resolveCalls++
                        PlaylistResolveResult.Success(playlist)
                    },
                )
            val spec = flow.flowSpecFor(linkRequest)
            assertNotNull(spec)
            assertEquals(PlaylistLinkImportFlow.LINK_IMPORT_TITLE, spec!!.title)
            assertEquals("请先粘贴歌单分享链接", spec.input?.emptyInputMessage)
            assertEquals("解析并匹配", spec.input?.submitLabel)
            assertNull(flow.flowSpecFor(ImportFlowRequest(ImportFlowIds.FOLDER_PLAYLIST)))
            assertNull(flow.flowSpecFor(ImportFlowRequest("custom-flow")))

            val missing = flow.inspectInput(linkRequest, "随便一段文字")
            assertFalse(missing.recognized)
            assertEquals("", missing.error)
            assertEquals("未识别链接", missing.displayText)

            val rejected = flow.inspectInput(linkRequest, "http://music.163.com/playlist?id=123")
            assertFalse(rejected.recognized)
            assertTrue(rejected.displayText.contains("仅支持 HTTPS"))

            val unsupported = flow.inspectInput(linkRequest, "https://www.kuwo.cn/playlist_detail/1")
            assertFalse(unsupported.recognized)
            assertEquals("暂不支持该平台链接（酷我音乐）", unsupported.displayText)

            val recognized = flow.inspectInput(linkRequest, linkText)
            assertTrue(recognized.recognized)
            assertEquals("网易云音乐", recognized.platformName)
            assertEquals("夜航精选", recognized.playlistTitle)
            assertEquals("已识别：网易云音乐 · 《夜航精选》", recognized.displayText)
            assertEquals(1, resolveCalls)

            val cached = flow.inspectInput(linkRequest, "https://music.163.com/playlist?id=123")
            assertEquals("已识别：网易云音乐 · 《夜航精选》", cached.displayText)
            assertEquals(1, resolveCalls)

            val otherFlow = flow.inspectInput(ImportFlowRequest(ImportFlowIds.FOLDER_PLAYLIST), linkText)
            assertFalse(otherFlow.recognized)
            assertEquals("未识别链接", otherFlow.displayText)
        }

    @Test
    fun inspectReportsResolveFailureAsInputMessage() =
        runBlocking {
            val flow =
                flow(
                    resolve = { PlaylistResolveResult.Failed(PlaylistResolveFailure.NotFound, "链接已失效或内容不存在") },
                )
            val result = flow.inspectInput(linkRequest, linkText)
            assertFalse(result.recognized)
            assertEquals("链接已失效或内容不存在", result.error)
            assertEquals("链接已失效或内容不存在", result.displayText)

            val throwing =
                flow(
                    resolve = { throw IllegalStateException("boom") },
                )
            val failed = throwing.inspectInput(linkRequest, linkText)
            assertFalse(failed.recognized)
            assertEquals("解析歌单失败，请检查网络后重试", failed.displayText)
        }

    @Test
    fun runReportsProgressClassifiesItemsAndSavesImportedPlaylist() =
        runBlocking {
            val candidates =
                listOf(
                    candidate("1001", "晴天", "周杰伦", "叶惠美", 269_000L, "https://img.example/1001.jpg"),
                    candidate("1002", "稻香", "周杰伦", "魔杰座", 223_000L, "https://img.example/1002.jpg"),
                    candidate("2002", "低信度曲", "某歌手", "", 0L, "https://img.example/2002.jpg"),
                )
            val source =
                FakeMetadataSource { query ->
                    candidates.filter { query.contains(it.name) }
                }
            val playlist =
                sourcePlaylist(
                    title = "测试歌单",
                    coverUrl = "https://img.example/playlist.jpg",
                    entries =
                        listOf(
                            entry("晴天", listOf("周杰伦"), 269_000L, album = "叶惠美"),
                            entry("低信度曲", emptyList(), null),
                            entry("晴天", listOf("周杰伦"), 269_000L, album = "叶惠美"),
                            entry("不存在的歌曲", listOf("未知歌手"), 200_000L),
                            entry("稻香", listOf("周杰伦"), 223_000L, album = "魔杰座"),
                        ),
                )
            var created: CreatedPlaylistCall? = null
            val flow =
                flowWithSource(
                    source = source,
                    playlist = playlist,
                    create =
                        { name, coverUrl, originId, metadata, songs ->
                            created = CreatedPlaylistCall(name, coverUrl, originId, metadata, songs)
                            LocalPlaylist(
                                id = "local-42",
                                name = name,
                                coverUrl = coverUrl,
                                songs = songs,
                                originId = originId,
                                metadata = metadata,
                            )
                        },
                )
            val updates = mutableListOf<ImportFlowUpdate>()
            val outcome = flow.runImportFlow(linkRequest) { updates += it }
            assertEquals(ImportFlowPhaseUi.Completed, outcome.phase)
            assertNull(outcome.inputError)
            val result = checkNotNull(outcome.result)
            assertEquals("token-1", result.token)
            assertEquals("测试歌单", result.suggestedTitle)
            assertEquals(listOf("晴天", "稻香"), result.matched.map { it.title })
            assertEquals(listOf("周杰伦", "周杰伦"), result.matched.map { it.artist })
            assertTrue(
                result.matched
                    .first()
                    .detail
                    .contains("网易云音乐"),
            )
            assertTrue(
                result.matched
                    .first()
                    .detail
                    .contains("高可信") ||
                    result.matched
                        .first()
                        .detail
                        .contains("歌名完全一致"),
            )
            val low = result.lowConfidence.single()
            assertEquals("低信度曲", low.title)
            assertTrue(low.detail.contains("未自动采用"))
            assertTrue(low.detail.contains("候选"))
            assertEquals(listOf("晴天", "不存在的歌曲"), result.unmatched.map { it.title })
            assertTrue(
                result.unmatched
                    .first()
                    .detail
                    .contains("去重"),
            )
            assertTrue(result.note.contains("来源：网易云音乐"))
            assertTrue(result.note.contains("原歌单《测试歌单》"))
            assertTrue(result.note.contains("共 5 首"))

            assertTrue(updates.size >= 4)
            val first = updates.first()
            assertEquals(PlaylistLinkImportFlow.LINK_IMPORT_TITLE, first.title)
            assertEquals(listOf("解析链接", "匹配歌曲", "完成"), first.steps.map { it.label })
            assertEquals(
                listOf(ImportStepStateUi.Active, ImportStepStateUi.Pending, ImportStepStateUi.Pending),
                first.steps.map { it.state },
            )
            assertTrue(
                updates.any { update ->
                    update.steps[0].state == ImportStepStateUi.Done &&
                        update.steps[1].state == ImportStepStateUi.Active &&
                        update.total == 5 &&
                        update.detail.contains("正在匹配")
                },
            )
            assertTrue(
                updates.any { update ->
                    update.done in 1 until 5 && update.total == 5 && update.steps[1].state == ImportStepStateUi.Active
                },
            )
            val last = updates.last()
            assertTrue(last.steps.all { it.state == ImportStepStateUi.Done })
            assertEquals(5, last.done)
            assertEquals(5, last.total)
            assertEquals("已匹配 2 / 5 首", last.steps[1].detail)
            assertTrue(last.detail.contains("匹配完成：已匹配 2 首，低信度跳过 1 首，未匹配 2 首"))

            val saved =
                flow.saveImportResult(
                    ImportSaveRequestUi(
                        flowId = ImportFlowIds.PLAYLIST_LINK_IMPORT,
                        arguments = linkRequest.arguments,
                        resultToken = result.token,
                        playlistTitle = "  我的导入歌单  ",
                    ),
                )
            assertEquals(ImportFlowPhaseUi.Completed, saved.phase)
            assertEquals("已创建本地歌单《我的导入歌单》，共 2 首歌曲", saved.message)
            assertEquals("完成", saved.actionLabel)
            assertEquals("local-42", saved.playlistId)

            val call = checkNotNull(created)
            assertEquals("我的导入歌单", call.name)
            assertEquals("https://img.example/playlist.jpg", call.coverUrl)
            assertEquals(LocalPlaylistOrigin.IMPORTED, call.originId)
            assertEquals(listOf("wy:1001", "wy:1002"), call.songs.map { it.platformKey })
            assertEquals(listOf("晴天", "稻香"), call.songs.map { it.name })
            val metadata = call.metadata
            assertEquals("https://music.163.com/playlist?id=123", metadata[ImportedPlaylistMeta.KEY_SOURCE_URL])
            assertEquals("wy", metadata[ImportedPlaylistMeta.KEY_SOURCE_PLATFORM])
            assertEquals("123", metadata[ImportedPlaylistMeta.KEY_SOURCE_PLAYLIST_ID])
            assertEquals("测试歌单", metadata[ImportedPlaylistMeta.KEY_SOURCE_PLAYLIST_TITLE])
            assertEquals(fixedNow.toString(), metadata[ImportedPlaylistMeta.KEY_IMPORTED_AT])
            assertEquals("2", metadata[ImportedPlaylistMeta.KEY_MATCHED_COUNT])
            assertEquals("1", metadata[ImportedPlaylistMeta.KEY_LOW_CONFIDENCE_COUNT])
            assertEquals("2", metadata[ImportedPlaylistMeta.KEY_UNMATCHED_COUNT])
            val summary = metadata[ImportedPlaylistMeta.KEY_UNMATCHED_SUMMARY].orEmpty()
            assertTrue(summary.contains("低信度跳过 1 首，未匹配 2 首："))
            assertTrue(summary.contains("低信度曲"))
            assertTrue(summary.contains("不存在的歌曲"))
            assertFalse(metadata.containsKey(ImportedPlaylistMeta.KEY_TRUNCATED))

            val duplicateSave =
                flow.saveImportResult(
                    ImportSaveRequestUi(
                        flowId = ImportFlowIds.PLAYLIST_LINK_IMPORT,
                        arguments = linkRequest.arguments,
                        resultToken = result.token,
                        playlistTitle = "再次保存",
                    ),
                )
            assertEquals(ImportFlowPhaseUi.Failed, duplicateSave.phase)
            assertEquals("导入结果已失效，请重新匹配后再保存", duplicateSave.message)
        }

    @Test
    fun neteaseSourceLooksUpSourceIdThroughDetailProviderWithoutSearching() =
        runBlocking {
            var searchCalls = 0
            var detailCalls = 0
            val source =
                NeteaseMetadataSource(
                    searchProvider = {
                        searchCalls++
                        error("源 ID 直连命中后不应继续搜索")
                    },
                    detailProvider = { sourceId ->
                        detailCalls++
                        if (sourceId == "2163210456") {
                            Song(
                                id = 2163210456L,
                                name = "两难",
                                artist = "加木",
                                album = "两难",
                                durationMs = 170_000L,
                                coverUrl = "https://img.example/2163210456.jpg",
                                platform = MusicPlatform.Netease,
                                sourceId = "2163210456",
                            )
                        } else {
                            null
                        }
                    },
                )
            val candidate = source.lookupBySourceId("2163210456")
            assertNotNull(candidate)
            assertEquals(MusicPlatform.Netease, candidate!!.platform)
            assertEquals("2163210456", candidate.sourceId)
            assertEquals("两难", candidate.name)
            assertNull(source.lookupBySourceId("missing"))
            assertNull(source.lookupBySourceId("  "))
            assertEquals(0, searchCalls)
            assertEquals(2, detailCalls)
        }

    @Test
    fun inspectSuccessIsReusedByImmediateRun() =
        runBlocking {
            var resolveCalls = 0
            val playlist = sourcePlaylist(entries = listOf(entry("晴天", listOf("周杰伦"), 269_000L)))
            val source =
                FakeMetadataSource { query ->
                    if (query.contains("晴天")) {
                        listOf(candidate("1001", "晴天", "周杰伦", "", 269_000L))
                    } else {
                        emptyList()
                    }
                }
            val flow =
                flowWithSource(
                    source = source,
                    playlist = playlist,
                    resolve = {
                        resolveCalls++
                        PlaylistResolveResult.Success(playlist)
                    },
                )
            val inspected = flow.inspectInput(linkRequest, linkText)
            assertTrue(inspected.recognized)
            assertEquals("测试歌单", inspected.playlistTitle)
            assertEquals(1, resolveCalls)
            val outcome = flow.runImportFlow(linkRequest) {}
            assertEquals(ImportFlowPhaseUi.Completed, outcome.phase)
            assertEquals(1, resolveCalls)
            assertEquals(
                "晴天",
                outcome.result
                    ?.matched
                    ?.single()
                    ?.title,
            )
        }

    @Test
    fun runUsesFirstMatchedTitleWhenPlaylistTitleBlankAndMarksTruncated() =
        runBlocking {
            val playlist =
                sourcePlaylist(
                    title = "   ",
                    coverUrl = null,
                    truncated = true,
                    entries = listOf(entry("晴天", listOf("周杰伦"), 269_000L)),
                )
            val source =
                FakeMetadataSource { query ->
                    if (query.contains("晴天")) listOf(candidate("1001", "晴天", "周杰伦", "", 269_000L)) else emptyList()
                }
            var created: CreatedPlaylistCall? = null
            val flow =
                flowWithSource(
                    source = source,
                    playlist = playlist,
                    create =
                        { name, coverUrl, originId, metadata, songs ->
                            created = CreatedPlaylistCall(name, coverUrl, originId, metadata, songs)
                            LocalPlaylist(id = "local-7", name = name, songs = songs, originId = originId, metadata = metadata)
                        },
                )
            val outcome = flow.runImportFlow(linkRequest) {}
            val result = checkNotNull(outcome.result)
            assertEquals("晴天", result.suggestedTitle)
            assertTrue(result.note.contains("仅读取首批 1 首"))
            val saved =
                flow.saveImportResult(
                    ImportSaveRequestUi(
                        flowId = ImportFlowIds.PLAYLIST_LINK_IMPORT,
                        arguments = linkRequest.arguments,
                        resultToken = result.token,
                        playlistTitle = result.suggestedTitle,
                    ),
                )
            assertEquals(ImportFlowPhaseUi.Completed, saved.phase)
            val call = checkNotNull(created)
            assertNull(call.coverUrl)
            val metadata = call.metadata
            assertEquals("晴天", metadata[ImportedPlaylistMeta.KEY_SOURCE_PLAYLIST_TITLE])
            assertEquals("true", metadata[ImportedPlaylistMeta.KEY_TRUNCATED])
        }

    @Test
    fun directSourceIdMatchSavesOriginalPlatformSong() =
        runBlocking {
            val directCandidate =
                candidate(
                    sourceId = "2163210456",
                    name = "两难",
                    artist = "加木",
                    album = "两难",
                    durationMs = 170_000L,
                    coverUrl = "https://img.example/2163210456.jpg",
                )
            val source =
                FakeMetadataSource(
                    searchProvider = { error("源 ID 直连命中后不应继续搜索") },
                    sourceLookup = { sourceId -> directCandidate.takeIf { sourceId == "2163210456" } },
                )
            val playlist =
                sourcePlaylist(
                    entries =
                        listOf(
                            entry(
                                title = "两难",
                                artists = listOf("加木"),
                                durationMs = 170_000L,
                                album = "两难",
                                platformTrackId = "2163210456",
                            ),
                        ),
                )
            var created: CreatedPlaylistCall? = null
            val flow =
                flowWithSource(
                    source = source,
                    playlist = playlist,
                    create =
                        { name, coverUrl, originId, metadata, songs ->
                            created = CreatedPlaylistCall(name, coverUrl, originId, metadata, songs)
                            LocalPlaylist(id = "local-8", name = name, songs = songs, originId = originId, metadata = metadata)
                        },
                )
            val outcome = flow.runImportFlow(linkRequest) {}
            val result = checkNotNull(outcome.result)
            assertEquals("两难", result.matched.single().title)
            assertTrue(
                result.matched
                    .single()
                    .detail
                    .contains("原平台曲目 ID 一致"),
            )
            flow.saveImportResult(
                ImportSaveRequestUi(
                    flowId = ImportFlowIds.PLAYLIST_LINK_IMPORT,
                    arguments = linkRequest.arguments,
                    resultToken = result.token,
                    playlistTitle = "直连导入",
                ),
            )
            val savedSong = checkNotNull(created).songs.single()
            assertEquals(MusicPlatform.Netease, savedSong.platform)
            assertEquals("2163210456", savedSong.sourceId)
            assertEquals(2163210456L, savedSong.id)
            assertEquals("https://img.example/2163210456.jpg", savedSong.coverUrl)
            assertEquals(170_000L, savedSong.durationMs)
        }

    @Test
    fun crossPlatformSourceSavesMatchedPlatformSong() =
        runBlocking {
            val source =
                FakeMetadataSource { query ->
                    if (query.contains("Hey Jude")) {
                        listOf(
                            candidate(
                                sourceId = "186016",
                                name = "Hey Jude",
                                artist = "The Beatles",
                                album = "1",
                                durationMs = 429_000L,
                            ),
                        )
                    } else {
                        emptyList()
                    }
                }
            val playlist =
                sourcePlaylist(
                    platform = "deezer",
                    platformName = "Deezer",
                    playlistId = "908",
                    title = "English Picks",
                    sourceUrl = "https://www.deezer.com/playlist/908",
                    entries =
                        listOf(
                            entry(
                                title = "Hey Jude",
                                artists = listOf("The Beatles"),
                                durationMs = 429_000L,
                                album = "1",
                                platformTrackId = "3135556",
                            ),
                        ),
                )
            var created: CreatedPlaylistCall? = null
            val flow =
                flowWithSource(
                    source = source,
                    playlist = playlist,
                    create =
                        { name, coverUrl, originId, metadata, songs ->
                            created = CreatedPlaylistCall(name, coverUrl, originId, metadata, songs)
                            LocalPlaylist(id = "local-9", name = name, songs = songs, originId = originId, metadata = metadata)
                        },
                )
            val deezerRequest =
                ImportFlowRequest(
                    flowId = ImportFlowIds.PLAYLIST_LINK_IMPORT,
                    arguments = mapOf(ImportFlowArguments.INPUT_TEXT to "https://www.deezer.com/playlist/908"),
                )
            val outcome = flow.runImportFlow(deezerRequest) {}
            val result = checkNotNull(outcome.result)
            assertEquals("English Picks", result.suggestedTitle)
            assertTrue(result.note.contains("来源：Deezer"))
            flow.saveImportResult(
                ImportSaveRequestUi(
                    flowId = ImportFlowIds.PLAYLIST_LINK_IMPORT,
                    arguments = deezerRequest.arguments,
                    resultToken = result.token,
                    playlistTitle = "English Picks",
                ),
            )
            val call = checkNotNull(created)
            assertEquals(MusicPlatform.Netease, call.songs.single().platform)
            assertEquals("186016", call.songs.single().sourceId)
            assertEquals("deezer", call.metadata[ImportedPlaylistMeta.KEY_SOURCE_PLATFORM])
            assertEquals("https://www.deezer.com/playlist/908", call.metadata[ImportedPlaylistMeta.KEY_SOURCE_URL])
        }

    @Test
    fun runReturnsInputErrorForLinkFailuresAndEmptyPlaylist() =
        runBlocking {
            val playlist = sourcePlaylist(entries = listOf(entry("晴天", listOf("周杰伦"), 269_000L)))
            val unsupported =
                flow(
                    resolve = { registry.resolve(it, PlaylistHttpTransport { error("不应发起网络请求") }) },
                )
            val unsupportedUpdates = mutableListOf<ImportFlowUpdate>()
            val unsupportedOutcome =
                unsupported.runImportFlow(
                    ImportFlowRequest(
                        flowId = ImportFlowIds.PLAYLIST_LINK_IMPORT,
                        arguments = mapOf(ImportFlowArguments.INPUT_TEXT to "https://www.kuwo.cn/playlist_detail/1"),
                    ),
                ) { unsupportedUpdates += it }
            assertEquals(ImportFlowPhaseUi.Failed, unsupportedOutcome.phase)
            assertNull(unsupportedOutcome.result)
            assertEquals("暂不支持该平台链接（酷我音乐）", unsupportedOutcome.inputError)
            assertTrue(unsupportedUpdates.isNotEmpty())

            val expired =
                flow(resolve = { PlaylistResolveResult.Failed(PlaylistResolveFailure.NotFound, "链接已失效或内容不存在") })
            val expiredOutcome = expired.runImportFlow(linkRequest) {}
            assertEquals("链接已失效或内容不存在", expiredOutcome.inputError)
            assertEquals("链接已失效或内容不存在", expiredOutcome.message)
            assertNull(expiredOutcome.result)

            val empty =
                flow(resolve = { PlaylistResolveResult.Success(playlist.copy(entries = emptyList())) })
            val emptyOutcome = empty.runImportFlow(linkRequest) {}
            assertEquals("这个歌单里没有可导入的歌曲", emptyOutcome.inputError)
            assertNull(emptyOutcome.result)

            var resolveCalls = 0
            val blank =
                flow(
                    resolve = {
                        resolveCalls++
                        PlaylistResolveResult.Success(playlist)
                    },
                )
            val blankOutcome =
                blank.runImportFlow(
                    ImportFlowRequest(
                        flowId = ImportFlowIds.PLAYLIST_LINK_IMPORT,
                        arguments = mapOf(ImportFlowArguments.INPUT_TEXT to "   "),
                    ),
                ) {}
            assertEquals("请先粘贴歌单分享链接", blankOutcome.inputError)
            assertEquals(0, resolveCalls)

            val throwing = flow(resolve = { throw IllegalStateException("boom") })
            val throwingOutcome = throwing.runImportFlow(linkRequest) {}
            assertEquals("解析歌单失败，请检查网络后重试", throwingOutcome.inputError)
            assertNull(throwingOutcome.result)
        }

    @Test
    fun cancellationPropagatesFromResolveAndDoesNotBecomeInputError() =
        runBlocking {
            val flow = flow(resolve = { throw CancellationException("cancelled by user") })
            val thrown =
                runCatching {
                    flow.runImportFlow(linkRequest) {}
                }.exceptionOrNull()
            assertTrue(thrown is CancellationException)
        }

    @Test
    fun zeroMatchesYieldEmptyResultAndCannotBeSaved() =
        runBlocking {
            var createCalls = 0
            val source = FakeMetadataSource { emptyList() }
            val playlist = sourcePlaylist(entries = listOf(entry("不存在的歌曲", listOf("未知歌手"), 200_000L)))
            val flow =
                flowWithSource(
                    source = source,
                    playlist = playlist,
                    create =
                        { name, coverUrl, originId, metadata, songs ->
                            createCalls++
                            LocalPlaylist(id = "never", name = name, songs = songs, originId = originId, metadata = metadata)
                        },
                )
            val outcome = flow.runImportFlow(linkRequest) {}
            assertEquals(ImportFlowPhaseUi.Empty, outcome.phase)
            assertEquals("没有匹配到可播放的歌曲，未创建歌单", outcome.message)
            val result = checkNotNull(outcome.result)
            assertTrue(result.matched.isEmpty())
            assertEquals(1, result.unmatched.size)
            assertTrue(result.lowConfidence.isEmpty())
            val saved =
                flow.saveImportResult(
                    ImportSaveRequestUi(
                        flowId = ImportFlowIds.PLAYLIST_LINK_IMPORT,
                        arguments = linkRequest.arguments,
                        resultToken = result.token,
                        playlistTitle = "空歌单",
                    ),
                )
            assertEquals(ImportFlowPhaseUi.Failed, saved.phase)
            assertEquals("没有匹配到可播放的歌曲，无法创建空歌单", saved.message)
            assertEquals(0, createCalls)
        }

    @Test
    fun saveValidatesRequestKeepsPendingForRetryAndPersistsMetadata() =
        runBlocking {
            val playlist = sourcePlaylist(entries = listOf(entry("晴天", listOf("周杰伦"), 269_000L)))
            val source =
                FakeMetadataSource { query ->
                    if (query.contains("晴天")) listOf(candidate("1001", "晴天", "周杰伦", "", 269_000L)) else emptyList()
                }
            var createCalls = 0
            var shouldFail = true
            var lastCall: CreatedPlaylistCall? = null
            val flow =
                flowWithSource(
                    source = source,
                    playlist = playlist,
                    create =
                        { name, coverUrl, originId, metadata, songs ->
                            createCalls++
                            lastCall = CreatedPlaylistCall(name, coverUrl, originId, metadata, songs)
                            if (shouldFail) {
                                null
                            } else {
                                LocalPlaylist(id = "local-10", name = name, songs = songs, originId = originId, metadata = metadata)
                            }
                        },
                )
            val result = checkNotNull(flow.runImportFlow(linkRequest) {}.result)

            val blankTitle =
                flow.saveImportResult(
                    ImportSaveRequestUi(ImportFlowIds.PLAYLIST_LINK_IMPORT, linkRequest.arguments, result.token, "   "),
                )
            assertEquals("歌单名称不能为空", blankTitle.message)
            val wrongToken =
                flow.saveImportResult(
                    ImportSaveRequestUi(ImportFlowIds.PLAYLIST_LINK_IMPORT, linkRequest.arguments, "wrong", "标题"),
                )
            assertEquals("导入结果已失效，请重新匹配后再保存", wrongToken.message)
            val otherFlow =
                flow.saveImportResult(
                    ImportSaveRequestUi(ImportFlowIds.FOLDER_PLAYLIST, emptyMap(), result.token, "标题"),
                )
            assertEquals("当前版本不支持保存导入结果", otherFlow.message)
            assertEquals(0, createCalls)

            val firstAttempt =
                flow.saveImportResult(
                    ImportSaveRequestUi(ImportFlowIds.PLAYLIST_LINK_IMPORT, linkRequest.arguments, result.token, "导入歌单"),
                )
            assertEquals(ImportFlowPhaseUi.Failed, firstAttempt.phase)
            assertEquals("创建歌单失败，请稍后重试", firstAttempt.message)
            assertEquals(1, createCalls)

            shouldFail = false
            val retried =
                flow.saveImportResult(
                    ImportSaveRequestUi(ImportFlowIds.PLAYLIST_LINK_IMPORT, linkRequest.arguments, result.token, "导入歌单"),
                )
            assertEquals(ImportFlowPhaseUi.Completed, retried.phase)
            assertEquals("local-10", retried.playlistId)
            assertEquals(2, createCalls)
            assertEquals("导入歌单", checkNotNull(lastCall).name)
            assertEquals("晴天", checkNotNull(lastCall).songs.single().name)
        }

    @Test
    fun rematchSpecHasNoInputAndSavedMetadataKeepsPendingEntries() =
        runBlocking {
            val source =
                FakeMetadataSource { query ->
                    if (query.contains("晴天")) listOf(candidate("1001", "晴天", "周杰伦", "", 269_000L)) else emptyList()
                }
            val playlist =
                sourcePlaylist(
                    entries =
                        listOf(
                            entry("晴天", listOf("周杰伦"), 269_000L),
                            entry("稻香", listOf("周杰伦"), 223_000L),
                            entry("缺失歌曲", listOf("未知"), null, album = "旧专辑", isrc = "ISRC-9", platformTrackId = "900"),
                        ),
                )
            var capturedMetadata: Map<String, String>? = null
            val flow =
                flowWithSource(
                    source = source,
                    playlist = playlist,
                    create = { name, coverUrl, originId, metadata, songs ->
                        capturedMetadata = metadata
                        LocalPlaylist(
                            id = "local-9",
                            name = name,
                            coverUrl = coverUrl,
                            songs = songs,
                            originId = originId,
                            metadata = metadata,
                        )
                    },
                )
            val rematchRequest = ImportFlowRequest(ImportFlowIds.PLAYLIST_LINK_REMATCH)
            val spec = checkNotNull(flow.flowSpecFor(rematchRequest))
            assertEquals(PlaylistLinkImportFlow.REMATCH_TITLE, spec.title)
            assertNull(spec.input)
            assertNull(flow.flowSpecFor(ImportFlowRequest(ImportFlowIds.FOLDER_PLAYLIST)))
            assertEquals("未识别链接", flow.inspectInput(rematchRequest, linkText).displayText)

            val outcome = flow.runImportFlow(linkRequest) {}
            assertEquals(ImportFlowPhaseUi.Completed, outcome.phase)
            val save =
                flow.saveImportResult(
                    ImportSaveRequestUi(ImportFlowIds.PLAYLIST_LINK_IMPORT, linkRequest.arguments, "token-1", "测试歌单"),
                )
            assertEquals(ImportFlowPhaseUi.Completed, save.phase)
            val created = checkNotNull(capturedMetadata)
            assertEquals("测试歌单", created[ImportedPlaylistMeta.KEY_SOURCE_PLAYLIST_TITLE])
            assertEquals("网易云音乐", created[ImportedPlaylistMeta.KEY_SOURCE_PLATFORM_NAME])
            val decoded = ImportedPlaylistPendingEntries.decode(created[ImportedPlaylistMeta.KEY_PENDING_ENTRIES])
            assertEquals(listOf("稻香", "缺失歌曲"), decoded.map { it.title })
            assertEquals("ISRC-9", decoded[1].isrc)
            assertEquals("900", decoded[1].platformTrackId)
            assertEquals("旧专辑", decoded[1].album)
            assertEquals("wy", created[ImportedPlaylistMeta.KEY_SOURCE_PLATFORM])
        }

    @Test
    fun rematchAppendsNewMatchesKeepsOrderAndClearsCapabilityWhenAllMatched() =
        runBlocking {
            val initialSource =
                FakeMetadataSource { query ->
                    if (query.contains("晴天")) listOf(candidate("1001", "晴天", "周杰伦", "", 269_000L)) else emptyList()
                }
            val initialPlaylist =
                sourcePlaylist(
                    entries =
                        listOf(
                            entry("晴天", listOf("周杰伦"), 269_000L, platformTrackId = "1001"),
                            entry("稻香", listOf("周杰伦"), 223_000L),
                            entry("不存在的歌曲", listOf("未知歌手"), 200_000L),
                        ),
                )
            var stored: LocalPlaylist? = null
            val initialFlow =
                flowWithSource(
                    source = initialSource,
                    playlist = initialPlaylist,
                    create = { name, coverUrl, originId, metadata, songs ->
                        LocalPlaylist(
                            id = "local-77",
                            name = name,
                            coverUrl = coverUrl,
                            songs = songs,
                            originId = originId,
                            metadata = metadata,
                        ).also { stored = it }
                    },
                )
            val initialOutcome = initialFlow.runImportFlow(linkRequest) {}
            assertEquals(ImportFlowPhaseUi.Completed, initialOutcome.phase)
            initialFlow.saveImportResult(
                ImportSaveRequestUi(ImportFlowIds.PLAYLIST_LINK_IMPORT, linkRequest.arguments, "token-1", "测试歌单"),
            )
            val imported = checkNotNull(stored)
            assertTrue(ImportedPlaylistCapabilities.fromMetadata(imported.metadata).isNotEmpty())
            assertEquals("1", imported.metadata[ImportedPlaylistMeta.KEY_MATCHED_COUNT])

            val secondSource =
                FakeMetadataSource { query ->
                    when {
                        query.contains("稻香") -> listOf(candidate("1002", "稻香", "周杰伦", "魔杰座", 223_000L))
                        query.contains("不存在的歌曲") -> emptyList()
                        else -> emptyList()
                    }
                }
            var replaceCall: Triple<String, List<Song>, Map<String, String>>? = null
            var loadCalls = 0
            val rematchFlow =
                flowWithSource(
                    source = secondSource,
                    playlist = initialPlaylist,
                    load = {
                        loadCalls++
                        stored
                    },
                    replace = { id, songs, metadata ->
                        replaceCall = Triple(id, songs, metadata)
                        stored = stored?.copy(songs = songs, metadata = metadata)
                        true
                    },
                )
            val updates = mutableListOf<ImportFlowUpdate>()
            val rematchRequest =
                ImportFlowRequest(ImportFlowIds.PLAYLIST_LINK_REMATCH, mapOf(ImportFlowArguments.PLAYLIST_ID to "local-77"))
            val rematchOutcome = rematchFlow.runImportFlow(rematchRequest) { updates += it }
            assertEquals(ImportFlowPhaseUi.Completed, rematchOutcome.phase)
            assertEquals("已新增 1 首歌曲，仍有 1 首未匹配", rematchOutcome.message)
            assertEquals("local-77", rematchOutcome.playlistId)
            assertEquals(1, loadCalls)
            val firstUpdate = updates.first()
            assertEquals(PlaylistLinkImportFlow.REMATCH_TITLE, firstUpdate.title)
            assertEquals(listOf("读取歌单", "匹配歌曲", "写入歌单"), firstUpdate.steps.map { it.label })
            assertTrue(updates.last().steps.all { it.state == ImportStepStateUi.Done })
            assertEquals("待重新匹配 2 首", updates.last().steps[0].detail)
            assertEquals("已匹配 1 / 2 首", updates.last().steps[1].detail)
            assertEquals("新增 1 首，歌单共 2 首", updates.last().steps[2].detail)
            val call = checkNotNull(replaceCall)
            assertEquals("local-77", call.first)
            assertEquals(listOf("晴天", "稻香"), call.second.map { it.name })
            assertEquals(listOf("wy:1001", "wy:1002"), call.second.map { it.platformKey })
            val metadata = call.third
            assertEquals(imported.metadata[ImportedPlaylistMeta.KEY_IMPORTED_AT], metadata[ImportedPlaylistMeta.KEY_IMPORTED_AT])
            assertEquals(fixedNow.toString(), metadata[ImportedPlaylistMeta.KEY_LAST_REMATCH_AT])
            assertEquals("2", metadata[ImportedPlaylistMeta.KEY_MATCHED_COUNT])
            assertEquals("0", metadata[ImportedPlaylistMeta.KEY_LOW_CONFIDENCE_COUNT])
            assertEquals("1", metadata[ImportedPlaylistMeta.KEY_UNMATCHED_COUNT])
            assertEquals("https://music.163.com/playlist?id=123", metadata[ImportedPlaylistMeta.KEY_SOURCE_URL])
            assertEquals(
                listOf("不存在的歌曲"),
                ImportedPlaylistPendingEntries.decode(metadata[ImportedPlaylistMeta.KEY_PENDING_ENTRIES]).map { it.title },
            )
            assertTrue(metadata[ImportedPlaylistMeta.KEY_UNMATCHED_SUMMARY].orEmpty().contains("不存在的歌曲"))
            assertTrue(ImportedPlaylistCapabilities.fromMetadata(metadata).isNotEmpty())

            val thirdSource =
                FakeMetadataSource { query ->
                    if (query.contains("不存在的歌曲")) {
                        listOf(candidate("1003", "不存在的歌曲", "未知歌手", "", 200_000L))
                    } else {
                        emptyList()
                    }
                }
            var finalSongs: List<Song> = emptyList()
            var finalMetadata: Map<String, String> = emptyMap()
            val finalFlow =
                flowWithSource(
                    source = thirdSource,
                    playlist = initialPlaylist,
                    load = { stored },
                    replace = { _, songs, newMetadata ->
                        finalSongs = songs
                        finalMetadata = newMetadata
                        true
                    },
                )
            val finalOutcome = finalFlow.runImportFlow(rematchRequest) {}
            assertEquals(ImportFlowPhaseUi.Completed, finalOutcome.phase)
            assertEquals("已新增 1 首歌曲，所有曲目均已匹配", finalOutcome.message)
            assertEquals(listOf("晴天", "稻香", "不存在的歌曲"), finalSongs.map { it.name })
            assertEquals("3", finalMetadata[ImportedPlaylistMeta.KEY_MATCHED_COUNT])
            assertEquals("0", finalMetadata[ImportedPlaylistMeta.KEY_UNMATCHED_COUNT])
            assertEquals("无未匹配歌曲", finalMetadata[ImportedPlaylistMeta.KEY_UNMATCHED_SUMMARY])
            assertFalse(finalMetadata.containsKey(ImportedPlaylistMeta.KEY_PENDING_ENTRIES))
            assertTrue(ImportedPlaylistCapabilities.fromMetadata(finalMetadata).isEmpty())
        }

    @Test
    fun rematchDeduplicatesExistingSongsAndReportsMissingPlaylistOrSaveFailure() =
        runBlocking {
            val entries = listOf(entry("晴天", listOf("周杰伦"), 269_000L))
            val existing =
                LocalPlaylist(
                    id = "local-5",
                    name = "导入歌单",
                    songs = listOf(candidate("1001", "晴天", "周杰伦", "", 269_000L).toSong()),
                    originId = LocalPlaylistOrigin.IMPORTED,
                    metadata =
                        mapOf(
                            ImportedPlaylistMeta.KEY_SOURCE_PLATFORM to "wy",
                            ImportedPlaylistMeta.KEY_PENDING_ENTRIES to ImportedPlaylistPendingEntries.encode(entries),
                        ),
                )
            val source =
                FakeMetadataSource { query ->
                    if (query.contains("晴天")) listOf(candidate("1001", "晴天", "周杰伦", "", 269_000L)) else emptyList()
                }
            var failReplace = true
            var replacedSongs: List<Song>? = null
            var replacedMetadata: Map<String, String>? = null
            val flow =
                flowWithSource(
                    source = source,
                    playlist = sourcePlaylist(entries = entries),
                    load = { id -> if (id == "local-5") existing else null },
                    replace = { _, songs, metadata ->
                        if (failReplace) {
                            false
                        } else {
                            replacedSongs = songs
                            replacedMetadata = metadata
                            true
                        }
                    },
                )
            val failed =
                flow.runImportFlow(
                    ImportFlowRequest(
                        ImportFlowIds.PLAYLIST_LINK_REMATCH,
                        mapOf(ImportFlowArguments.PLAYLIST_ID to "local-5"),
                    ),
                ) {}
            assertEquals(ImportFlowPhaseUi.Failed, failed.phase)
            assertEquals("更新歌单失败，请稍后重试", failed.message)
            assertEquals("重试", failed.actionLabel)

            failReplace = false
            val retried =
                flow.runImportFlow(
                    ImportFlowRequest(
                        ImportFlowIds.PLAYLIST_LINK_REMATCH,
                        mapOf(ImportFlowArguments.PLAYLIST_ID to "local-5"),
                    ),
                ) {}
            assertEquals(ImportFlowPhaseUi.Completed, retried.phase)
            assertEquals("没有新的可匹配歌曲", retried.message)
            assertEquals(listOf("wy:1001"), replacedSongs?.map { it.platformKey })
            assertFalse(checkNotNull(replacedMetadata).containsKey(ImportedPlaylistMeta.KEY_PENDING_ENTRIES))

            val missingId = flow.runImportFlow(ImportFlowRequest(ImportFlowIds.PLAYLIST_LINK_REMATCH)) {}
            assertEquals(ImportFlowPhaseUi.Failed, missingId.phase)
            assertEquals("缺少歌单信息，无法重新匹配", missingId.message)
            val missingPlaylist =
                flow.runImportFlow(
                    ImportFlowRequest(ImportFlowIds.PLAYLIST_LINK_REMATCH, mapOf(ImportFlowArguments.PLAYLIST_ID to "nope")),
                ) {}
            assertEquals(ImportFlowPhaseUi.Failed, missingPlaylist.phase)
            assertEquals("歌单不存在或已删除", missingPlaylist.message)

            val noPending =
                flowWithSource(
                    source = source,
                    playlist = sourcePlaylist(entries = entries),
                    load = { existing.copy(metadata = mapOf(ImportedPlaylistMeta.KEY_SOURCE_PLATFORM to "wy")) },
                ).runImportFlow(
                    ImportFlowRequest(ImportFlowIds.PLAYLIST_LINK_REMATCH, mapOf(ImportFlowArguments.PLAYLIST_ID to "local-5")),
                ) {}
            assertEquals(ImportFlowPhaseUi.Completed, noPending.phase)
            assertEquals("没有需要重新匹配的歌曲", noPending.message)
            assertEquals("完成", noPending.actionLabel)
        }

    @Test
    fun pendingEntriesCodecToleratesMalformedJson() {
        assertTrue(ImportedPlaylistPendingEntries.decode(null).isEmpty())
        assertTrue(ImportedPlaylistPendingEntries.decode("not json").isEmpty())
        assertTrue(ImportedPlaylistPendingEntries.decode("[{\"title\":\"  \"}]").isEmpty())
        assertEquals("", ImportedPlaylistPendingEntries.encode(emptyList()))
    }

    private fun flow(
        resolve: suspend (String) -> PlaylistResolveResult,
        create: LinkPlaylistCreator = defaultCreate(),
        identify: (String) -> PlaylistLinkIdentity = registry::identify,
    ): PlaylistLinkImportFlow =
        PlaylistLinkImportFlow(
            identify = identify,
            resolve = resolve,
            matcher = PlaylistTrackBatchMatcher(TrackMetadataMatcher(MetadataSourceRegistry(emptyList())), maxConcurrency = 1),
            createPlaylist = create,
            now = { fixedNow },
            newToken = { "token-1" },
        )

    private fun flowWithSource(
        source: FakeMetadataSource,
        playlist: SourcePlaylist,
        create: LinkPlaylistCreator = defaultCreate(),
        resolve: suspend (String) -> PlaylistResolveResult = { PlaylistResolveResult.Success(playlist) },
        identify: (String) -> PlaylistLinkIdentity = registry::identify,
        load: LinkPlaylistLoader = { null },
        replace: LinkPlaylistReplacer = { _, _, _ -> false },
    ): PlaylistLinkImportFlow =
        PlaylistLinkImportFlow(
            identify = identify,
            resolve = resolve,
            matcher =
                PlaylistTrackBatchMatcher(
                    TrackMetadataMatcher(MetadataSourceRegistry(listOf(source))),
                    maxConcurrency = 1,
                ),
            createPlaylist = create,
            loadPlaylist = load,
            replacePlaylist = replace,
            now = { fixedNow },
            newToken = { "token-1" },
        )

    private fun defaultCreate(): LinkPlaylistCreator =
        { name, coverUrl, originId, metadata, songs ->
            LocalPlaylist(
                id = "local-default",
                name = name,
                coverUrl = coverUrl,
                songs = songs,
                originId = originId,
                metadata = metadata,
            )
        }

    private fun sourcePlaylist(
        title: String = "测试歌单",
        coverUrl: String? = "https://img.example/playlist.jpg",
        entries: List<SourcePlaylistEntry>,
        platform: String = "wy",
        platformName: String = "网易云音乐",
        playlistId: String = "123",
        truncated: Boolean = false,
        sourceUrl: String = "https://music.163.com/playlist?id=123",
    ): SourcePlaylist =
        SourcePlaylist(
            platform = platform,
            platformName = platformName,
            playlistId = playlistId,
            title = title,
            coverUrl = coverUrl,
            entries = entries,
            truncated = truncated,
            sourceUrl = sourceUrl,
        )

    private fun entry(
        title: String,
        artists: List<String>,
        durationMs: Long?,
        album: String? = null,
        isrc: String? = null,
        platformTrackId: String? = null,
    ): SourcePlaylistEntry =
        SourcePlaylistEntry(
            title = title,
            artists = artists,
            album = album,
            durationMs = durationMs,
            isrc = isrc,
            platformTrackId = platformTrackId,
        )

    private fun candidate(
        sourceId: String,
        name: String,
        artist: String,
        album: String = "",
        durationMs: Long,
        coverUrl: String? = null,
    ): TrackMetadataCandidate =
        TrackMetadataCandidate(
            platform = MusicPlatform.Netease,
            sourceId = sourceId,
            name = name,
            artist = artist,
            album = album,
            durationMs = durationMs,
            coverUrl = coverUrl,
        )
}
