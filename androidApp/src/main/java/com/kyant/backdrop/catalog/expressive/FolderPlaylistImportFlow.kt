package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.SafTreeUris
import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.asmusic.expressive.ui.port.ImportFlowIds
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowPort
import com.asmusic.expressive.ui.port.ImportFlowRequest
import com.asmusic.expressive.ui.port.ImportFlowResult
import com.asmusic.expressive.ui.port.ImportFlowUpdate
import com.asmusic.expressive.ui.port.ImportStepStateUi
import com.asmusic.expressive.ui.port.ImportStepUi
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CancellationException

internal object FolderImportSteps {
    const val SCAN = "scan"
    const val TAGS = "tags"
    const val ADAPT = "adapt"
    const val TITLE = "从文件夹创建本地歌单"
}

/** 组装首次扫描写入文件夹歌单的来源元数据；统计与状态键见 [FolderPlaylistMeta]。 */
internal fun folderPlaylistMetadata(
    treeUri: String,
    total: Int,
    skipped: Int,
    nowMs: Long,
    stamps: Map<String, Long> = emptyMap(),
): Map<String, String> =
    mapOf(
        FolderPlaylistMeta.KEY_TREE_URI to treeUri,
        FolderPlaylistMeta.KEY_LAST_SCAN_AT to nowMs.toString(),
        FolderPlaylistMeta.KEY_SCAN_TOTAL to total.toString(),
        FolderPlaylistMeta.KEY_SCAN_ADDED to total.toString(),
        FolderPlaylistMeta.KEY_SCAN_REMOVED to "0",
        FolderPlaylistMeta.KEY_SCAN_SKIPPED to skipped.toString(),
        FolderPlaylistMeta.KEY_LAST_SCAN_STATUS to FolderPlaylistMeta.STATUS_OK,
        FolderPlaylistMeta.KEY_TRACK_STAMPS to TrackFileStamps.encode(stamps),
        FolderPlaylistMeta.KEY_ADAPT_STATUS to FolderPlaylistMeta.ADAPT_PENDING,
        FolderPlaylistMeta.KEY_ADAPT_TOTAL to total.toString(),
        FolderPlaylistMeta.KEY_ADAPT_MATCHED to "0",
    )

/**
 * 文件夹歌单导入流程：调起系统目录选择器 → 校验持久授权 → 递归扫描并读取标签 →
 * 通过歌曲端口创建带来源元数据的本地歌单。步骤文案由本流程推送，通用进度页不识别文件夹。
 */
internal fun folderFlowUpdate(
    title: String,
    scanState: ImportStepStateUi,
    scanDetail: String = "",
    tagsState: ImportStepStateUi,
    tagsDetail: String = "",
    adaptState: ImportStepStateUi,
    adaptDetail: String = "",
    detail: String,
    done: Int = 0,
    total: Int = 0,
): ImportFlowUpdate =
    ImportFlowUpdate(
        title = title,
        steps =
            listOf(
                ImportStepUi(FolderImportSteps.SCAN, "扫描文件", scanState, scanDetail),
                ImportStepUi(FolderImportSteps.TAGS, "读取标签", tagsState, tagsDetail),
                ImportStepUi(FolderImportSteps.ADAPT, "联网适配", adaptState, adaptDetail),
            ),
        done = done,
        total = total,
        detail = detail,
    )

internal class FolderPlaylistImportFlow(
    private val picker: suspend () -> FolderPickResult,
    private val hasPersistedRead: (String) -> Boolean,
    private val scan: suspend (String, suspend (FolderScanProgress) -> Unit) -> FolderScanOutcome,
    private val createPlaylist: suspend (String, Map<String, String>, List<Song>) -> LocalPlaylist?,
    private val now: () -> Long = System::currentTimeMillis,
) : ImportFlowPort {
    override suspend fun runImportFlow(
        request: ImportFlowRequest,
        onUpdate: (ImportFlowUpdate) -> Unit,
    ): ImportFlowResult {
        if (request.flowId != ImportFlowIds.FOLDER_PLAYLIST) {
            return ImportFlowResult(ImportFlowPhaseUi.Failed, "当前版本不支持此导入方式", actionLabel = null)
        }
        onUpdate(
            folderUpdate(
                scanState = ImportStepStateUi.Pending,
                tagsState = ImportStepStateUi.Pending,
                adaptState = ImportStepStateUi.Pending,
                detail = "请选择要扫描的设备文件夹",
            ),
        )
        return when (val picked = picker()) {
            FolderPickResult.Cancelled -> {
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.Cancelled,
                    message = "已取消选择文件夹，未创建歌单",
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
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.Failed,
                    message = picked.message,
                    actionLabel = "重试",
                )
            }

            is FolderPickResult.Picked -> {
                importPicked(picked.treeUri, onUpdate)
            }
        }
    }

    private suspend fun importPicked(
        treeUri: String,
        onUpdate: (ImportFlowUpdate) -> Unit,
    ): ImportFlowResult {
        if (!SafTreeUris.isTreeUri(treeUri) || !hasPersistedRead(treeUri)) {
            return ImportFlowResult(
                phase = ImportFlowPhaseUi.PermissionRequired,
                message = "文件夹授权已失效或不可用，请重新选择文件夹并允许访问",
                actionLabel = "重新选择文件夹",
            )
        }
        onUpdate(
            folderUpdate(
                scanState = ImportStepStateUi.Active,
                scanDetail = "正在遍历文件夹…",
                tagsState = ImportStepStateUi.Pending,
                adaptState = ImportStepStateUi.Pending,
                detail = "正在扫描文件夹",
            ),
        )
        val outcome =
            try {
                scan(treeUri) { progress ->
                    when (progress.stage) {
                        FolderScanStage.SCANNING_FILES -> {
                            onUpdate(
                                folderUpdate(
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
                                folderUpdate(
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
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                onUpdate(
                    folderUpdate(
                        scanState = ImportStepStateUi.Failed,
                        scanDetail = "扫描失败",
                        tagsState = ImportStepStateUi.Pending,
                        adaptState = ImportStepStateUi.Pending,
                        detail = "扫描文件夹失败",
                    ),
                )
                return ImportFlowResult(
                    phase = ImportFlowPhaseUi.Failed,
                    message = "扫描文件夹失败：${error.message?.takeIf { it.isNotBlank() } ?: "未知错误"}",
                    actionLabel = "重试",
                )
            }
        val songs = outcome.songs
        val skipped = outcome.scan.skippedNonAudio + outcome.scan.skippedUnreadable
        if (songs.isEmpty()) {
            onUpdate(
                folderUpdate(
                    scanState = ImportStepStateUi.Done,
                    scanDetail = emptyScanDetail(skipped),
                    tagsState = ImportStepStateUi.Done,
                    tagsDetail = "没有可读取的音频",
                    adaptState = ImportStepStateUi.Pending,
                    detail = "扫描完成",
                ),
            )
            val skippedNote = if (skipped > 0) "（已跳过 $skipped 项非音频或不可读内容）" else ""
            return ImportFlowResult(
                phase = ImportFlowPhaseUi.Empty,
                message = "所选文件夹中没有找到支持的音频文件$skippedNote",
                actionLabel = "重新选择文件夹",
            )
        }
        val metadata =
            folderPlaylistMetadata(
                treeUri = treeUri,
                total = songs.size,
                skipped = skipped,
                nowMs = now(),
                stamps = TrackFileStamps.ofEntries(outcome.scan.entries),
            )
        val created =
            try {
                createPlaylist(SafTreeDisplayName.fromTreeUri(treeUri), metadata, songs)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
        val trackCount = songs.size
        onUpdate(
            folderUpdate(
                scanState = ImportStepStateUi.Done,
                scanDetail = scanDetail(trackCount, skipped, outcome.scan.truncated),
                tagsState = ImportStepStateUi.Done,
                tagsDetail = tagsDetail(trackCount, outcome.tagFailures),
                adaptState = ImportStepStateUi.Pending,
                adaptDetail = "将在后台适配歌曲信息",
                detail = "扫描完成",
                done = trackCount,
                total = trackCount,
            ),
        )
        if (created == null) {
            return ImportFlowResult(
                phase = ImportFlowPhaseUi.Failed,
                message = "创建文件夹歌单失败，请稍后重试",
                actionLabel = "重试",
            )
        }
        val truncatedNote = if (outcome.scan.truncated) "；文件夹内容超过扫描上限，其余条目已跳过" else ""
        return ImportFlowResult(
            phase = ImportFlowPhaseUi.Completed,
            message = "已创建歌单《${created.name}》，共 $trackCount 首歌曲$truncatedNote",
            actionLabel = "完成",
            playlistId = created.id,
        )
    }

    private fun folderUpdate(
        scanState: ImportStepStateUi,
        scanDetail: String = "",
        tagsState: ImportStepStateUi,
        tagsDetail: String = "",
        adaptState: ImportStepStateUi,
        adaptDetail: String = "",
        detail: String,
        done: Int = 0,
        total: Int = 0,
    ): ImportFlowUpdate =
        folderFlowUpdate(
            title = FolderImportSteps.TITLE,
            scanState = scanState,
            scanDetail = scanDetail,
            tagsState = tagsState,
            tagsDetail = tagsDetail,
            adaptState = adaptState,
            adaptDetail = adaptDetail,
            detail = detail,
            done = done,
            total = total,
        )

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
}
