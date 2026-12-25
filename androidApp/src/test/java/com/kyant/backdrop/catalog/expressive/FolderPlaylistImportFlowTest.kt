package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.FolderAudioEntry
import com.asmusic.expressive.ui.folder.FolderScanResult
import com.asmusic.expressive.ui.port.FolderPlaylistMeta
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderPlaylistImportFlowTest {
    private val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FAlbums"

    @Test
    fun completedImportPublishesStepsAndCreatesFolderPlaylistWithMetadata() =
        runBlocking {
            val updates = mutableListOf<ImportFlowUpdate>()
            var createdName: String? = null
            var createdMetadata: Map<String, String>? = null
            var createdSongs: List<Song>? = null
            val flow =
                FolderPlaylistImportFlow(
                    picker = { FolderPickResult.Picked(treeUri) },
                    hasPersistedRead = { it == treeUri },
                    scan = { _, onProgress ->
                        onProgress(FolderScanProgress(FolderScanStage.SCANNING_FILES, 0, 0))
                        onProgress(FolderScanProgress(FolderScanStage.READING_TAGS, 0, 2))
                        onProgress(FolderScanProgress(FolderScanStage.READING_TAGS, 2, 2))
                        outcome(songs = listOf(localSong("a"), localSong("b")), skippedNonAudio = 1)
                    },
                    createPlaylist = { name, metadata, songs ->
                        createdName = name
                        createdMetadata = metadata
                        createdSongs = songs
                        LocalPlaylist(id = "42", name = name, songs = songs)
                    },
                    now = { 1_700_000_000_000L },
                )

            val result = flow.runImportFlow(ImportFlowRequest(ImportFlowIds.FOLDER_PLAYLIST)) { updates += it }

            assertEquals(ImportFlowPhaseUi.Completed, result.phase)
            assertEquals("完成", result.actionLabel)
            assertEquals("42", result.playlistId)
            assertEquals("已创建歌单《Albums》，共 2 首歌曲", result.message)
            assertEquals("Albums", createdName)
            assertEquals(listOf("a", "b"), createdSongs?.map { it.sourceId })
            val metadata = createdMetadata.orEmpty()
            assertEquals(treeUri, metadata[FolderPlaylistMeta.KEY_TREE_URI])
            assertEquals("1700000000000", metadata[FolderPlaylistMeta.KEY_LAST_SCAN_AT])
            assertEquals("2", metadata[FolderPlaylistMeta.KEY_SCAN_TOTAL])
            assertEquals("2", metadata[FolderPlaylistMeta.KEY_SCAN_ADDED])
            assertEquals("0", metadata[FolderPlaylistMeta.KEY_SCAN_REMOVED])
            assertEquals("1", metadata[FolderPlaylistMeta.KEY_SCAN_SKIPPED])
            assertEquals(FolderPlaylistMeta.STATUS_OK, metadata[FolderPlaylistMeta.KEY_LAST_SCAN_STATUS])
            val lastUpdate = updates.last()
            val stepsById = lastUpdate.steps.associateBy { it.id }
            assertEquals(ImportStepStateUi.Pending, stepsById.getValue(FolderImportSteps.ADAPT).state)
            assertEquals(ImportStepStateUi.Done, stepsById.getValue(FolderImportSteps.SCAN).state)
            assertEquals(ImportStepStateUi.Done, stepsById.getValue(FolderImportSteps.TAGS).state)
            assertEquals(2, lastUpdate.done)
            assertEquals(2, lastUpdate.total)
        }

    @Test
    fun emptyFolderReturnsExplanationWithoutCreatingPlaylist() =
        runBlocking {
            var createCalls = 0
            val flow =
                FolderPlaylistImportFlow(
                    picker = { FolderPickResult.Picked(treeUri) },
                    hasPersistedRead = { true },
                    scan = { _, _ ->
                        outcome(songs = emptyList(), skippedNonAudio = 1, skippedUnreadable = 1)
                    },
                    createPlaylist = { _, _, _ ->
                        createCalls++
                        null
                    },
                )

            val result = flow.runImportFlow(ImportFlowRequest(ImportFlowIds.FOLDER_PLAYLIST)) {}

            assertEquals(ImportFlowPhaseUi.Empty, result.phase)
            assertEquals("重新选择文件夹", result.actionLabel)
            assertTrue(result.message.contains("没有找到支持的音频文件"))
            assertTrue(result.message.contains("已跳过 2 项"))
            assertEquals(0, createCalls)
        }

    @Test
    fun missingPersistedPermissionReturnsRecoverablePermissionResult() =
        runBlocking {
            var scanCalls = 0
            val flow =
                FolderPlaylistImportFlow(
                    picker = { FolderPickResult.Picked(treeUri) },
                    hasPersistedRead = { false },
                    scan = { _, _ ->
                        scanCalls++
                        outcome(songs = listOf(localSong("a")))
                    },
                    createPlaylist = { _, _, _ -> null },
                )

            val result = flow.runImportFlow(ImportFlowRequest(ImportFlowIds.FOLDER_PLAYLIST)) {}

            assertEquals(ImportFlowPhaseUi.PermissionRequired, result.phase)
            assertEquals("重新选择文件夹", result.actionLabel)
            assertEquals(0, scanCalls)
        }

    @Test
    fun cancelledPickerAndScanFailureReturnRetryableResults() =
        runBlocking {
            val cancelled =
                FolderPlaylistImportFlow(
                    picker = { FolderPickResult.Cancelled },
                    hasPersistedRead = { true },
                    scan = { _, _ -> outcome(emptyList()) },
                    createPlaylist = { _, _, _ -> null },
                ).runImportFlow(ImportFlowRequest(ImportFlowIds.FOLDER_PLAYLIST)) {}
            assertEquals(ImportFlowPhaseUi.Cancelled, cancelled.phase)
            assertEquals("重新选择文件夹", cancelled.actionLabel)

            val failed =
                FolderPlaylistImportFlow(
                    picker = { FolderPickResult.Picked(treeUri) },
                    hasPersistedRead = { true },
                    scan = { _, _ -> error("读取失败") },
                    createPlaylist = { _, _, _ -> null },
                ).runImportFlow(ImportFlowRequest(ImportFlowIds.FOLDER_PLAYLIST)) {}
            assertEquals(ImportFlowPhaseUi.Failed, failed.phase)
            assertEquals("重试", failed.actionLabel)
            assertTrue(failed.message.contains("读取失败"))
        }

    @Test
    fun unsupportedFlowIdAndCreateFailureAreReported() =
        runBlocking {
            var scanCalls = 0
            val unsupported =
                FolderPlaylistImportFlow(
                    picker = { FolderPickResult.Picked(treeUri) },
                    hasPersistedRead = { true },
                    scan = { _, _ ->
                        scanCalls++
                        outcome(emptyList())
                    },
                    createPlaylist = { _, _, _ -> null },
                ).runImportFlow(ImportFlowRequest("other")) {}
            assertEquals(ImportFlowPhaseUi.Failed, unsupported.phase)
            assertNull(unsupported.actionLabel)
            assertEquals(0, scanCalls)

            val createFailed =
                FolderPlaylistImportFlow(
                    picker = { FolderPickResult.Picked(treeUri) },
                    hasPersistedRead = { true },
                    scan = { _, _ -> outcome(songs = listOf(localSong("a"))) },
                    createPlaylist = { _, _, _ -> null },
                ).runImportFlow(ImportFlowRequest(ImportFlowIds.FOLDER_PLAYLIST)) {}
            assertEquals(ImportFlowPhaseUi.Failed, createFailed.phase)
            assertEquals("重试", createFailed.actionLabel)
            assertFalse(createFailed.message.contains("Albums"))
        }

    private fun outcome(
        songs: List<Song>,
        skippedNonAudio: Int = 0,
        skippedUnreadable: Int = 0,
        truncated: Boolean = false,
    ): FolderScanOutcome {
        val entries =
            songs.mapIndexed { index, song ->
                FolderAudioEntry(
                    documentUri = song.sourceId,
                    displayName = "${index + 1}.mp3",
                    relativePath = "${index + 1}.mp3",
                    relativeDirectory = "",
                    sizeBytes = 1024L,
                    lastModified = 0L,
                    trackNumber = index + 1,
                    parsedTitle = song.name,
                    parsedArtist = song.artist,
                )
            }
        return FolderScanOutcome(
            scan =
                FolderScanResult(
                    entries = entries,
                    visitedDirectories = 1,
                    skippedNonAudio = skippedNonAudio,
                    skippedUnreadable = skippedUnreadable,
                    truncated = truncated,
                ),
            songs = songs,
            tagFailures = 0,
        )
    }

    private fun localSong(sourceId: String): Song =
        Song(
            id = sourceId.hashCode().toLong(),
            name = "Track $sourceId",
            artist = "Artist",
            platform = MusicPlatform.Local,
            sourceId = sourceId,
        )
}
