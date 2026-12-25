package com.kyant.backdrop.catalog.expressive

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** 把解析得到的源歌单条目转换为共享匹配器的查询输入。 */
internal fun SourcePlaylistEntry.toTrackMetadataQuery(sourcePlatform: String): TrackMetadataQuery =
    TrackMetadataQuery(
        name = title,
        artist = artists.joinToString(" / "),
        album = album.orEmpty(),
        durationMs = durationMs ?: 0L,
        artists = artists,
        isrc = isrc.orEmpty(),
        sourcePlatform = sourcePlatform,
        sourceTrackId = platformTrackId.orEmpty(),
    )

internal enum class PlaylistTrackMatchStatus {
    /** 高可信匹配，可自动写入歌单。 */
    MATCHED,

    /** 存在候选但可信度不足，结果页展示为“低信度跳过”。 */
    LOW_CONFIDENCE,

    /** 无可用候选、版本/主歌手/时长冲突或超时失败。 */
    UNMATCHED,
}

/** 批量匹配结果中的一条记录，始终按源歌单顺序排列；[match] 在未匹配时为 null。 */
internal data class PlaylistTrackMatchItem(
    val index: Int,
    val entry: SourcePlaylistEntry,
    val status: PlaylistTrackMatchStatus,
    val match: TrackMetadataMatch? = null,
    val reason: TrackMatchReason? = null,
    val message: String? = null,
    val duplicateOfIndex: Int? = null,
) {
    val candidate: TrackMetadataCandidate? get() = match?.candidate
}

/**
 * 歌单导入的批量匹配器：限制并发、为单曲设置超时、支持整单取消与进度回调，
 * 并在结果中按候选 `platform + sourceId` 去重，保留源歌单顺序。
 */
internal class PlaylistTrackBatchMatcher(
    private val matcher: TrackMetadataMatcher,
    private val maxConcurrency: Int = DEFAULT_CONCURRENCY,
    private val perTrackTimeoutMs: Long = DEFAULT_PER_TRACK_TIMEOUT_MS,
) {
    suspend fun matchAll(
        entries: List<SourcePlaylistEntry>,
        sourcePlatform: String,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): List<PlaylistTrackMatchItem> {
        if (entries.isEmpty()) return emptyList()
        val total = entries.size
        val semaphore = Semaphore(maxConcurrency.coerceIn(1, MAX_CONCURRENCY))
        val progressMutex = Mutex()
        var completed = 0
        val rawItems =
            coroutineScope {
                entries
                    .mapIndexed { index, entry ->
                        async {
                            val outcome =
                                semaphore.withPermit {
                                    try {
                                        withTimeoutOrNull(perTrackTimeoutMs.coerceAtLeast(1L)) {
                                            matcher.matchOutcome(entry.toTrackMetadataQuery(sourcePlatform))
                                        } ?: TrackMatchOutcome.Unmatched(
                                            reason = TrackMatchReason.TIMEOUT,
                                            message = "匹配超时，请稍后重试",
                                        )
                                    } catch (cancellation: CancellationException) {
                                        throw cancellation
                                    } catch (error: Throwable) {
                                        TrackMatchOutcome.Unmatched(
                                            reason = TrackMatchReason.SOURCE_ERROR,
                                            message = "曲库查询失败：${error.message ?: "未知错误"}",
                                        )
                                    }
                                }
                            progressMutex.withLock {
                                completed += 1
                                onProgress(completed, total)
                            }
                            outcome.toItem(index, entry)
                        }
                    }.awaitAll()
            }
        return dedupeMatched(rawItems)
    }

    private fun TrackMatchOutcome.toItem(
        index: Int,
        entry: SourcePlaylistEntry,
    ): PlaylistTrackMatchItem =
        when (this) {
            is TrackMatchOutcome.Matched -> {
                PlaylistTrackMatchItem(
                    index = index,
                    entry = entry,
                    status = PlaylistTrackMatchStatus.MATCHED,
                    match = match,
                    reason = match.reasons.firstOrNull(),
                )
            }

            is TrackMatchOutcome.LowConfidence -> {
                PlaylistTrackMatchItem(
                    index = index,
                    entry = entry,
                    status = PlaylistTrackMatchStatus.LOW_CONFIDENCE,
                    match = match,
                    reason = match.reasons.firstOrNull() ?: TrackMatchReason.LOW_CONFIDENCE,
                    message = "匹配可信度不足，未自动采用",
                )
            }

            is TrackMatchOutcome.Unmatched -> {
                PlaylistTrackMatchItem(
                    index = index,
                    entry = entry,
                    status = PlaylistTrackMatchStatus.UNMATCHED,
                    reason = reason,
                    message = message,
                )
            }
        }

    private fun dedupeMatched(items: List<PlaylistTrackMatchItem>): List<PlaylistTrackMatchItem> {
        val firstIndexByCandidate = mutableMapOf<String, Int>()
        return items.map { item ->
            val candidate = item.match?.candidate
            if (item.status == PlaylistTrackMatchStatus.MATCHED && candidate != null) {
                val key = candidateKey(candidate)
                val firstIndex = firstIndexByCandidate[key]
                if (firstIndex != null) {
                    item.copy(
                        status = PlaylistTrackMatchStatus.UNMATCHED,
                        match = null,
                        reason = TrackMatchReason.DUPLICATE,
                        message = "与第 ${firstIndex + 1} 首匹配到同一歌曲，已去重",
                        duplicateOfIndex = firstIndex,
                    )
                } else {
                    firstIndexByCandidate[key] = item.index
                    item
                }
            } else {
                item
            }
        }
    }

    private fun candidateKey(candidate: TrackMetadataCandidate): String =
        if (candidate.sourceId.isNotBlank()) {
            "${candidate.platform.id}:${candidate.sourceId.trim().lowercase(Locale.ROOT)}"
        } else {
            "${candidate.platform.id}:${TrackMetadataMatcher.normalize(candidate.name)}:" +
                "${TrackMetadataMatcher.normalize(candidate.artist)}:${candidate.durationMs}"
        }

    internal companion object {
        const val DEFAULT_CONCURRENCY: Int = 3
        const val MAX_CONCURRENCY: Int = 4
        const val DEFAULT_PER_TRACK_TIMEOUT_MS: Long = 10_000L
    }
}
