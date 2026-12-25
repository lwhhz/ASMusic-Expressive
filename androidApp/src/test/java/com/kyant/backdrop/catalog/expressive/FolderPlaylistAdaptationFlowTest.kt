package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.asmusic.expressive.ui.port.ImportFlowArguments
import com.asmusic.expressive.ui.port.ImportFlowIds
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowRequest
import com.asmusic.expressive.ui.port.ImportFlowUpdate
import com.asmusic.expressive.ui.port.ImportStepStateUi
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderPlaylistAdaptationFlowTest {
    private val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FAlbums"
    private val uriA = "$treeUri/document/a.mp3"
    private val uriB = "$treeUri/document/b.mp3"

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

    private fun managedSong(
        uri: String,
        name: String,
    ): Song =
        Song(
            id = uri.hashCode().toLong(),
            name = name,
            artist = "林雾",
            platform = MusicPlatform.Local,
            sourceId = uri,
            sizeBytes = 1024L,
        )

    private fun playlist(songs: List<Song>): LocalPlaylist =
        LocalPlaylist(
            id = "p1",
            name = "Albums",
            songs = songs,
            metadata = mapOf(FolderPlaylistMeta.KEY_TREE_URI to treeUri),
        )

    private fun adapter(
        replaceResult: Boolean = true,
        match: suspend (TrackMetadataQuery) -> TrackMetadataMatch?,
    ): FolderPlaylistAdapter =
        FolderPlaylistAdapter(
            cache = AdaptationMatchCache(MemoryStorage()),
            match = match,
            replacePlaylist = { _, _, _ -> replaceResult },
            updateMetadata = { _, _ -> true },
            concurrency = 2,
            retryDelayMs = 0L,
            sleep = {},
        )

    @Test
    fun completedFlowPublishesStepsProgressAndResultMessage() =
        runBlocking {
            val updates = mutableListOf<ImportFlowUpdate>()
            val flow =
                FolderPlaylistAdaptationFlow(
                    loadPlaylist = { playlist(listOf(managedSong(uriA, "夜航信号"), managedSong(uriB, "没有这首歌"))) },
                    adapter =
                        adapter {
                            if (it.name == "夜航信号") {
                                TrackMetadataMatch(
                                    TrackMetadataCandidate(
                                        platform = MusicPlatform.Netease,
                                        sourceId = "42",
                                        name = "夜航信号",
                                        artist = "林雾",
                                        album = "夜航",
                                        durationMs = 210_000L,
                                        coverUrl = "https://img/42.jpg",
                                    ),
                                    112.5,
                                )
                            } else {
                                null
                            }
                        },
                )

            val result =
                flow.runImportFlow(
                    ImportFlowRequest(
                        ImportFlowIds.FOLDER_ADAPT,
                        mapOf(ImportFlowArguments.PLAYLIST_ID to "p1"),
                    ),
                ) { updates += it }

            assertEquals(ImportFlowPhaseUi.Completed, result.phase)
            assertEquals("完成", result.actionLabel)
            assertEquals("p1", result.playlistId)
            assertEquals("已完成联网适配《Albums》：1/2 首匹配成功，其余保留本地信息", result.message)
            assertTrue(updates.size >= 4)
            assertEquals(FolderAdaptationSteps.TITLE, updates.first().title)
            assertTrue(updates.any { it.done == 2 && it.total == 2 })
            val last = updates.last()
            assertTrue(last.steps.all { it.state == ImportStepStateUi.Done })
            val expectedSteps = listOf(FolderAdaptationSteps.PREPARE, FolderAdaptationSteps.MATCH, FolderAdaptationSteps.APPLY)
            assertEquals(expectedSteps, last.steps.map { it.id })
        }

    @Test
    fun allMatchedUsesFullSuccessMessage() =
        runBlocking {
            val flow =
                FolderPlaylistAdaptationFlow(
                    loadPlaylist = { playlist(listOf(managedSong(uriA, "夜航信号"))) },
                    adapter =
                        adapter {
                            TrackMetadataMatch(
                                TrackMetadataCandidate(
                                    platform = MusicPlatform.Netease,
                                    sourceId = "42",
                                    name = "夜航信号",
                                    artist = "林雾",
                                    album = "",
                                    durationMs = 210_000L,
                                    coverUrl = null,
                                ),
                                112.5,
                            )
                        },
                )
            val result =
                flow.runImportFlow(
                    ImportFlowRequest(
                        ImportFlowIds.FOLDER_ADAPT,
                        mapOf(ImportFlowArguments.PLAYLIST_ID to "p1"),
                    ),
                ) {}
            assertEquals(ImportFlowPhaseUi.Completed, result.phase)
            assertEquals("已完成联网适配《Albums》：1/1 首匹配成功", result.message)
        }

    @Test
    fun playlistWithoutManagedSongsCompletesWithoutMatching() =
        runBlocking {
            var matchCalls = 0
            val online =
                Song(
                    id = 9L,
                    name = "在线歌曲",
                    artist = "歌手乙",
                    platform = MusicPlatform.Netease,
                    sourceId = "wy:9",
                )
            val flow =
                FolderPlaylistAdaptationFlow(
                    loadPlaylist = { playlist(listOf(online)) },
                    adapter =
                        adapter {
                            matchCalls++
                            null
                        },
                )
            val result =
                flow.runImportFlow(
                    ImportFlowRequest(
                        ImportFlowIds.FOLDER_ADAPT,
                        mapOf(ImportFlowArguments.PLAYLIST_ID to "p1"),
                    ),
                ) {}
            assertEquals(ImportFlowPhaseUi.Completed, result.phase)
            assertEquals("歌单里没有需要联网适配的文件夹歌曲", result.message)
            assertEquals(0, matchCalls)
        }

    @Test
    fun invalidRequestsAndSaveFailureReturnFailedResults() =
        runBlocking {
            val adapter = adapter { null }
            val flow = FolderPlaylistAdaptationFlow(loadPlaylist = { playlist(listOf(managedSong(uriA, "夜航信号"))) }, adapter = adapter)

            val unsupported = flow.runImportFlow(ImportFlowRequest(ImportFlowIds.FOLDER_PLAYLIST)) {}
            assertEquals(ImportFlowPhaseUi.Failed, unsupported.phase)
            assertEquals(null, unsupported.actionLabel)

            val missingId = flow.runImportFlow(ImportFlowRequest(ImportFlowIds.FOLDER_ADAPT)) {}
            assertEquals(ImportFlowPhaseUi.Failed, missingId.phase)
            assertEquals(null, missingId.actionLabel)

            val missingPlaylist =
                FolderPlaylistAdaptationFlow(loadPlaylist = { null }, adapter = adapter)
                    .runImportFlow(
                        ImportFlowRequest(
                            ImportFlowIds.FOLDER_ADAPT,
                            mapOf(ImportFlowArguments.PLAYLIST_ID to "p1"),
                        ),
                    ) {}
            assertEquals(ImportFlowPhaseUi.Failed, missingPlaylist.phase)

            val missingTree =
                FolderPlaylistAdaptationFlow(
                    loadPlaylist = { LocalPlaylist(id = "p1", name = "无目录", songs = emptyList()) },
                    adapter = adapter,
                ).runImportFlow(
                    ImportFlowRequest(
                        ImportFlowIds.FOLDER_ADAPT,
                        mapOf(ImportFlowArguments.PLAYLIST_ID to "p1"),
                    ),
                ) {}
            assertEquals(ImportFlowPhaseUi.Failed, missingTree.phase)

            val loadFailure =
                FolderPlaylistAdaptationFlow(loadPlaylist = { error("读取歌单失败") }, adapter = adapter)
                    .runImportFlow(
                        ImportFlowRequest(
                            ImportFlowIds.FOLDER_ADAPT,
                            mapOf(ImportFlowArguments.PLAYLIST_ID to "p1"),
                        ),
                    ) {}
            assertEquals(ImportFlowPhaseUi.Failed, loadFailure.phase)
            assertEquals("重试", loadFailure.actionLabel)
            assertTrue(loadFailure.message.contains("读取歌单失败"))

            val saveFailure =
                FolderPlaylistAdaptationFlow(
                    loadPlaylist = { playlist(listOf(managedSong(uriA, "夜航信号"))) },
                    adapter = adapter(replaceResult = false) { null },
                ).runImportFlow(
                    ImportFlowRequest(
                        ImportFlowIds.FOLDER_ADAPT,
                        mapOf(ImportFlowArguments.PLAYLIST_ID to "p1"),
                    ),
                ) {}
            assertEquals(ImportFlowPhaseUi.Failed, saveFailure.phase)
            assertEquals("重试", saveFailure.actionLabel)
        }
}
