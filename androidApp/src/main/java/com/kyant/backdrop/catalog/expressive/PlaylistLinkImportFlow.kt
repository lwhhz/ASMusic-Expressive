package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.port.ImportFlowArguments
import com.asmusic.expressive.ui.port.ImportFlowIds
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowPort
import com.asmusic.expressive.ui.port.ImportFlowRequest
import com.asmusic.expressive.ui.port.ImportFlowResult
import com.asmusic.expressive.ui.port.ImportFlowSpec
import com.asmusic.expressive.ui.port.ImportFlowUpdate
import com.asmusic.expressive.ui.port.ImportInputRecognitionUi
import com.asmusic.expressive.ui.port.ImportInputSpecUi
import com.asmusic.expressive.ui.port.ImportResultItemUi
import com.asmusic.expressive.ui.port.ImportResultSpecUi
import com.asmusic.expressive.ui.port.ImportResultUi
import com.asmusic.expressive.ui.port.ImportSaveRequestUi
import com.asmusic.expressive.ui.port.ImportStepStateUi
import com.asmusic.expressive.ui.port.ImportStepUi
import com.asmusic.expressive.ui.port.ImportedPlaylistMeta
import com.asmusic.expressive.ui.port.InteractiveImportFlowPort
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylistOrigin
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey
import kotlinx.coroutines.CancellationException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal typealias LinkPlaylistCreator = suspend (
    name: String,
    coverUrl: String?,
    originId: String,
    metadata: Map<String, String>,
    songs: List<Song>,
) -> LocalPlaylist?

internal typealias LinkPlaylistLoader = suspend (playlistId: String) -> LocalPlaylist?

internal typealias LinkPlaylistReplacer = suspend (
    playlistId: String,
    songs: List<Song>,
    metadata: Map<String, String>,
) -> Boolean

/**
 * 歌单链接导入主流程：实时识别 → 解析链接 → 批量匹配 → 结果确认 → 保存为本地歌单。
 * 解析器与匹配源都来自各自注册表，本流程不按平台枚举分支；平台名与歌单标题只随解析结果透传。
 */
internal class PlaylistLinkImportFlow(
    private val identify: (String) -> PlaylistLinkIdentity,
    private val resolve: suspend (String) -> PlaylistResolveResult,
    private val matcher: PlaylistTrackBatchMatcher,
    private val createPlaylist: LinkPlaylistCreator,
    private val loadPlaylist: LinkPlaylistLoader = { null },
    private val replacePlaylist: LinkPlaylistReplacer = { _, _, _ -> false },
    private val now: () -> Long = System::currentTimeMillis,
    private val newToken: () -> String = { UUID.randomUUID().toString() },
) : ImportFlowPort,
    InteractiveImportFlowPort {
    private data class CachedResolved(
        val result: PlaylistResolveResult.Success,
        val storedAt: Long,
    )

    private data class PendingImport(
        val token: String,
        val playlist: SourcePlaylist,
        val matchedSongs: List<Song>,
        val lowConfidenceCount: Int,
        val unmatchedCount: Int,
        val unmatchedSummary: String,
        val pendingEntries: List<SourcePlaylistEntry>,
        val importedAt: Long,
    )

    private val resolvedCache = ConcurrentHashMap<String, CachedResolved>()
    private val pendingLock = Any()

    @Volatile
    private var pendingResult: PendingImport? = null

    override fun flowSpecFor(request: ImportFlowRequest): ImportFlowSpec? =
        when (request.flowId) {
            ImportFlowIds.PLAYLIST_LINK_IMPORT -> LINK_IMPORT_SPEC
            ImportFlowIds.PLAYLIST_LINK_REMATCH -> REMATCH_SPEC
            else -> null
        }

    override suspend fun inspectInput(
        request: ImportFlowRequest,
        text: String,
    ): ImportInputRecognitionUi {
        if (request.flowId != ImportFlowIds.PLAYLIST_LINK_IMPORT) return ImportInputRecognitionUi()
        val clean = text.trim()
        if (clean.isEmpty()) return ImportInputRecognitionUi()
        return when (val extracted = PlaylistLinkExtractor.extract(clean)) {
            PlaylistLinkExtraction.Missing -> ImportInputRecognitionUi()
            is PlaylistLinkExtraction.Rejected -> ImportInputRecognitionUi(error = extracted.message)
            is PlaylistLinkExtraction.Found -> inspectSupportedInput(clean)
        }
    }

    private suspend fun inspectSupportedInput(clean: String): ImportInputRecognitionUi =
        when (val identity = identify(clean)) {
            is PlaylistLinkIdentity.Invalid -> {
                ImportInputRecognitionUi()
            }

            is PlaylistLinkIdentity.Unsupported -> {
                ImportInputRecognitionUi(error = identity.message)
            }

            is PlaylistLinkIdentity.Supported -> {
                val resolved =
                    try {
                        resolveCached(clean)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        return ImportInputRecognitionUi(error = RESOLVE_FAILED_MESSAGE)
                    }
                when (resolved) {
                    is PlaylistResolveResult.Success -> {
                        ImportInputRecognitionUi(
                            recognized = true,
                            platformName =
                                resolved.playlist.platformName
                                    .trim()
                                    .ifBlank { identity.platformName },
                            playlistTitle = resolved.playlist.title.trim(),
                        )
                    }

                    is PlaylistResolveResult.Unsupported -> {
                        ImportInputRecognitionUi(error = resolved.message)
                    }

                    is PlaylistResolveResult.Failed -> {
                        ImportInputRecognitionUi(error = resolved.message)
                    }
                }
            }
        }

    override suspend fun runImportFlow(
        request: ImportFlowRequest,
        onUpdate: (ImportFlowUpdate) -> Unit,
    ): ImportFlowResult {
        if (request.flowId == ImportFlowIds.PLAYLIST_LINK_REMATCH) return runRematchImport(request, onUpdate)
        if (request.flowId != ImportFlowIds.PLAYLIST_LINK_IMPORT) {
            return ImportFlowResult(
                phase = ImportFlowPhaseUi.Failed,
                message = "当前版本不支持此操作",
                actionLabel = null,
            )
        }
        val inputKey = LINK_IMPORT_SPEC.input?.inputArgumentKey ?: return inputFailure("请先粘贴歌单分享链接")
        val inputText = request.arguments[inputKey].orEmpty().trim()
        if (inputText.isEmpty()) return inputFailure("请先粘贴歌单分享链接")

        synchronized(pendingLock) { pendingResult = null }
        onUpdate(
            linkProgressUpdate(
                parseState = ImportStepStateUi.Active,
                parseDetail = "正在解析歌单链接…",
                matchState = ImportStepStateUi.Pending,
                doneState = ImportStepStateUi.Pending,
                detail = "正在解析歌单链接",
            ),
        )
        val resolved =
            try {
                resolveCached(inputText)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                return inputFailure(RESOLVE_FAILED_MESSAGE)
            }
        val playlist =
            when (resolved) {
                is PlaylistResolveResult.Success -> resolved.playlist
                is PlaylistResolveResult.Unsupported -> return inputFailure(resolved.message)
                is PlaylistResolveResult.Failed -> return inputFailure(resolved.message)
            }
        if (playlist.entries.isEmpty()) return inputFailure(EMPTY_PLAYLIST_MESSAGE)

        val total = playlist.entries.size
        val parseDetail = parseDetailOf(playlist)
        onUpdate(
            linkProgressUpdate(
                parseState = ImportStepStateUi.Done,
                parseDetail = parseDetail,
                matchState = ImportStepStateUi.Active,
                matchDetail = "正在匹配 0 / $total 首…",
                doneState = ImportStepStateUi.Pending,
                done = 0,
                total = total,
                detail = "正在匹配 0 / $total 首",
            ),
        )
        val items =
            try {
                matcher.matchAll(playlist.entries, playlist.platform) { completed, matchTotal ->
                    val finished = completed >= matchTotal
                    val matchDetail = if (finished) "已匹配 $completed / $matchTotal 首" else "正在匹配 $completed / $matchTotal 首…"
                    onUpdate(
                        linkProgressUpdate(
                            parseState = ImportStepStateUi.Done,
                            parseDetail = parseDetail,
                            matchState = if (finished) ImportStepStateUi.Done else ImportStepStateUi.Active,
                            matchDetail = matchDetail,
                            doneState = ImportStepStateUi.Pending,
                            done = completed,
                            total = matchTotal,
                            detail = matchDetail,
                        ),
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                return ImportFlowResult(
                    phase = ImportFlowPhaseUi.Failed,
                    message = MATCH_FAILED_MESSAGE,
                    actionLabel = "重试",
                )
            }

        val matchedItems = items.filter { it.status == PlaylistTrackMatchStatus.MATCHED }
        val lowItems = items.filter { it.status == PlaylistTrackMatchStatus.LOW_CONFIDENCE }
        val unmatchedItems = items.filter { it.status == PlaylistTrackMatchStatus.UNMATCHED }
        val matchedSongs = matchedItems.mapNotNull { it.candidate?.toSong() }.distinctBy { it.platformKey }
        val suggestedTitle = suggestedTitleOf(playlist, matchedItems)
        val sourceUrl =
            playlist.sourceUrl.trim().ifBlank {
                (identify(inputText) as? PlaylistLinkIdentity.Supported)?.url?.raw.orEmpty()
            }
        val pending =
            PendingImport(
                token = newToken().trim().ifBlank { UUID.randomUUID().toString() },
                playlist = playlist.copy(sourceUrl = sourceUrl),
                matchedSongs = matchedSongs,
                lowConfidenceCount = lowItems.size,
                unmatchedCount = unmatchedItems.size,
                unmatchedSummary = summarizeSkipped(items),
                pendingEntries = items.filter { it.status != PlaylistTrackMatchStatus.MATCHED }.map { it.entry },
                importedAt = now(),
            )
        synchronized(pendingLock) { pendingResult = pending }

        val doneDetail = "已匹配 ${matchedItems.size} 首，低信度跳过 ${lowItems.size} 首，未匹配 ${unmatchedItems.size} 首"
        onUpdate(
            linkProgressUpdate(
                parseState = ImportStepStateUi.Done,
                parseDetail = parseDetail,
                matchState = ImportStepStateUi.Done,
                matchDetail = "已匹配 ${matchedItems.size} / $total 首",
                doneState = ImportStepStateUi.Done,
                doneDetail = doneDetail,
                done = total,
                total = total,
                detail = "匹配完成：$doneDetail",
            ),
        )
        val result =
            ImportResultUi(
                token = pending.token,
                suggestedTitle = suggestedTitle,
                matched = matchedItems.map(::matchedItemUi),
                lowConfidence = lowItems.map(::lowConfidenceItemUi),
                unmatched = unmatchedItems.map(::unmatchedItemUi),
                note = resultNote(playlist),
            )
        if (matchedSongs.isEmpty()) {
            return ImportFlowResult(
                phase = ImportFlowPhaseUi.Empty,
                message = "没有匹配到可播放的歌曲，未创建歌单",
                actionLabel = null,
                result = result,
            )
        }
        return ImportFlowResult(
            phase = ImportFlowPhaseUi.Completed,
            message = "匹配完成：已匹配 ${matchedItems.size} 首",
            actionLabel = null,
            result = result,
        )
    }

    override suspend fun saveImportResult(request: ImportSaveRequestUi): ImportFlowResult {
        if (request.flowId != ImportFlowIds.PLAYLIST_LINK_IMPORT) {
            return ImportFlowResult(
                phase = ImportFlowPhaseUi.Failed,
                message = "当前版本不支持保存导入结果",
                actionLabel = null,
            )
        }
        val title = request.playlistTitle.trim()
        if (title.isEmpty()) return saveFailure("歌单名称不能为空")
        val pending = pendingResult
        if (pending == null || request.resultToken.isBlank() || pending.token != request.resultToken) {
            return saveFailure("导入结果已失效，请重新匹配后再保存")
        }
        val songs = pending.matchedSongs.distinctBy { it.platformKey }
        if (songs.isEmpty()) return saveFailure("没有匹配到可播放的歌曲，无法创建空歌单")
        val created =
            try {
                createPlaylist(
                    title,
                    pending.playlist.coverUrl
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() },
                    LocalPlaylistOrigin.IMPORTED,
                    importedMetadata(pending, title),
                    songs,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                return saveFailure(SAVE_FAILED_MESSAGE)
            } ?: return saveFailure(SAVE_FAILED_MESSAGE)
        synchronized(pendingLock) {
            if (pendingResult?.token == request.resultToken) pendingResult = null
        }
        val savedName = created.name.trim().ifBlank { title }
        return ImportFlowResult(
            phase = ImportFlowPhaseUi.Completed,
            message = "已创建本地歌单《$savedName》，共 ${songs.size} 首歌曲",
            actionLabel = "完成",
            playlistId = created.id,
        )
    }

    /** 读取已导入歌单保存的未匹配源曲目，重新匹配并把新命中的歌曲按源顺序追加到原歌单。 */
    private suspend fun runRematchImport(
        request: ImportFlowRequest,
        onUpdate: (ImportFlowUpdate) -> Unit,
    ): ImportFlowResult {
        val playlistId = request.arguments[ImportFlowArguments.PLAYLIST_ID].orEmpty().trim()
        if (playlistId.isEmpty()) return rematchFailure("缺少歌单信息，无法重新匹配")
        val existing =
            try {
                loadPlaylist(playlistId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                null
            } ?: return rematchFailure("歌单不存在或已删除")
        val metadata = existing.metadata
        val pendingEntries = ImportedPlaylistPendingEntries.decode(metadata[ImportedPlaylistMeta.KEY_PENDING_ENTRIES])
        if (pendingEntries.isEmpty()) {
            onUpdate(
                rematchProgressUpdate(
                    loadState = ImportStepStateUi.Done,
                    loadDetail = "没有待匹配曲目",
                    matchState = ImportStepStateUi.Skipped,
                    saveState = ImportStepStateUi.Skipped,
                    done = 0,
                    total = 0,
                    detail = "没有需要重新匹配的歌曲",
                ),
            )
            return ImportFlowResult(
                phase = ImportFlowPhaseUi.Completed,
                message = "没有需要重新匹配的歌曲",
                actionLabel = "完成",
            )
        }
        val total = pendingEntries.size
        onUpdate(
            rematchProgressUpdate(
                loadState = ImportStepStateUi.Done,
                loadDetail = "待重新匹配 $total 首",
                matchState = ImportStepStateUi.Active,
                matchDetail = "正在匹配 0 / $total 首…",
                saveState = ImportStepStateUi.Pending,
                done = 0,
                total = total,
                detail = "正在匹配 0 / $total 首",
            ),
        )
        val platform = metadata[ImportedPlaylistMeta.KEY_SOURCE_PLATFORM].orEmpty().trim()
        val items =
            try {
                matcher.matchAll(pendingEntries, platform) { completed, matchTotal ->
                    val finished = completed >= matchTotal
                    val matchDetail = if (finished) "已匹配 $completed / $matchTotal 首" else "正在匹配 $completed / $matchTotal 首…"
                    onUpdate(
                        rematchProgressUpdate(
                            loadState = ImportStepStateUi.Done,
                            loadDetail = "待重新匹配 $total 首",
                            matchState = if (finished) ImportStepStateUi.Done else ImportStepStateUi.Active,
                            matchDetail = matchDetail,
                            saveState = ImportStepStateUi.Pending,
                            done = completed,
                            total = matchTotal,
                            detail = matchDetail,
                        ),
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                return ImportFlowResult(
                    phase = ImportFlowPhaseUi.Failed,
                    message = MATCH_FAILED_MESSAGE,
                    actionLabel = "重试",
                )
            }

        val existingSongs = existing.songs.distinctBy { it.platformKey }
        val existingKeys = existingSongs.mapTo(mutableSetOf()) { it.platformKey }
        val newSongs =
            items
                .filter { it.status == PlaylistTrackMatchStatus.MATCHED }
                .mapNotNull { it.candidate?.toSong() }
                .filter { existingKeys.add(it.platformKey) }
        val mergedSongs = existingSongs + newSongs
        val remaining = items.filter { it.status != PlaylistTrackMatchStatus.MATCHED }
        val lowCount = items.count { it.status == PlaylistTrackMatchStatus.LOW_CONFIDENCE }
        val unmatchedCount = items.count { it.status == PlaylistTrackMatchStatus.UNMATCHED }
        val summary = if (remaining.isEmpty()) "无未匹配歌曲" else summarizeSkipped(items)
        val updatedAt = now()
        val updatedMetadata =
            buildMap {
                putAll(metadata)
                put(ImportedPlaylistMeta.KEY_MATCHED_COUNT, mergedSongs.size.toString())
                put(ImportedPlaylistMeta.KEY_LOW_CONFIDENCE_COUNT, lowCount.toString())
                put(ImportedPlaylistMeta.KEY_UNMATCHED_COUNT, unmatchedCount.toString())
                put(ImportedPlaylistMeta.KEY_UNMATCHED_SUMMARY, summary)
                put(ImportedPlaylistMeta.KEY_LAST_REMATCH_AT, updatedAt.toString())
                if (platform.isNotEmpty()) put(ImportedPlaylistMeta.KEY_SOURCE_PLATFORM, platform)
                val encodedPending = ImportedPlaylistPendingEntries.encode(remaining.map { it.entry })
                if (encodedPending.isEmpty()) {
                    remove(ImportedPlaylistMeta.KEY_PENDING_ENTRIES)
                } else {
                    put(ImportedPlaylistMeta.KEY_PENDING_ENTRIES, encodedPending)
                }
            }
        val pendingMatchedCount = items.count { it.status == PlaylistTrackMatchStatus.MATCHED }
        val saveDetail =
            if (newSongs.isEmpty()) "无新增歌曲" else "新增 ${newSongs.size} 首，歌单共 ${mergedSongs.size} 首"
        onUpdate(
            rematchProgressUpdate(
                loadState = ImportStepStateUi.Done,
                loadDetail = "待重新匹配 $total 首",
                matchState = ImportStepStateUi.Done,
                matchDetail = "已匹配 $pendingMatchedCount / $total 首",
                saveState = ImportStepStateUi.Active,
                saveDetail = "正在写入歌单…",
                done = total,
                total = total,
                detail = "正在更新歌单",
            ),
        )
        val saved =
            try {
                replacePlaylist(playlistId, mergedSongs, updatedMetadata)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                false
            }
        if (!saved) {
            return ImportFlowResult(
                phase = ImportFlowPhaseUi.Failed,
                message = "更新歌单失败，请稍后重试",
                actionLabel = "重试",
            )
        }
        onUpdate(
            rematchProgressUpdate(
                loadState = ImportStepStateUi.Done,
                loadDetail = "待重新匹配 $total 首",
                matchState = ImportStepStateUi.Done,
                matchDetail = "已匹配 $pendingMatchedCount / $total 首",
                saveState = ImportStepStateUi.Done,
                saveDetail = saveDetail,
                done = total,
                total = total,
                detail = "重新匹配完成：$saveDetail",
            ),
        )
        val message =
            when {
                newSongs.isNotEmpty() && remaining.isEmpty() -> "已新增 ${newSongs.size} 首歌曲，所有曲目均已匹配"
                newSongs.isNotEmpty() -> "已新增 ${newSongs.size} 首歌曲，仍有 ${remaining.size} 首未匹配"
                remaining.isNotEmpty() -> "未匹配到新的歌曲，仍有 ${remaining.size} 首未匹配"
                else -> "没有新的可匹配歌曲"
            }
        return ImportFlowResult(
            phase = ImportFlowPhaseUi.Completed,
            message = message,
            actionLabel = "完成",
            playlistId = existing.id,
        )
    }

    private fun rematchProgressUpdate(
        loadState: ImportStepStateUi,
        loadDetail: String = "",
        matchState: ImportStepStateUi,
        matchDetail: String = "",
        saveState: ImportStepStateUi,
        saveDetail: String = "",
        done: Int = 0,
        total: Int = 0,
        detail: String = "",
    ): ImportFlowUpdate =
        ImportFlowUpdate(
            title = REMATCH_TITLE,
            steps =
                listOf(
                    ImportStepUi(STEP_REMATCH_LOAD, "读取歌单", loadState, loadDetail),
                    ImportStepUi(STEP_MATCH, "匹配歌曲", matchState, matchDetail),
                    ImportStepUi(STEP_REMATCH_SAVE, "写入歌单", saveState, saveDetail),
                ),
            done = done,
            total = total,
            detail = detail,
        )

    private fun rematchFailure(message: String): ImportFlowResult =
        ImportFlowResult(
            phase = ImportFlowPhaseUi.Failed,
            message = message,
            actionLabel = null,
        )

    private suspend fun resolveCached(text: String): PlaylistResolveResult {
        val identity = identify(text) as? PlaylistLinkIdentity.Supported
        val cacheKey = identity?.url?.raw
        val timestamp = now()
        if (cacheKey != null) {
            val cached = resolvedCache[cacheKey]
            if (cached != null && timestamp >= cached.storedAt && timestamp - cached.storedAt <= RESOLVE_CACHE_TTL_MS) {
                return cached.result
            }
        }
        val result = resolve(text)
        if (cacheKey != null && result is PlaylistResolveResult.Success) {
            if (resolvedCache.size >= MAX_RESOLVE_CACHE_ENTRIES) resolvedCache.clear()
            resolvedCache[cacheKey] = CachedResolved(result, timestamp)
        }
        return result
    }

    private fun linkProgressUpdate(
        parseState: ImportStepStateUi,
        parseDetail: String = "",
        matchState: ImportStepStateUi,
        matchDetail: String = "",
        doneState: ImportStepStateUi,
        doneDetail: String = "",
        done: Int = 0,
        total: Int = 0,
        detail: String = "",
    ): ImportFlowUpdate =
        ImportFlowUpdate(
            title = LINK_IMPORT_TITLE,
            steps =
                listOf(
                    ImportStepUi(STEP_PARSE, "解析链接", parseState, parseDetail),
                    ImportStepUi(STEP_MATCH, "匹配歌曲", matchState, matchDetail),
                    ImportStepUi(STEP_DONE, "完成", doneState, doneDetail),
                ),
            done = done,
            total = total,
            detail = detail,
        )

    private fun inputFailure(message: String): ImportFlowResult {
        val clean = message.trim().ifBlank { RESOLVE_FAILED_MESSAGE }
        return ImportFlowResult(
            phase = ImportFlowPhaseUi.Failed,
            message = clean,
            actionLabel = null,
            inputError = clean,
        )
    }

    private fun saveFailure(message: String): ImportFlowResult =
        ImportFlowResult(phase = ImportFlowPhaseUi.Failed, message = message, actionLabel = null)

    private fun parseDetailOf(playlist: SourcePlaylist): String =
        buildString {
            append(playlist.platformName.trim().ifBlank { playlist.platform })
            playlist.title
                .trim()
                .takeIf { it.isNotEmpty() }
                ?.let { append(" · 《").append(it).append("》") }
            append(" · 共 ").append(playlist.entries.size).append(" 首")
            if (playlist.truncated) append("（仅读取前 ${playlist.entries.size} 首）")
        }

    private fun suggestedTitleOf(
        playlist: SourcePlaylist,
        matchedItems: List<PlaylistTrackMatchItem>,
    ): String =
        playlist.title.trim().takeIf { it.isNotEmpty() }
            ?: matchedItems
                .firstOrNull()
                ?.candidate
                ?.name
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            ?: playlist.entries
                .firstOrNull()
                ?.title
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            ?: "导入歌单"

    private fun resultNote(playlist: SourcePlaylist): String =
        buildString {
            append("来源：").append(playlist.platformName.trim().ifBlank { playlist.platform })
            playlist.title
                .trim()
                .takeIf { it.isNotEmpty() }
                ?.let { append(" · 原歌单《").append(it).append("》") }
            append(" · 共 ").append(playlist.entries.size).append(" 首")
            if (playlist.truncated) append(" · 歌单较长，仅读取首批 ").append(playlist.entries.size).append(" 首")
        }

    private fun matchedItemUi(item: PlaylistTrackMatchItem): ImportResultItemUi {
        val candidate = item.candidate
        val reasons = reasonsLabel(item.match)
        val detail = listOfNotNull(candidate?.platform?.label?.takeIf { it.isNotBlank() }, reasons.ifBlank { "高可信" }).joinToString(" · ")
        return ImportResultItemUi(
            title = candidate?.name?.trim()?.takeIf { it.isNotEmpty() } ?: item.entry.title,
            artist = candidate?.artist?.trim()?.takeIf { it.isNotEmpty() } ?: sourceArtist(item),
            detail = detail,
        )
    }

    private fun lowConfidenceItemUi(item: PlaylistTrackMatchItem): ImportResultItemUi {
        val candidate = item.candidate
        val reasons = reasonsLabel(item.match)
        val detail =
            buildString {
                append(item.message?.trim()?.takeIf { it.isNotEmpty() } ?: "匹配可信度不足，未自动采用")
                if (reasons.isNotEmpty()) append("（").append(reasons).append("）")
                val candidateText =
                    listOfNotNull(
                        candidate?.name?.trim()?.takeIf { it.isNotEmpty() && it != item.entry.title },
                        candidate?.artist?.trim()?.takeIf { it.isNotEmpty() },
                    ).joinToString(" - ")
                if (candidateText.isNotEmpty()) append(" · 候选：").append(candidateText)
            }
        return ImportResultItemUi(
            title = item.entry.title,
            artist = sourceArtist(item),
            detail = detail,
        )
    }

    private fun unmatchedItemUi(item: PlaylistTrackMatchItem): ImportResultItemUi =
        ImportResultItemUi(
            title = item.entry.title,
            artist = sourceArtist(item),
            detail = item.message?.trim()?.takeIf { it.isNotEmpty() } ?: item.reason?.label ?: "未找到匹配歌曲",
        )

    private fun reasonsLabel(match: TrackMetadataMatch?): String =
        match
            ?.reasons
            ?.take(MAX_REASON_LABELS)
            ?.joinToString(" · ") { it.label }
            .orEmpty()

    private fun sourceArtist(item: PlaylistTrackMatchItem): String = item.entry.artists.joinToString(" / ")

    private fun summarizeSkipped(items: List<PlaylistTrackMatchItem>): String {
        val lowCount = items.count { it.status == PlaylistTrackMatchStatus.LOW_CONFIDENCE }
        val unmatchedCount = items.count { it.status == PlaylistTrackMatchStatus.UNMATCHED }
        val skipped = items.filter { it.status != PlaylistTrackMatchStatus.MATCHED }
        if (skipped.isEmpty()) return "无未匹配歌曲"
        val listed =
            skipped.take(MAX_SUMMARY_ITEMS).joinToString("；") { item ->
                val title =
                    item.entry.title
                        .trim()
                        .ifBlank { "未知歌曲" }
                val reason =
                    when (item.status) {
                        PlaylistTrackMatchStatus.LOW_CONFIDENCE -> {
                            item.message?.trim()?.takeIf { it.isNotEmpty() } ?: "匹配可信度不足，未自动采用"
                        }

                        PlaylistTrackMatchStatus.UNMATCHED -> {
                            item.message?.trim()?.takeIf { it.isNotEmpty() } ?: item.reason?.label ?: "未找到匹配歌曲"
                        }

                        PlaylistTrackMatchStatus.MATCHED -> {
                            ""
                        }
                    }
                "$title（$reason）"
            }
        val more = if (skipped.size > MAX_SUMMARY_ITEMS) "；等 ${skipped.size} 首" else ""
        return "低信度跳过 $lowCount 首，未匹配 $unmatchedCount 首：$listed$more"
    }

    private fun importedMetadata(
        pending: PendingImport,
        title: String,
    ): Map<String, String> =
        buildMap {
            pending.playlist.sourceUrl.trim().takeIf { it.isNotEmpty() }?.let {
                put(ImportedPlaylistMeta.KEY_SOURCE_URL, it)
            }
            put(ImportedPlaylistMeta.KEY_SOURCE_PLATFORM, pending.playlist.platform)
            val rawPlatformName = pending.playlist.platformName.trim()
            put(
                ImportedPlaylistMeta.KEY_SOURCE_PLATFORM_NAME,
                if (rawPlatformName.isEmpty()) pending.playlist.platform else rawPlatformName,
            )
            put(ImportedPlaylistMeta.KEY_SOURCE_PLAYLIST_ID, pending.playlist.playlistId)
            put(
                ImportedPlaylistMeta.KEY_SOURCE_PLAYLIST_TITLE,
                pending.playlist.title
                    .trim()
                    .ifBlank { title },
            )
            put(ImportedPlaylistMeta.KEY_IMPORTED_AT, pending.importedAt.toString())
            put(ImportedPlaylistMeta.KEY_MATCHED_COUNT, pending.matchedSongs.size.toString())
            put(ImportedPlaylistMeta.KEY_LOW_CONFIDENCE_COUNT, pending.lowConfidenceCount.toString())
            put(ImportedPlaylistMeta.KEY_UNMATCHED_COUNT, pending.unmatchedCount.toString())
            put(ImportedPlaylistMeta.KEY_UNMATCHED_SUMMARY, pending.unmatchedSummary)
            val pendingEntriesJson = ImportedPlaylistPendingEntries.encode(pending.pendingEntries)
            if (pendingEntriesJson.isNotEmpty()) {
                put(ImportedPlaylistMeta.KEY_PENDING_ENTRIES, pendingEntriesJson)
            }
            if (pending.playlist.truncated) put(ImportedPlaylistMeta.KEY_TRUNCATED, "true")
        }

    internal companion object {
        const val LINK_IMPORT_TITLE: String = "导入歌单链接"
        const val REMATCH_TITLE: String = "重新匹配未匹配项"
        const val STEP_PARSE: String = "link-parse"
        const val STEP_MATCH: String = "link-match"
        const val STEP_DONE: String = "link-done"
        const val STEP_REMATCH_LOAD: String = "rematch-load"
        const val STEP_REMATCH_SAVE: String = "rematch-save"

        private const val RESOLVE_CACHE_TTL_MS: Long = 2 * 60 * 1000L
        private const val MAX_RESOLVE_CACHE_ENTRIES: Int = 8
        private const val MAX_SUMMARY_ITEMS: Int = 12
        private const val MAX_REASON_LABELS: Int = 3

        private const val EMPTY_PLAYLIST_MESSAGE: String = "这个歌单里没有可导入的歌曲"
        private const val RESOLVE_FAILED_MESSAGE: String = "解析歌单失败，请检查网络后重试"
        private const val MATCH_FAILED_MESSAGE: String = "匹配歌曲失败，请稍后重试"
        private const val SAVE_FAILED_MESSAGE: String = "创建歌单失败，请稍后重试"

        private val LINK_IMPORT_SPEC: ImportFlowSpec =
            ImportFlowSpec(
                title = LINK_IMPORT_TITLE,
                input =
                    ImportInputSpecUi(
                        description =
                            "粘贴公开歌单分享链接或包含链接的分享文案，自动识别平台与歌单标题并匹配可播放歌曲；" +
                                "私密歌单、单曲链接与暂不支持的平台会给出提示。",
                        label = "歌单链接或分享文案",
                        placeholder = "粘贴歌单分享链接或包含链接的分享文案",
                        submitLabel = "解析并匹配",
                        emptyInputMessage = "请先粘贴歌单分享链接",
                    ),
                result = ImportResultSpecUi(),
            )

        private val REMATCH_SPEC: ImportFlowSpec =
            ImportFlowSpec(title = REMATCH_TITLE, input = null, result = ImportResultSpecUi())
    }
}
