package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.FolderRescanMerge
import com.asmusic.expressive.ui.folder.FolderRescanMergePlanner
import com.asmusic.expressive.ui.folder.SafTreeUris
import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.asmusic.expressive.ui.port.ImportFlowArguments
import com.asmusic.expressive.ui.port.ImportFlowIds
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowPort
import com.asmusic.expressive.ui.port.ImportFlowRequest
import com.asmusic.expressive.ui.port.ImportFlowResult
import com.asmusic.expressive.ui.port.ImportFlowUpdate
import com.asmusic.expressive.ui.port.ImportStepStateUi
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey
import kotlinx.coroutines.CancellationException

internal object FolderMaintenanceTitles {
    const val RESCAN = "重新扫描文件夹"
    const val REAUTH = "重新授权并扫描文件夹"
}

private enum class FolderMaintenanceMode {
    Rescan,
    Reauthorize,
}

/**
 * 文件夹歌单的重扫与重新授权流程：
 * - 重扫：校验当前持久授权，递归扫描原目录，按 [FolderRescanMergePlanner] 保留仍在文件与用户顺序、
 *   新文件追加末尾、消失文件移除，非文件夹来源的外来歌曲原位保留，并落盘扫描统计与授权失效状态。
 * - 重新授权：重新选择目录（可换目录），扫描成功后更新 treeUri、歌曲与统计并释放旧目录授权；
 *   取消、授权失败或空目录不修改原歌单。
 */
internal class FolderPlaylistMaintenanceFlow(
    private val loadPlaylist: suspend (String) -> LocalPlaylist?,
    private val picker: suspend () -> FolderPickResult,
    private val hasPersistedRead: (String) -> Boolean,
    private val scan: suspend (String, suspend (FolderScanProgress) -> Unit) -> FolderScanOutcome,
    private val replacePlaylist: suspend (String, List<Song>, Map<String, String>) -> Boolean,
    private val updateMetadata: suspend (String, Map<String, String>) -> Boolean,
    private val releasePermission: (String) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) : ImportFlowPort {
    override suspend fun runImportFlow(
        request: ImportFlowRequest,
        onUpdate: (ImportFlowUpdate) -> Unit,
    ): ImportFlowResult =
        when (request.flowId) {
            ImportFlowIds.FOLDER_RESCAN -> rescan(request, onUpdate)
            ImportFlowIds.FOLDER_REAUTH -> reauthorize(request, onUpdate)
            else -> ImportFlowResult(ImportFlowPhaseUi.Failed, "当前版本不支持此操作", actionLabel = null)
        }

    private suspend fun rescan(
        request: ImportFlowRequest,
        onUpdate: (ImportFlowUpdate) -> Unit,
    ): ImportFlowResult {
        val playlistId =
            request.arguments[ImportFlowArguments.PLAYLIST_ID]?.trim()?.takeIf { it.isNotBlank() }
                ?: return ImportFlowResult(ImportFlowPhaseUi.Failed, "缺少歌单信息，无法重新扫描", actionLabel = null)
        val playlist =
            loadPlaylist(playlistId)
                ?: return ImportFlowResult(ImportFlowPhaseUi.Failed, "本地歌单不存在或已被删除", actionLabel = null)
        val treeUri =
            FolderPlaylistMeta.treeUriOf(playlist.metadata)
                ?: return ImportFlowResult(
                    phase = ImportFlowPhaseUi.Failed,
                    message = "歌单缺少文件夹信息，请重新选择文件夹",
                    actionLabel = "重新选择文件夹",
                    playlistId = playlist.id,
                    actionFlowId = ImportFlowIds.FOLDER_REAUTH,
                    actionArguments = request.arguments,
                )
        onUpdate(
            folderFlowUpdate(
                title = FolderMaintenanceTitles.RESCAN,
                scanState = ImportStepStateUi.Pending,
                tagsState = ImportStepStateUi.Pending,
                adaptState = ImportStepStateUi.Pending,
                detail = "正在准备重新扫描",
            ),
        )
        if (!SafTreeUris.isTreeUri(treeUri) || !hasPersistedRead(treeUri)) {
            markStatus(playlist, FolderPlaylistMeta.STATUS_PERMISSION_REVOKED)
            return permissionResult(playlist.id, request.arguments)
        }
        val outcome =
            try {
                scanWithUpdates(FolderMaintenanceTitles.RESCAN, treeUri, onUpdate)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                markStatus(playlist, FolderPlaylistMeta.STATUS_FAILED)
                onUpdate(scanFailedUpdate(FolderMaintenanceTitles.RESCAN))
                return ImportFlowResult(
                    phase = ImportFlowPhaseUi.Failed,
                    message = "重新扫描失败：${error.message?.takeIf { it.isNotBlank() } ?: "未知错误"}",
                    actionLabel = "重试",
                )
            }
        val skipped = skippedCount(outcome)
        if (outcome.songs.isEmpty()) {
            val merge = mergeSongs(playlist, listOf(treeUri), emptyList())
            val metadata =
                playlist.metadata +
                    scanMetadata(
                        treeUri = treeUri,
                        total = 0,
                        added = 0,
                        removed = merge.merge.removedKeys.size,
                        skipped = skipped,
                        status = FolderPlaylistMeta.STATUS_EMPTY,
                        stamps = TrackFileStamps.ofEntries(outcome.scan.entries),
                    )
            val saved = replacePlaylist(playlist.id, merge.songs, metadata)
            onUpdate(emptyScanUpdate(FolderMaintenanceTitles.RESCAN, skipped))
            if (!saved) {
                return ImportFlowResult(ImportFlowPhaseUi.Failed, "保存重扫结果失败，请稍后重试", actionLabel = "重试")
            }
            val removedNote = if (merge.merge.removedKeys.isNotEmpty()) "，已移除 ${merge.merge.removedKeys.size} 首失效歌曲" else ""
            val skippedNote = if (skipped > 0) "（已跳过 $skipped 项非音频或不可读内容）" else ""
            return ImportFlowResult(
                phase = ImportFlowPhaseUi.Empty,
                message = "未在文件夹中找到支持的音频文件$removedNote$skippedNote",
                actionLabel = "重新选择文件夹",
                playlistId = playlist.id,
                actionFlowId = ImportFlowIds.FOLDER_REAUTH,
                actionArguments = request.arguments,
            )
        }
        return storeCompleted(
            playlist = playlist,
            oldTreeUri = null,
            newTreeUri = treeUri,
            managedTrees = listOf(treeUri),
            outcome = outcome,
            mode = FolderMaintenanceMode.Rescan,
            onUpdate = onUpdate,
        )
    }

    private suspend fun reauthorize(
        request: ImportFlowRequest,
        onUpdate: (ImportFlowUpdate) -> Unit,
    ): ImportFlowResult {
        val playlistId =
            request.arguments[ImportFlowArguments.PLAYLIST_ID]?.trim()?.takeIf { it.isNotBlank() }
                ?: return ImportFlowResult(ImportFlowPhaseUi.Failed, "缺少歌单信息，无法重新授权", actionLabel = null)
        val playlist =
            loadPlaylist(playlistId)
                ?: return ImportFlowResult(ImportFlowPhaseUi.Failed, "本地歌单不存在或已被删除", actionLabel = null)
        onUpdate(
            folderFlowUpdate(
                title = FolderMaintenanceTitles.REAUTH,
                scanState = ImportStepStateUi.Pending,
                tagsState = ImportStepStateUi.Pending,
                adaptState = ImportStepStateUi.Pending,
                detail = "请选择要重新授权的设备文件夹",
            ),
        )
        return when (val picked = picker()) {
            FolderPickResult.Cancelled -> {
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.Cancelled,
                    message = "已取消选择文件夹，歌单保持不变",
                    actionLabel = "重新选择文件夹",
                )
            }

            FolderPickResult.PermissionDenied -> {
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.PermissionRequired,
                    message = "没有获得该文件夹的持久读取权限，请重新选择并允许访问",
                    actionLabel = "重新选择文件夹",
                )
            }

            is FolderPickResult.Failed -> {
                ImportFlowResult(ImportFlowPhaseUi.Failed, picked.message, actionLabel = "重试")
            }

            is FolderPickResult.Picked -> {
                reauthorizePicked(playlist, picked.treeUri, onUpdate)
            }
        }
    }

    private suspend fun reauthorizePicked(
        playlist: LocalPlaylist,
        newTreeUri: String,
        onUpdate: (ImportFlowUpdate) -> Unit,
    ): ImportFlowResult {
        if (!SafTreeUris.isTreeUri(newTreeUri) || !hasPersistedRead(newTreeUri)) {
            return ImportFlowResult(
                phase = ImportFlowPhaseUi.PermissionRequired,
                message = "文件夹授权已失效或不可用，请重新选择文件夹并允许访问",
                actionLabel = "重新选择文件夹",
            )
        }
        val oldTreeUri = FolderPlaylistMeta.treeUriOf(playlist.metadata)
        val outcome =
            try {
                scanWithUpdates(FolderMaintenanceTitles.REAUTH, newTreeUri, onUpdate)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                onUpdate(scanFailedUpdate(FolderMaintenanceTitles.REAUTH))
                return ImportFlowResult(
                    phase = ImportFlowPhaseUi.Failed,
                    message = "扫描文件夹失败：${error.message?.takeIf { it.isNotBlank() } ?: "未知错误"}",
                    actionLabel = "重试",
                )
            }
        val skipped = skippedCount(outcome)
        if (outcome.songs.isEmpty()) {
            onUpdate(emptyScanUpdate(FolderMaintenanceTitles.REAUTH, skipped))
            val skippedNote = if (skipped > 0) "（已跳过 $skipped 项非音频或不可读内容）" else ""
            return ImportFlowResult(
                phase = ImportFlowPhaseUi.Empty,
                message = "所选文件夹中没有找到支持的音频文件，歌单保持不变$skippedNote",
                actionLabel = "重新选择文件夹",
            )
        }
        val managedTrees = listOfNotNull(oldTreeUri, newTreeUri).distinct()
        return storeCompleted(
            playlist = playlist,
            oldTreeUri = oldTreeUri,
            newTreeUri = newTreeUri,
            managedTrees = managedTrees,
            outcome = outcome,
            mode = FolderMaintenanceMode.Reauthorize,
            onUpdate = onUpdate,
        )
    }

    private suspend fun storeCompleted(
        playlist: LocalPlaylist,
        oldTreeUri: String?,
        newTreeUri: String,
        managedTrees: List<String>,
        outcome: FolderScanOutcome,
        mode: FolderMaintenanceMode,
        onUpdate: (ImportFlowUpdate) -> Unit,
    ): ImportFlowResult {
        val merged = mergeSongs(playlist, managedTrees, outcome.songs)
        val merge = merged.merge
        val skipped = skippedCount(outcome)
        val metadata =
            playlist.metadata +
                scanMetadata(
                    treeUri = newTreeUri,
                    total = outcome.songs.size,
                    added = merge.addedKeys.size,
                    removed = merge.removedKeys.size,
                    skipped = skipped,
                    status = FolderPlaylistMeta.STATUS_OK,
                    stamps = TrackFileStamps.ofEntries(outcome.scan.entries),
                )
        val saved = replacePlaylist(playlist.id, merged.songs, metadata)
        if (!saved) {
            onUpdate(
                folderFlowUpdate(
                    title = titleFor(mode),
                    scanState = ImportStepStateUi.Done,
                    scanDetail = scanDetail(outcome.songs.size, skipped, outcome.scan.truncated),
                    tagsState = ImportStepStateUi.Done,
                    tagsDetail = tagsDetail(outcome.songs.size, outcome.tagFailures),
                    adaptState = ImportStepStateUi.Pending,
                    adaptDetail = "将在后台适配歌曲信息",
                    detail = "保存歌单失败",
                    done = outcome.songs.size,
                    total = outcome.songs.size,
                ),
            )
            return ImportFlowResult(ImportFlowPhaseUi.Failed, "保存文件夹歌单失败，请稍后重试", actionLabel = "重试")
        }
        if (mode == FolderMaintenanceMode.Reauthorize && oldTreeUri != null && oldTreeUri != newTreeUri) {
            releasePermission(oldTreeUri)
        }
        onUpdate(
            folderFlowUpdate(
                title = titleFor(mode),
                scanState = ImportStepStateUi.Done,
                scanDetail = scanDetail(outcome.songs.size, skipped, outcome.scan.truncated),
                tagsState = ImportStepStateUi.Done,
                tagsDetail = tagsDetail(outcome.songs.size, outcome.tagFailures),
                adaptState = ImportStepStateUi.Pending,
                adaptDetail = "将在后台适配歌曲信息",
                detail = "扫描完成",
                done = outcome.songs.size,
                total = outcome.songs.size,
            ),
        )
        val verb = if (mode == FolderMaintenanceMode.Rescan) "已重新扫描" else "已更新文件夹授权"
        val skippedNote = if (skipped > 0) "；已跳过 $skipped 项" else ""
        val truncatedNote = if (outcome.scan.truncated) "；文件夹内容超过扫描上限，其余条目已跳过" else ""
        val message =
            "$verb《${playlist.name}》：保留 ${merge.keptKeys.size} 首，新增 ${merge.addedKeys.size} 首，" +
                "移除 ${merge.removedKeys.size} 首$skippedNote$truncatedNote"
        return ImportFlowResult(
            phase = ImportFlowPhaseUi.Completed,
            message = message,
            actionLabel = "完成",
            playlistId = playlist.id,
        )
    }

    private suspend fun scanWithUpdates(
        title: String,
        treeUri: String,
        onUpdate: (ImportFlowUpdate) -> Unit,
    ): FolderScanOutcome {
        onUpdate(
            folderFlowUpdate(
                title = title,
                scanState = ImportStepStateUi.Active,
                scanDetail = "正在遍历文件夹…",
                tagsState = ImportStepStateUi.Pending,
                adaptState = ImportStepStateUi.Pending,
                detail = "正在扫描文件夹",
            ),
        )
        return scan(treeUri) { progress ->
            when (progress.stage) {
                FolderScanStage.SCANNING_FILES -> {
                    onUpdate(
                        folderFlowUpdate(
                            title = title,
                            scanState = ImportStepStateUi.Active,
                            scanDetail = "正在遍历文件夹…",
                            tagsState = ImportStepStateUi.Pending,
                            adaptState = ImportStepStateUi.Pending,
                            detail = "正在扫描文件夹",
                        ),
                    )
                }

                FolderScanStage.READING_TAGS -> {
                    onUpdate(
                        folderFlowUpdate(
                            title = title,
                            scanState = ImportStepStateUi.Done,
                            scanDetail = "已扫描到音频文件",
                            tagsState =
                                if (progress.total > 0) {
                                    ImportStepStateUi.Active
                                } else {
                                    ImportStepStateUi.Done
                                },
                            tagsDetail = "正在读取音频标签 ${progress.done}/${progress.total}",
                            adaptState = ImportStepStateUi.Pending,
                            detail = "正在读取标签",
                            done = progress.done,
                            total = progress.total,
                        ),
                    )
                }
            }
        }
    }

    private fun mergeSongs(
        playlist: LocalPlaylist,
        managedTrees: List<String>,
        scannedSongs: List<Song>,
    ): MergedSongs {
        val existingByKey = playlist.songs.associateBy { it.platformKey }
        val scannedByKey = scannedSongs.associateBy { it.platformKey }
        val merge =
            FolderRescanMergePlanner.merge(
                existingKeys = playlist.songs.map { it.platformKey },
                scannedKeys = scannedSongs.map { it.platformKey },
                isManaged = { key ->
                    val song = existingByKey[key]
                    song != null &&
                        song.platform == MusicPlatform.Local &&
                        managedTrees.any { tree -> SafTreeUris.isDocumentUnderTree(tree, song.sourceId) }
                },
            )
        val songs = merge.orderedKeys.mapNotNull { key -> scannedByKey[key] ?: existingByKey[key] }
        return MergedSongs(songs = songs, merge = merge)
    }

    private fun scanMetadata(
        treeUri: String,
        total: Int,
        added: Int,
        removed: Int,
        skipped: Int,
        status: String,
        stamps: Map<String, Long> = emptyMap(),
    ): Map<String, String> =
        mapOf(
            FolderPlaylistMeta.KEY_TREE_URI to treeUri,
            FolderPlaylistMeta.KEY_LAST_SCAN_AT to now().toString(),
            FolderPlaylistMeta.KEY_SCAN_TOTAL to total.toString(),
            FolderPlaylistMeta.KEY_SCAN_ADDED to added.toString(),
            FolderPlaylistMeta.KEY_SCAN_REMOVED to removed.toString(),
            FolderPlaylistMeta.KEY_SCAN_SKIPPED to skipped.toString(),
            FolderPlaylistMeta.KEY_LAST_SCAN_STATUS to status,
            FolderPlaylistMeta.KEY_TRACK_STAMPS to TrackFileStamps.encode(stamps),
            FolderPlaylistMeta.KEY_ADAPT_STATUS to FolderPlaylistMeta.ADAPT_PENDING,
            FolderPlaylistMeta.KEY_ADAPT_TOTAL to total.toString(),
            FolderPlaylistMeta.KEY_ADAPT_MATCHED to "0",
        )

    private suspend fun markStatus(
        playlist: LocalPlaylist,
        status: String,
    ) {
        if (playlist.metadata[FolderPlaylistMeta.KEY_LAST_SCAN_STATUS] == status) return
        try {
            updateMetadata(playlist.id, playlist.metadata + (FolderPlaylistMeta.KEY_LAST_SCAN_STATUS to status))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // 统计落盘失败不改变本次授权判定；下方仍返回可恢复结果。
        }
    }

    private fun permissionResult(
        playlistId: String,
        requestArguments: Map<String, String>,
    ): ImportFlowResult =
        ImportFlowResult(
            phase = ImportFlowPhaseUi.PermissionRequired,
            message = "文件夹授权已失效，请重新选择文件夹并允许访问",
            actionLabel = "重新选择文件夹",
            playlistId = playlistId,
            actionFlowId = ImportFlowIds.FOLDER_REAUTH,
            actionArguments = requestArguments,
        )

    private fun scanFailedUpdate(title: String): ImportFlowUpdate =
        folderFlowUpdate(
            title = title,
            scanState = ImportStepStateUi.Failed,
            scanDetail = "扫描失败",
            tagsState = ImportStepStateUi.Pending,
            adaptState = ImportStepStateUi.Pending,
            detail = "扫描文件夹失败",
        )

    private fun emptyScanUpdate(
        title: String,
        skipped: Int,
    ): ImportFlowUpdate =
        folderFlowUpdate(
            title = title,
            scanState = ImportStepStateUi.Done,
            scanDetail = emptyScanDetail(skipped),
            tagsState = ImportStepStateUi.Done,
            tagsDetail = "没有可读取的音频",
            adaptState = ImportStepStateUi.Pending,
            detail = "扫描完成",
        )

    private fun titleFor(mode: FolderMaintenanceMode): String =
        when (mode) {
            FolderMaintenanceMode.Rescan -> FolderMaintenanceTitles.RESCAN
            FolderMaintenanceMode.Reauthorize -> FolderMaintenanceTitles.REAUTH
        }

    private fun skippedCount(outcome: FolderScanOutcome): Int = outcome.scan.skippedNonAudio + outcome.scan.skippedUnreadable

    private fun emptyScanDetail(skipped: Int): String = if (skipped > 0) "没有发现支持的音频文件，已跳过 $skipped 项" else "没有发现支持的音频文件"

    private fun scanDetail(
        trackCount: Int,
        skipped: Int,
        truncated: Boolean,
    ): String =
        buildString {
            append("发现 $trackCount 首音频")
            if (skipped > 0) append("，跳过 $skipped 项")
            if (truncated) append("（达到扫描上限）")
        }

    private fun tagsDetail(
        trackCount: Int,
        tagFailures: Int,
    ): String =
        if (tagFailures > 0) {
            "已读取 $trackCount 首，$tagFailures 首回退文件名信息"
        } else {
            "已读取 $trackCount 首"
        }

    private data class MergedSongs(
        val songs: List<Song>,
        val merge: FolderRescanMerge,
    )
}
