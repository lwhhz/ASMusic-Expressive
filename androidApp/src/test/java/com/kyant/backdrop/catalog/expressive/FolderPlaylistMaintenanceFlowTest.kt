package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.FolderAudioEntry
import com.asmusic.expressive.ui.folder.FolderScanResult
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
import com.kyant.backdrop.catalog.appstore.music.platformKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderPlaylistMaintenanceFlowTest {
    private val oldTree = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
    private val newTree = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FNew"
    private val docA = "$oldTree/document/primary%3AMusic%2Fa.mp3"
    private val docB = "$oldTree/document/primary%3AMusic%2Fb.mp3"
    private val docC = "$oldTree/document/primary%3AMusic%2Fc.mp3"
    private val newDocB = "$newTree/document/primary%3AMusic%2FNew%2Fb.mp3"

    @Test
    fun rescanKeepsUserOrderAppendsNewRemovesMissingAndPersistsStats() =
        runBlocking {
            val playlist =
                playlist(
                    songs = listOf(localSong(docA, "A"), onlineSong(), localSong(docB, "B")),
                )
            var replacedSongs: List<Song>? = null
            var replacedMetadata: Map<String, String>? = null
            val updates = mutableListOf<ImportFlowUpdate>()
            val flow =
                flow(
                    playlist = playlist,
                    scan = { _ ->
                        outcome(
                            songs = listOf(localSong(docB, "B2"), localSong(docC, "C")),
                            skippedNonAudio = 2,
                        )
                    },
                    replace = { _, songs, metadata ->
                        replacedSongs = songs
                        replacedMetadata = metadata
                        true
                    },
                )

            val result = flow.runImportFlow(rescanRequest("p1")) { updates += it }

            assertEquals(ImportFlowPhaseUi.Completed, result.phase)
            assertEquals("完成", result.actionLabel)
            assertEquals("p1", result.playlistId)
            assertTrue(result.message.contains("已重新扫描《Albums》"))
            assertTrue(result.message.contains("保留 1 首，新增 1 首，移除 1 首"))
            assertTrue(result.message.contains("已跳过 2 项"))
            val songs = replacedSongs.orEmpty()
            assertEquals(listOf("wy:77", "local:$docB", "local:$docC"), songs.map { it.platformKey })
            assertEquals("B2", songs.first { it.sourceId == docB }.name)
            val metadata = replacedMetadata.orEmpty()
            assertEquals(oldTree, metadata[FolderPlaylistMeta.KEY_TREE_URI])
            assertEquals("1700000000000", metadata[FolderPlaylistMeta.KEY_LAST_SCAN_AT])
            assertEquals("2", metadata[FolderPlaylistMeta.KEY_SCAN_TOTAL])
            assertEquals("1", metadata[FolderPlaylistMeta.KEY_SCAN_ADDED])
            assertEquals("1", metadata[FolderPlaylistMeta.KEY_SCAN_REMOVED])
            assertEquals("2", metadata[FolderPlaylistMeta.KEY_SCAN_SKIPPED])
            assertEquals(FolderPlaylistMeta.STATUS_OK, metadata[FolderPlaylistMeta.KEY_LAST_SCAN_STATUS])
            val last = updates.last()
            assertEquals(FolderMaintenanceTitles.RESCAN, last.title)
            val steps = last.steps.associateBy { it.id }
            assertEquals(ImportStepStateUi.Done, steps.getValue(FolderImportSteps.SCAN).state)
            assertEquals(ImportStepStateUi.Done, steps.getValue(FolderImportSteps.TAGS).state)
            assertEquals(ImportStepStateUi.Pending, steps.getValue(FolderImportSteps.ADAPT).state)
        }

    @Test
    fun rescanWithRevokedPermissionMarksPlaylistAndRedirectsToReauthorize() =
        runBlocking {
            val playlist = playlist(songs = listOf(localSong(docA, "A")))
            var scanCalls = 0
            var metadataUpdate: Map<String, String>? = null
            var replaceCalls = 0
            val flow =
                flow(
                    playlist = playlist,
                    hasPersistedRead = { false },
                    scan = { _ ->
                        scanCalls++
                        outcome(songs = listOf(localSong(docA, "A")))
                    },
                    replace = { _, _, _ ->
                        replaceCalls++
                        true
                    },
                    updateMetadata = { _, metadata ->
                        metadataUpdate = metadata
                        true
                    },
                )

            val result = flow.runImportFlow(rescanRequest("p1")) {}

            assertEquals(ImportFlowPhaseUi.PermissionRequired, result.phase)
            assertEquals("重新选择文件夹", result.actionLabel)
            assertEquals(ImportFlowIds.FOLDER_REAUTH, result.actionFlowId)
            assertEquals("p1", result.actionArguments[ImportFlowArguments.PLAYLIST_ID])
            assertEquals(0, scanCalls)
            assertEquals(0, replaceCalls)
            val metadata = metadataUpdate.orEmpty()
            assertEquals(FolderPlaylistMeta.STATUS_PERMISSION_REVOKED, metadata[FolderPlaylistMeta.KEY_LAST_SCAN_STATUS])
            assertEquals(oldTree, metadata[FolderPlaylistMeta.KEY_TREE_URI])
        }

    @Test
    fun rescanWithEmptyFolderRemovesManagedSongsAndKeepsForeignSongs() =
        runBlocking {
            val playlist = playlist(songs = listOf(localSong(docA, "A"), onlineSong()))
            var replacedSongs: List<Song>? = null
            var replacedMetadata: Map<String, String>? = null
            val flow =
                flow(
                    playlist = playlist,
                    scan = { _ -> outcome(songs = emptyList(), skippedNonAudio = 1) },
                    replace = { _, songs, metadata ->
                        replacedSongs = songs
                        replacedMetadata = metadata
                        true
                    },
                )

            val result = flow.runImportFlow(rescanRequest("p1")) {}

            assertEquals(ImportFlowPhaseUi.Empty, result.phase)
            assertEquals("重新选择文件夹", result.actionLabel)
            assertEquals(ImportFlowIds.FOLDER_REAUTH, result.actionFlowId)
            assertTrue(result.message.contains("已移除 1 首失效歌曲"))
            assertTrue(result.message.contains("已跳过 1 项"))
            assertEquals(listOf("wy:77"), replacedSongs.orEmpty().map { it.platformKey })
            val metadata = replacedMetadata.orEmpty()
            assertEquals("0", metadata[FolderPlaylistMeta.KEY_SCAN_TOTAL])
            assertEquals("1", metadata[FolderPlaylistMeta.KEY_SCAN_REMOVED])
            assertEquals(FolderPlaylistMeta.STATUS_EMPTY, metadata[FolderPlaylistMeta.KEY_LAST_SCAN_STATUS])
        }

    @Test
    fun rescanFailureMarksStatusFailedAndReturnsRetryableResult() =
        runBlocking {
            val playlist = playlist(songs = listOf(localSong(docA, "A")))
            var metadataUpdate: Map<String, String>? = null
            var replaceCalls = 0
            val flow =
                flow(
                    playlist = playlist,
                    scan = { _ -> error("读取失败") },
                    replace = { _, _, _ ->
                        replaceCalls++
                        true
                    },
                    updateMetadata = { _, metadata ->
                        metadataUpdate = metadata
                        true
                    },
                )

            val result = flow.runImportFlow(rescanRequest("p1")) {}

            assertEquals(ImportFlowPhaseUi.Failed, result.phase)
            assertEquals("重试", result.actionLabel)
            assertTrue(result.message.contains("读取失败"))
            assertEquals(0, replaceCalls)
            assertEquals(
                FolderPlaylistMeta.STATUS_FAILED,
                metadataUpdate.orEmpty()[FolderPlaylistMeta.KEY_LAST_SCAN_STATUS],
            )
        }

    @Test
    fun reauthorizeWithNewFolderUpdatesTreeUriSongsAndReleasesOldPermission() =
        runBlocking {
            val playlist = playlist(songs = listOf(localSong(docA, "A"), onlineSong()))
            var replacedSongs: List<Song>? = null
            var replacedMetadata: Map<String, String>? = null
            val released = mutableListOf<String>()
            val flow =
                flow(
                    playlist = playlist,
                    picker = { FolderPickResult.Picked(newTree) },
                    hasPersistedRead = { it == newTree },
                    scan = { tree ->
                        assertEquals(newTree, tree)
                        outcome(songs = listOf(localSong(newDocB, "New B")), skippedUnreadable = 1)
                    },
                    replace = { _, songs, metadata ->
                        replacedSongs = songs
                        replacedMetadata = metadata
                        true
                    },
                    releasePermission = { released += it },
                )

            val result = flow.runImportFlow(reauthorizeRequest("p1")) {}

            assertEquals(ImportFlowPhaseUi.Completed, result.phase)
            assertEquals("p1", result.playlistId)
            assertTrue(result.message.contains("已更新文件夹授权《Albums》"))
            assertTrue(result.message.contains("保留 0 首，新增 1 首，移除 1 首"))
            assertEquals(listOf("wy:77", "local:$newDocB"), replacedSongs.orEmpty().map { it.platformKey })
            val metadata = replacedMetadata.orEmpty()
            assertEquals(newTree, metadata[FolderPlaylistMeta.KEY_TREE_URI])
            assertEquals("1", metadata[FolderPlaylistMeta.KEY_SCAN_TOTAL])
            assertEquals("1", metadata[FolderPlaylistMeta.KEY_SCAN_ADDED])
            assertEquals("1", metadata[FolderPlaylistMeta.KEY_SCAN_REMOVED])
            assertEquals(FolderPlaylistMeta.STATUS_OK, metadata[FolderPlaylistMeta.KEY_LAST_SCAN_STATUS])
            assertEquals(listOf(oldTree), released)
        }

    @Test
    fun reauthorizeCancelledDeniedAndEmptyFolderLeavePlaylistUnchanged() =
        runBlocking {
            var replaceCalls = 0
            var releaseCalls = 0
            val unchanged =
                flow(
                    playlist = playlist(songs = listOf(localSong(docA, "A"))),
                    picker = { FolderPickResult.Cancelled },
                    replace = { _, _, _ ->
                        replaceCalls++
                        true
                    },
                    releasePermission = { releaseCalls++ },
                ).runImportFlow(reauthorizeRequest("p1")) {}
            assertEquals(ImportFlowPhaseUi.Cancelled, unchanged.phase)
            assertEquals("重新选择文件夹", unchanged.actionLabel)

            val denied =
                flow(
                    playlist = playlist(songs = listOf(localSong(docA, "A"))),
                    picker = { FolderPickResult.PermissionDenied },
                    replace = { _, _, _ ->
                        replaceCalls++
                        true
                    },
                    releasePermission = { releaseCalls++ },
                ).runImportFlow(reauthorizeRequest("p1")) {}
            assertEquals(ImportFlowPhaseUi.PermissionRequired, denied.phase)
            assertEquals("重新选择文件夹", denied.actionLabel)

            val empty =
                flow(
                    playlist = playlist(songs = listOf(localSong(docA, "A"))),
                    picker = { FolderPickResult.Picked(newTree) },
                    hasPersistedRead = { it == newTree },
                    scan = { _ -> outcome(songs = emptyList()) },
                    replace = { _, _, _ ->
                        replaceCalls++
                        true
                    },
                    releasePermission = { releaseCalls++ },
                ).runImportFlow(reauthorizeRequest("p1")) {}
            assertEquals(ImportFlowPhaseUi.Empty, empty.phase)
            assertEquals("重新选择文件夹", empty.actionLabel)
            assertTrue(empty.message.contains("歌单保持不变"))
            assertEquals(0, replaceCalls)
            assertEquals(0, releaseCalls)
        }

    @Test
    fun missingArgumentsUnknownPlaylistAndUnsupportedFlowAreReported() =
        runBlocking {
            var scanCalls = 0
            val base =
                flow(
                    playlist = null,
                    scan = { _ ->
                        scanCalls++
                        outcome(emptyList())
                    },
                )
            val missingArg = base.runImportFlow(ImportFlowRequest(ImportFlowIds.FOLDER_RESCAN)) {}
            assertEquals(ImportFlowPhaseUi.Failed, missingArg.phase)
            assertNull(missingArg.actionLabel)
            val missingPlaylist = base.runImportFlow(rescanRequest("p1")) {}
            assertEquals(ImportFlowPhaseUi.Failed, missingPlaylist.phase)
            assertTrue(missingPlaylist.message.contains("不存在"))
            val unsupported = base.runImportFlow(ImportFlowRequest("other")) {}
            assertEquals(ImportFlowPhaseUi.Failed, unsupported.phase)
            assertNull(unsupported.actionLabel)
            assertEquals(0, scanCalls)
            assertFalse(missingPlaylist.message.contains("Albums"))
        }

    private fun flow(
        playlist: LocalPlaylist?,
        picker: suspend () -> FolderPickResult = { FolderPickResult.Picked(oldTree) },
        hasPersistedRead: (String) -> Boolean = { true },
        scan: suspend (String) -> FolderScanOutcome = { outcome(emptyList()) },
        replace: suspend (String, List<Song>, Map<String, String>) -> Boolean = { _, _, _ -> true },
        updateMetadata: suspend (String, Map<String, String>) -> Boolean = { _, _ -> true },
        releasePermission: (String) -> Unit = {},
    ): FolderPlaylistMaintenanceFlow =
        FolderPlaylistMaintenanceFlow(
            loadPlaylist = { id -> playlist?.takeIf { it.id == id } },
            picker = picker,
            hasPersistedRead = hasPersistedRead,
            scan = { treeUri, _ -> scan(treeUri) },
            replacePlaylist = replace,
            updateMetadata = updateMetadata,
            releasePermission = releasePermission,
            now = { 1_700_000_000_000L },
        )

    private fun rescanRequest(playlistId: String): ImportFlowRequest =
        ImportFlowRequest(
            flowId = ImportFlowIds.FOLDER_RESCAN,
            arguments = mapOf(ImportFlowArguments.PLAYLIST_ID to playlistId),
        )

    private fun reauthorizeRequest(playlistId: String): ImportFlowRequest =
        ImportFlowRequest(
            flowId = ImportFlowIds.FOLDER_REAUTH,
            arguments = mapOf(ImportFlowArguments.PLAYLIST_ID to playlistId),
        )

    private fun playlist(songs: List<Song>): LocalPlaylist =
        LocalPlaylist(
            id = "p1",
            name = "Albums",
            songs = songs,
            originId = "folder",
            metadata = mapOf(FolderPlaylistMeta.KEY_TREE_URI to oldTree),
        )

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

    private fun localSong(
        sourceId: String,
        title: String,
    ): Song =
        Song(
            id = sourceId.hashCode().toLong(),
            name = title,
            artist = "Artist",
            platform = MusicPlatform.Local,
            sourceId = sourceId,
        )

    private fun onlineSong(): Song =
        Song(
            id = 77L,
            name = "Online",
            artist = "Singer",
            platform = MusicPlatform.Netease,
            sourceId = "77",
        )
}
