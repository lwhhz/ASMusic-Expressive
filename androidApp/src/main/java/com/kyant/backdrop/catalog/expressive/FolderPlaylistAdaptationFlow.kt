package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.asmusic.expressive.ui.port.ImportFlowArguments
import com.asmusic.expressive.ui.port.ImportFlowIds
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowPort
import com.asmusic.expressive.ui.port.ImportFlowRequest
import com.asmusic.expressive.ui.port.ImportFlowResult
import com.asmusic.expressive.ui.port.ImportFlowUpdate
import com.asmusic.expressive.ui.port.ImportStepStateUi
import com.asmusic.expressive.ui.port.ImportStepUi
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import kotlinx.coroutines.CancellationException

internal object FolderAdaptationSteps {
    const val PREPARE = "prepare"
    const val MATCH = "match"
    const val APPLY = "apply"
    const val TITLE = "联网适配歌曲信息"
}

private fun adaptationFlowUpdate(
    prepareState: ImportStepStateUi,
    prepareDetail: String = "",
    matchState: ImportStepStateUi,
    matchDetail: String = "",
    applyState: ImportStepStateUi,
    applyDetail: String = "",
    detail: String,
    done: Int = 0,
    total: Int = 0,
): ImportFlowUpdate =
    ImportFlowUpdate(
        title = FolderAdaptationSteps.TITLE,
        steps =
            listOf(
                ImportStepUi(FolderAdaptationSteps.PREPARE, "准备本地曲目", prepareState, prepareDetail),
                ImportStepUi(FolderAdaptationSteps.MATCH, "联网匹配歌曲信息", matchState, matchDetail),
                ImportStepUi(FolderAdaptationSteps.APPLY, "写回歌单", applyState, applyDetail),
            ),
        done = done,
        total = total,
        detail = detail,
    )

/**
 * 手动「联网适配」流程：加载文件夹歌单 → 低并发联网匹配 → 高可信结果写回歌单。
 * 与扫描后的后台自动适配共用 [FolderPlaylistAdapter] 与指纹缓存；手动触发会忽略未匹配负缓存重新尝试。
 */
internal class FolderPlaylistAdaptationFlow(
    private val loadPlaylist: suspend (String) -> LocalPlaylist?,
    private val adapter: FolderPlaylistAdapter,
) : ImportFlowPort {
    override suspend fun runImportFlow(
        request: ImportFlowRequest,
        onUpdate: (ImportFlowUpdate) -> Unit,
    ): ImportFlowResult {
        if (request.flowId != ImportFlowIds.FOLDER_ADAPT) {
            return ImportFlowResult(ImportFlowPhaseUi.Failed, "当前版本不支持此操作", actionLabel = null)
        }
        val playlistId =
            request.arguments[ImportFlowArguments.PLAYLIST_ID]?.trim()?.takeIf { it.isNotBlank() }
                ?: return ImportFlowResult(ImportFlowPhaseUi.Failed, "缺少歌单信息，无法联网适配", actionLabel = null)
        val playlist =
            try {
                loadPlaylist(playlistId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                return ImportFlowResult(
                    ImportFlowPhaseUi.Failed,
                    "联网适配失败：${error.message?.takeIf { it.isNotBlank() } ?: "未知错误"}",
                    actionLabel = "重试",
                )
            } ?: return ImportFlowResult(ImportFlowPhaseUi.Failed, "本地歌单不存在或已被删除", actionLabel = null)
        val treeUri =
            FolderPlaylistMeta.treeUriOf(playlist.metadata)
                ?: return ImportFlowResult(ImportFlowPhaseUi.Failed, "歌单缺少文件夹信息，无法联网适配", actionLabel = null)
        val managedCount = playlist.songs.count { song -> FolderPlaylistAdapter.isManaged(song, treeUri) }
        onUpdate(
            adaptationFlowUpdate(
                prepareState = ImportStepStateUi.Active,
                prepareDetail = "正在准备本地曲目",
                matchState = ImportStepStateUi.Pending,
                applyState = ImportStepStateUi.Pending,
                detail = "正在准备本地曲目",
            ),
        )
        if (managedCount == 0) {
            val run = adapter.adaptPlaylist(playlist, forceFreshMisses = true)
            onUpdate(
                adaptationFlowUpdate(
                    prepareState = ImportStepStateUi.Done,
                    prepareDetail = "没有需要适配的本地歌曲",
                    matchState = ImportStepStateUi.Done,
                    matchDetail = "无需联网匹配",
                    applyState = ImportStepStateUi.Done,
                    applyDetail = "歌单保持不变",
                    detail = "适配完成",
                ),
            )
            return if (run.saved) {
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.Completed,
                    message = "歌单里没有需要联网适配的文件夹歌曲",
                    actionLabel = "完成",
                    playlistId = playlist.id,
                )
            } else {
                ImportFlowResult(ImportFlowPhaseUi.Failed, "保存适配结果失败，请稍后重试", actionLabel = "重试")
            }
        }
        onUpdate(
            adaptationFlowUpdate(
                prepareState = ImportStepStateUi.Done,
                prepareDetail = "共 $managedCount 首本地歌曲待适配",
                matchState = ImportStepStateUi.Active,
                matchDetail = "正在联网匹配歌曲信息…",
                applyState = ImportStepStateUi.Pending,
                detail = "正在联网匹配歌曲信息",
                total = managedCount,
            ),
        )
        val run =
            try {
                adapter.adaptPlaylist(playlist, forceFreshMisses = true) { done, total, matched ->
                    onUpdate(
                        adaptationFlowUpdate(
                            prepareState = ImportStepStateUi.Done,
                            prepareDetail = "共 $total 首本地歌曲待适配",
                            matchState = ImportStepStateUi.Active,
                            matchDetail = "已完成 $done/$total，匹配 $matched 首",
                            applyState = ImportStepStateUi.Pending,
                            detail = "正在联网匹配歌曲信息",
                            done = done,
                            total = total,
                        ),
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                onUpdate(
                    adaptationFlowUpdate(
                        prepareState = ImportStepStateUi.Done,
                        prepareDetail = "共 $managedCount 首本地歌曲待适配",
                        matchState = ImportStepStateUi.Failed,
                        matchDetail = "匹配失败",
                        applyState = ImportStepStateUi.Pending,
                        detail = "联网适配失败",
                    ),
                )
                return ImportFlowResult(
                    phase = ImportFlowPhaseUi.Failed,
                    message = "联网适配失败：${error.message?.takeIf { it.isNotBlank() } ?: "未知错误"}",
                    actionLabel = "重试",
                )
            }
        if (!run.saved) {
            onUpdate(
                adaptationFlowUpdate(
                    prepareState = ImportStepStateUi.Done,
                    prepareDetail = "共 ${run.outcome.total} 首本地歌曲待适配",
                    matchState = ImportStepStateUi.Done,
                    matchDetail = "已匹配 ${run.outcome.matched}/${run.outcome.total} 首",
                    applyState = ImportStepStateUi.Failed,
                    applyDetail = "保存歌单失败",
                    detail = "保存适配结果失败",
                    done = run.outcome.total,
                    total = run.outcome.total,
                ),
            )
            return ImportFlowResult(ImportFlowPhaseUi.Failed, "保存适配结果失败，请稍后重试", actionLabel = "重试")
        }
        val total = run.outcome.total
        val matched = run.outcome.matched
        onUpdate(
            adaptationFlowUpdate(
                prepareState = ImportStepStateUi.Done,
                prepareDetail = "共 $total 首本地歌曲待适配",
                matchState = ImportStepStateUi.Done,
                matchDetail = "已匹配 $matched/$total 首",
                applyState = ImportStepStateUi.Done,
                applyDetail = "已写回歌单",
                detail = "适配完成",
                done = total,
                total = total,
            ),
        )
        val message =
            if (matched == total) {
                "已完成联网适配《${playlist.name}》：$total/$total 首匹配成功"
            } else {
                "已完成联网适配《${playlist.name}》：$matched/$total 首匹配成功，其余保留本地信息"
            }
        return ImportFlowResult(
            phase = ImportFlowPhaseUi.Completed,
            message = message,
            actionLabel = "完成",
            playlistId = playlist.id,
        )
    }
}
