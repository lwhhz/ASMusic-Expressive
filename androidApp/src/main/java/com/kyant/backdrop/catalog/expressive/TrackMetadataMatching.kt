package com.kyant.backdrop.catalog.expressive

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/** 在线候选歌曲的展示信息；匹配只用于展示、封面与歌词回退，不改变本地歌曲身份。 */
internal data class TrackMetadataCandidate(
    val platform: MusicPlatform,
    val sourceId: String,
    val name: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val coverUrl: String?,
    val isrc: String = "",
) {
    fun toSong(): Song =
        Song(
            id = sourceId.toLongOrNull() ?: syntheticSongId(platform, sourceId),
            name = name,
            artist = artist,
            album = album,
            durationMs = durationMs,
            coverUrl = coverUrl,
            platform = platform,
            sourceId = sourceId,
        )
}

internal fun Song.toMetadataCandidate(): TrackMetadataCandidate =
    TrackMetadataCandidate(
        platform = platform,
        sourceId = sourceId.ifBlank { id.toString() },
        name = name,
        artist =
            artists
                .map { it.name }
                .filter { it.isNotBlank() }
                .takeIf { it.isNotEmpty() }
                ?.joinToString(" / ") ?: artist,
        album = album,
        durationMs = durationMs,
        coverUrl = coverUrl,
    )

/** 一次歌曲元数据匹配查询；[album] 参与专辑相近加分，[artists]/[isrc]/源平台信息供歌单导入精确匹配。 */
internal data class TrackMetadataQuery(
    val name: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val artists: List<String> = emptyList(),
    val isrc: String = "",
    val sourcePlatform: String = "",
    val sourceTrackId: String = "",
)

internal enum class TrackMatchConfidence {
    /** 高可信：可自动采用。 */
    HIGH,

    /** 中等可信：保留候选供用户查看，但不自动采用。 */
    MEDIUM,

    /** 低可信：结果页归入“低信度跳过”。 */
    LOW,
}

internal enum class TrackMatchReason(
    val label: String,
) {
    EXACT_SOURCE_ID("原平台曲目 ID 一致"),
    EXACT_ISRC("ISRC 一致"),
    SAME_PLATFORM("同平台高可信"),
    CROSS_PLATFORM("跨平台高可信"),
    TITLE_EXACT("歌名完全一致"),
    TITLE_CLOSE("歌名相近"),
    ARTIST_MATCH("歌手匹配"),
    ARTIST_PARTIAL("部分歌手匹配"),
    ALBUM_CLOSE("专辑相近"),
    DURATION_CLOSE("时长接近"),
    LOW_CONFIDENCE("匹配可信度不足"),
    VERSION_CONFLICT("版本冲突"),
    ARTIST_CONFLICT("主歌手冲突"),
    DURATION_CONFLICT("时长差异过大"),
    TITLE_MISMATCH("歌名不匹配"),
    NO_MATCH("未找到匹配"),
    TIMEOUT("匹配超时"),
    SOURCE_ERROR("曲库查询失败"),
    DUPLICATE("重复歌曲已跳过"),
}

internal data class TrackMetadataMatch(
    val candidate: TrackMetadataCandidate,
    val score: Double,
    val confidence: TrackMatchConfidence = TrackMatchConfidence.HIGH,
    val reasons: List<TrackMatchReason> = emptyList(),
)

/** 单条导入曲目的匹配结论：高可信、低信度待确认或彻底未匹配。 */
internal sealed interface TrackMatchOutcome {
    data class Matched(
        val match: TrackMetadataMatch,
    ) : TrackMatchOutcome

    data class LowConfidence(
        val match: TrackMetadataMatch,
    ) : TrackMatchOutcome

    data class Unmatched(
        val reason: TrackMatchReason,
        val message: String = reason.label,
    ) : TrackMatchOutcome
}

/** 可替换的在线元数据来源：网易云先接入，后续 QQ / 酷狗来源实现同一接口即可参与匹配。 */
internal interface MetadataSource {
    val platform: MusicPlatform

    suspend fun search(query: String): List<TrackMetadataCandidate>

    /** 直连平台拿到源曲目 ID 时按 ID 精确映射；不支持的来源返回 null，转走搜索匹配。 */
    suspend fun lookupBySourceId(sourceId: String): TrackMetadataCandidate? = null

    /** ISRC 精确查找；不支持的来源返回 null，仍可通过搜索候选上的 ISRC 命中。 */
    suspend fun lookupByIsrc(isrc: String): TrackMetadataCandidate? = null
}

/** 元数据来源注册表：按来源顺序查询并聚合候选；单个来源失败不影响其他来源，全部失败才抛错。 */
internal class MetadataSourceRegistry(
    private val sources: List<MetadataSource>,
    /** 单个来源不可用/失败时记录一下；不影响其余来源继续匹配。 */
    private val onSourceUnavailable: (MusicPlatform, Throwable) -> Unit = { _, _ -> },
) {
    val platforms: List<MusicPlatform> = sources.map { it.platform }

    fun isEmpty(): Boolean = sources.isEmpty()

    suspend fun search(query: String): List<TrackMetadataCandidate> {
        if (sources.isEmpty()) return emptyList()
        val results = mutableListOf<TrackMetadataCandidate>()
        var successes = 0
        var firstFailure: Throwable? = null
        for (source in sources) {
            try {
                results += source.search(query)
                successes++
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                onSourceUnavailable(source.platform, error)
                if (firstFailure == null) firstFailure = error
            }
        }
        if (successes == 0 && firstFailure != null) throw firstFailure
        return results
    }

    suspend fun lookupBySourceId(
        platformId: String,
        sourceId: String,
    ): TrackMetadataCandidate? {
        if (platformId.isBlank() || sourceId.isBlank()) return null
        val targetPlatform = MusicPlatform.fromId(platformId)
        for (source in sources) {
            if (!source.platform.id.equals(platformId, ignoreCase = true) && source.platform != targetPlatform) continue
            val candidate =
                try {
                    source.lookupBySourceId(sourceId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    onSourceUnavailable(source.platform, error)
                    null
                }
            if (candidate != null) return candidate
        }
        return null
    }

    suspend fun lookupByIsrc(isrc: String): TrackMetadataCandidate? {
        if (normalizeIsrc(isrc).isBlank()) return null
        for (source in sources) {
            val candidate =
                try {
                    source.lookupByIsrc(isrc)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    onSourceUnavailable(source.platform, error)
                    null
                }
            if (candidate != null) return candidate
        }
        return null
    }
}

/** 网易云元数据来源：复用现有搜索入口，把搜索结果转换成统一候选；源 ID 可走歌曲详情直连。 */
internal class NeteaseMetadataSource(
    private val detailProvider: suspend (String) -> Song? = { null },
    private val searchProvider: suspend (String) -> SearchResults,
) : MetadataSource {
    override val platform: MusicPlatform = MusicPlatform.Netease

    override suspend fun search(query: String): List<TrackMetadataCandidate> = searchProvider(query).songs.map { it.toMetadataCandidate() }

    override suspend fun lookupBySourceId(sourceId: String): TrackMetadataCandidate? {
        val clean = sourceId.trim()
        if (clean.isEmpty()) return null
        val song = detailProvider(clean) ?: return null
        if (song.platform != MusicPlatform.Netease) return null
        val candidate = song.toMetadataCandidate()
        return candidate.takeIf { it.sourceId == clean }
    }
}

/**
 * QQ / 酷狗元数据来源：复用聚合搜索（单平台）的结果，仅在平台已登录且启用搜索时参与。
 * 未登录或上游失败时抛出异常，由 [MetadataSourceRegistry] 记为该来源不可用并继续匹配网易云。
 */
internal class PlatformMetadataSource(
    override val platform: MusicPlatform,
    private val isAvailable: () -> Boolean,
    private val searchProvider: suspend (MusicPlatform, String) -> SearchResults,
) : MetadataSource {
    override suspend fun search(query: String): List<TrackMetadataCandidate> {
        if (!isAvailable()) throw IllegalStateException(platform.label + "未登录或未启用")
        val result = searchProvider(platform, query)
        val failure = result.platformErrors.firstOrNull { it.platform == platform }?.message
        if (result.songs.isEmpty() && failure != null) throw IllegalStateException(failure)
        return result.songs.map { it.toMetadataCandidate() }
    }
}

internal data class TrackCandidateScore(
    val score: Double,
    val confidence: TrackMatchConfidence,
    val priorityTier: Int,
    val reasons: List<TrackMatchReason>,
    val rejection: TrackMatchReason? = null,
) {
    val accepted: Boolean get() = rejection == null
}

internal fun normalizeIsrc(raw: String): String = TrackMetadataMatcher.normalize(raw).uppercase(java.util.Locale.ROOT)

/**
 * 共享的歌曲元数据匹配器：查询词来自本地歌名 / 歌手 / 专辑或歌单条目，候选来自 [MetadataSourceRegistry]；
 * 评分、版本 / 主歌手 / 时长冲突判定与候选优先级集中在伴生对象，供现有封面匹配与新歌单联网适配共用。
 */
internal class TrackMetadataMatcher(
    private val sources: MetadataSourceRegistry,
    searchPermits: Int = DEFAULT_SEARCH_PERMITS,
    private val searchCacheTtlMs: Long = DEFAULT_SEARCH_CACHE_TTL_MS,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val permits = Semaphore(searchPermits.coerceAtLeast(1))
    private val searchCache = ConcurrentHashMap<String, CachedSearch>()
    private val inFlightSearches = ConcurrentHashMap<String, CompletableDeferred<List<TrackMetadataCandidate>>>()

    private data class CachedSearch(
        val results: List<TrackMetadataCandidate>,
        val expiresAt: Long,
    )

    suspend fun match(query: TrackMetadataQuery): TrackMetadataMatch? =
        when (val outcome = matchOutcome(query)) {
            is TrackMatchOutcome.Matched -> outcome.match
            is TrackMatchOutcome.LowConfidence -> null
            is TrackMatchOutcome.Unmatched -> null
        }

    /** 返回带置信度与原因的匹配结论；仅 [TrackMatchConfidence.HIGH] 会自动采用。 */
    suspend fun matchOutcome(query: TrackMetadataQuery): TrackMatchOutcome {
        if (!isMatchableTitle(query.name)) {
            return TrackMatchOutcome.Unmatched(TrackMatchReason.TITLE_MISMATCH)
        }
        if (sources.isEmpty()) {
            return TrackMatchOutcome.Unmatched(TrackMatchReason.NO_MATCH, "没有可用的曲库")
        }
        if (query.sourcePlatform.isNotBlank() && query.sourceTrackId.isNotBlank()) {
            val direct = sources.lookupBySourceId(query.sourcePlatform, query.sourceTrackId)
            if (direct != null && direct.platform.id.equals(query.sourcePlatform, ignoreCase = true)) {
                return TrackMatchOutcome.Matched(
                    exactMatch(query, direct, TrackMatchReason.EXACT_SOURCE_ID, EXACT_SOURCE_ID_SCORE),
                )
            }
        }
        val normalizedIsrc = normalizeIsrc(query.isrc)
        if (normalizedIsrc.isNotBlank()) {
            val direct = sources.lookupByIsrc(normalizedIsrc)
            if (direct != null) {
                return TrackMatchOutcome.Matched(
                    exactMatch(query, direct, TrackMatchReason.EXACT_ISRC, EXACT_ISRC_SCORE),
                )
            }
        }
        var bestLow: Pair<TrackMetadataMatch, TrackCandidateScore>? = null
        var bestRejected: TrackMatchReason? = null
        for (candidateQuery in buildSearchQueries(query)) {
            val candidates = searchWithCache(candidateQuery)
            var bestForQuery: Pair<TrackMetadataMatch, TrackCandidateScore>? = null
            val seen = mutableSetOf<String>()
            for (candidate in candidates) {
                if (!seen.add(candidateKey(candidate))) continue
                val evaluation = scoreDetailed(query, candidate)
                if (!evaluation.accepted) {
                    val rejection = evaluation.rejection
                    if (rejection != null && rejection != TrackMatchReason.LOW_CONFIDENCE && bestRejected == null) {
                        bestRejected = rejection
                    }
                    continue
                }
                if (evaluation.score < LOW_CONFIDENCE_MIN_SCORE) {
                    if (bestRejected == null) bestRejected = TrackMatchReason.LOW_CONFIDENCE
                    continue
                }
                val match =
                    TrackMetadataMatch(
                        candidate = candidate,
                        score = evaluation.score,
                        confidence = evaluation.confidence,
                        reasons = evaluation.reasons,
                    )
                val current = bestForQuery
                if (current == null || isBetterEvaluation(query, candidate, evaluation, current.first.candidate, current.second)) {
                    bestForQuery = match to evaluation
                }
            }
            val queryBest = bestForQuery ?: continue
            if (queryBest.second.confidence == TrackMatchConfidence.HIGH) {
                return TrackMatchOutcome.Matched(queryBest.first)
            }
            val currentLow = bestLow
            if (currentLow == null ||
                isBetterEvaluation(query, queryBest.first.candidate, queryBest.second, currentLow.first.candidate, currentLow.second)
            ) {
                bestLow = queryBest
            }
        }
        bestLow?.let { return TrackMatchOutcome.LowConfidence(it.first) }
        val reason = bestRejected ?: TrackMatchReason.NO_MATCH
        return TrackMatchOutcome.Unmatched(reason, reason.label)
    }

    private suspend fun searchWithCache(candidateQuery: String): List<TrackMetadataCandidate> {
        val key = candidateQuery.trim().lowercase(java.util.Locale.ROOT)
        val nowMs = clock()
        val cached = searchCache[key]
        if (cached != null && cached.expiresAt > nowMs) return cached.results
        val pending = CompletableDeferred<List<TrackMetadataCandidate>>()
        val existing = inFlightSearches.putIfAbsent(key, pending)
        if (existing != null) return existing.await()
        try {
            val results = permits.withPermit { sources.search(candidateQuery) }
            if (searchCacheTtlMs > 0L) {
                searchCache[key] = CachedSearch(results, nowMs + searchCacheTtlMs)
                if (searchCache.size > MAX_SEARCH_CACHE_ENTRIES) {
                    searchCache.entries.removeIf { it.value.expiresAt <= nowMs }
                }
            }
            pending.complete(results)
            return results
        } catch (cancellation: CancellationException) {
            pending.completeExceptionally(IllegalStateException("曲库查询已取消", cancellation))
            throw cancellation
        } catch (error: Throwable) {
            pending.completeExceptionally(error)
            throw error
        } finally {
            inFlightSearches.remove(key, pending)
        }
    }

    private fun exactMatch(
        query: TrackMetadataQuery,
        candidate: TrackMetadataCandidate,
        primaryReason: TrackMatchReason,
        score: Double,
    ): TrackMetadataMatch {
        val reasons =
            buildList {
                add(primaryReason)
                val titleMatches =
                    normalize(query.name).isNotBlank() && normalize(query.name) == normalize(candidate.name)
                val isrcMatches =
                    query.isrc.isNotBlank() && candidate.isrc.isNotBlank() &&
                        normalizeIsrc(query.isrc) == normalizeIsrc(candidate.isrc)
                if (titleMatches) add(TrackMatchReason.TITLE_EXACT)
                if (isrcMatches && primaryReason != TrackMatchReason.EXACT_ISRC) add(TrackMatchReason.EXACT_ISRC)
            }.distinct()
        return TrackMetadataMatch(
            candidate = candidate,
            score = score,
            confidence = TrackMatchConfidence.HIGH,
            reasons = reasons,
        )
    }

    private fun buildSearchQueries(query: TrackMetadataQuery): List<String> {
        val title = query.name.trim()
        val rawArtists = if (query.artists.isNotEmpty()) query.artists else listOf(query.artist)
        val knownArtists =
            rawArtists
                .flatMap(::splitArtists)
                .map { it.trim() }
                .filterNot(::isUnknownArtist)
                .distinct()
        val artistText = knownArtists.joinToString(" ").trim()
        val albumText = query.album.trim()
        return buildList {
            add(if (knownArtists.isEmpty()) title else "$title $artistText".trim())
            if (albumText.isNotBlank() && knownArtists.isNotEmpty()) {
                add("$title $artistText $albumText".trim())
            }
            add(title)
        }.filter { it.isNotBlank() }.distinct()
    }

    private fun candidateKey(candidate: TrackMetadataCandidate): String =
        if (candidate.sourceId.isNotBlank()) {
            "${candidate.platform.id}:${candidate.sourceId.trim().lowercase(java.util.Locale.ROOT)}"
        } else {
            "${candidate.platform.id}:${normalize(candidate.name)}:${normalize(candidate.artist)}:${candidate.durationMs}"
        }

    internal companion object {
        const val MISS_TTL_MS: Long = 10 * 60_000L
        const val MIN_TITLE_SCORE: Double = 34.0
        const val ACCEPT_SCORE: Double = 60.0
        const val AUTO_MATCH_SCORE: Double = 85.0
        const val LOW_CONFIDENCE_MIN_SCORE: Double = 45.0
        const val MAX_DURATION_GAP_MS: Long = 15_000L
        const val EXACT_SOURCE_ID_SCORE: Double = 2000.0
        const val EXACT_ISRC_SCORE: Double = 1500.0
        const val SAME_PLATFORM_BONUS: Double = 10.0
        const val ALBUM_EXACT_SCORE: Double = 8.0
        const val ALBUM_PARTIAL_SCORE: Double = 4.0
        const val DEFAULT_SEARCH_PERMITS: Int = 3
        const val DEFAULT_SEARCH_CACHE_TTL_MS: Long = 5 * 60_000L
        private const val MAX_SEARCH_CACHE_ENTRIES: Int = 256

        private const val TIER_LOW: Int = 0
        private const val TIER_CROSS_PLATFORM: Int = 1
        private const val TIER_SAME_PLATFORM: Int = 2
        private const val TIER_EXACT_ISRC: Int = 3
        private const val TIER_EXACT_SOURCE_ID: Int = 4

        private val VERSION_MARKERS =
            listOf(
                "live",
                "remix",
                "dj",
                "instrumental",
                "acoustic",
                "cover",
                "remaster",
                "demo",
                "现场",
                "演唱会",
                "伴奏",
                "纯音乐",
                "不插电",
                "翻唱",
                "重制",
                "加速版",
                "减速版",
            )

        private val ENGLISH_MARKER_REGEX =
            VERSION_MARKERS
                .filter { marker -> marker.all { it.code < 128 } }
                .joinToString("|") { marker -> "\\b${Regex.escape(marker)}\\b" }
                .let(::Regex)

        fun isMatchableTitle(name: String): Boolean = normalize(name).length >= 2

        fun pickBest(
            candidates: List<TrackMetadataCandidate>,
            query: TrackMetadataQuery,
        ): TrackMetadataMatch? {
            var bestCandidate: TrackMetadataCandidate? = null
            var bestEvaluation: TrackCandidateScore? = null
            for (candidate in candidates) {
                val evaluation = scoreDetailed(query, candidate)
                if (!evaluation.accepted || evaluation.score < ACCEPT_SCORE) continue
                val currentCandidate = bestCandidate
                val currentEvaluation = bestEvaluation
                if (currentCandidate == null ||
                    currentEvaluation == null ||
                    isBetterEvaluation(query, candidate, evaluation, currentCandidate, currentEvaluation)
                ) {
                    bestCandidate = candidate
                    bestEvaluation = evaluation
                }
            }
            val candidate = bestCandidate ?: return null
            val evaluation = bestEvaluation ?: return null
            return TrackMetadataMatch(
                candidate = candidate,
                score = evaluation.score,
                confidence = evaluation.confidence,
                reasons = evaluation.reasons,
            )
        }

        fun matchScore(
            query: TrackMetadataQuery,
            candidate: TrackMetadataCandidate,
        ): Double = scoreDetailed(query, candidate).let { if (it.accepted) it.score else 0.0 }

        /**
         * 歌单导入与共享匹配的详细评分：精确源 ID / ISRC 优先，随后按标题、歌手、时长、专辑计算，
         * 版本冲突、主歌手冲突与超过 15 秒的时长差直接拒配；返回置信度与原因供结果页解释。
         */
        fun scoreDetailed(
            query: TrackMetadataQuery,
            candidate: TrackMetadataCandidate,
        ): TrackCandidateScore {
            val samePlatform =
                query.sourcePlatform.isNotBlank() &&
                    candidate.platform.id.equals(query.sourcePlatform, ignoreCase = true)
            if (samePlatform &&
                query.sourceTrackId.isNotBlank() &&
                candidate.sourceId.isNotBlank() &&
                candidate.sourceId.trim().equals(query.sourceTrackId.trim(), ignoreCase = true)
            ) {
                return TrackCandidateScore(
                    score = EXACT_SOURCE_ID_SCORE,
                    confidence = TrackMatchConfidence.HIGH,
                    priorityTier = TIER_EXACT_SOURCE_ID,
                    reasons = listOf(TrackMatchReason.EXACT_SOURCE_ID),
                )
            }
            if (sameNormalizedIsrc(query.isrc, candidate.isrc)) {
                return TrackCandidateScore(
                    score = EXACT_ISRC_SCORE,
                    confidence = TrackMatchConfidence.HIGH,
                    priorityTier = TIER_EXACT_ISRC,
                    reasons = listOf(TrackMatchReason.EXACT_ISRC),
                )
            }
            val title = normalize(query.name)
            val otherTitle = normalize(candidate.name)
            if (title.length < 2 || otherTitle.isBlank()) return rejected(TrackMatchReason.TITLE_MISMATCH)
            if (hasVersionConflict(query.name, candidate.name)) {
                return rejected(TrackMatchReason.VERSION_CONFLICT)
            }
            val durationDiff =
                if (query.durationMs > 0L && candidate.durationMs > 0L) {
                    abs(query.durationMs - candidate.durationMs)
                } else {
                    null
                }
            if (durationDiff != null && durationDiff > MAX_DURATION_GAP_MS) {
                return rejected(TrackMatchReason.DURATION_CONFLICT)
            }
            val titleScore =
                when {
                    title == otherTitle -> {
                        60.0
                    }

                    title.contains(otherTitle) || otherTitle.contains(title) -> {
                        val ratio = minOf(title.length, otherTitle.length).toFloat() / maxOf(title.length, otherTitle.length)
                        52.0 * ratio
                    }

                    else -> {
                        60.0 * dice(title, otherTitle)
                    }
                }
            if (titleScore < MIN_TITLE_SCORE) return rejected(TrackMatchReason.TITLE_MISMATCH)
            val queryArtists = normalizedQueryArtists(query)
            val candidateArtists = normalizedCandidateArtists(candidate)
            val artistMatch = scoreArtists(queryArtists, candidateArtists)
            if (artistMatch.conflict) return rejected(TrackMatchReason.ARTIST_CONFLICT)
            val artistScore = artistMatch.score
            val durationScore =
                when (durationDiff) {
                    null -> {
                        0.0
                    }

                    in 0..2_000L -> {
                        25.0
                    }

                    in 2_001..5_000L -> {
                        18.0
                    }

                    in 5_001..10_000L -> {
                        8.0
                    }

                    else -> {
                        0.0
                    }
                }
            val albumScore = albumMatchScore(query.album, candidate.album)
            val samePlatformBonus = if (samePlatform) SAME_PLATFORM_BONUS else 0.0
            val total = titleScore + artistScore + durationScore + albumScore + samePlatformBonus
            if (total < LOW_CONFIDENCE_MIN_SCORE) {
                return rejected(TrackMatchReason.LOW_CONFIDENCE)
            }
            val hasKnownQueryArtist = queryArtists.isNotEmpty()
            val artistVerified = !hasKnownQueryArtist || artistScore >= 20.0
            val durationVerified = durationDiff == null || durationDiff <= 5_000L
            val high =
                titleScore >= 52.0 &&
                    total >= AUTO_MATCH_SCORE &&
                    artistVerified &&
                    durationVerified
            val confidence =
                when {
                    high -> {
                        TrackMatchConfidence.HIGH
                    }

                    total >= ACCEPT_SCORE -> {
                        TrackMatchConfidence.MEDIUM
                    }

                    else -> {
                        TrackMatchConfidence.LOW
                    }
                }
            val priorityTier =
                if (high) {
                    if (samePlatform) TIER_SAME_PLATFORM else TIER_CROSS_PLATFORM
                } else {
                    TIER_LOW
                }
            val reasons =
                buildList {
                    if (high) {
                        if (samePlatform) {
                            add(TrackMatchReason.SAME_PLATFORM)
                        } else if (query.sourcePlatform.isNotBlank()) {
                            add(TrackMatchReason.CROSS_PLATFORM)
                        }
                    }
                    add(if (title == otherTitle) TrackMatchReason.TITLE_EXACT else TrackMatchReason.TITLE_CLOSE)
                    if (artistScore >= 20.0) {
                        add(TrackMatchReason.ARTIST_MATCH)
                    } else if (artistScore > 0.0) {
                        add(TrackMatchReason.ARTIST_PARTIAL)
                    }
                    if (albumScore > 0.0) add(TrackMatchReason.ALBUM_CLOSE)
                    if (durationScore > 0.0) add(TrackMatchReason.DURATION_CLOSE)
                }
            return TrackCandidateScore(
                score = total,
                confidence = confidence,
                priorityTier = priorityTier,
                reasons = reasons,
            )
        }

        private fun rejected(reason: TrackMatchReason): TrackCandidateScore =
            TrackCandidateScore(
                score = 0.0,
                confidence = TrackMatchConfidence.LOW,
                priorityTier = TIER_LOW,
                reasons = listOf(reason),
                rejection = reason,
            )

        private fun sameNormalizedIsrc(
            left: String,
            right: String,
        ): Boolean {
            val normalizedLeft = normalizeIsrc(left)
            val normalizedRight = normalizeIsrc(right)
            return normalizedLeft.isNotBlank() && normalizedLeft == normalizedRight
        }

        private fun normalizedQueryArtists(query: TrackMetadataQuery): List<String> {
            val raw = if (query.artists.isNotEmpty()) query.artists else listOf(query.artist)
            return raw
                .flatMap(::splitArtists)
                .map { it.trim() }
                .filterNot(::isUnknownArtist)
                .map(::normalize)
                .filter { it.isNotBlank() }
                .distinct()
        }

        private fun normalizedCandidateArtists(candidate: TrackMetadataCandidate): List<String> =
            splitArtists(candidate.artist)
                .map { it.trim() }
                .filterNot(::isUnknownArtist)
                .map(::normalize)
                .filter { it.isNotBlank() }
                .distinct()

        private data class ArtistMatch(
            val score: Double,
            val conflict: Boolean,
        )

        private fun scoreArtists(
            queryArtists: List<String>,
            candidateArtists: List<String>,
        ): ArtistMatch {
            if (queryArtists.isEmpty() || candidateArtists.isEmpty()) return ArtistMatch(0.0, false)
            val primary = queryArtists.first()
            val primaryExact = candidateArtists.any { it == primary }
            val primaryContains =
                !primaryExact && candidateArtists.any { it.contains(primary) || primary.contains(it) }
            val primaryDice = candidateArtists.maxOf { dice(primary, it) }
            if (!primaryExact && !primaryContains && primaryDice < 0.75) return ArtistMatch(0.0, true)
            val matchedCount =
                queryArtists.count { queryArtist ->
                    candidateArtists.any { candidateArtist ->
                        candidateArtist == queryArtist ||
                            candidateArtist.contains(queryArtist) ||
                            queryArtist.contains(candidateArtist) ||
                            dice(queryArtist, candidateArtist) >= 0.8
                    }
                }
            val fraction = matchedCount.toDouble() / queryArtists.size
            val score =
                when {
                    primaryExact -> {
                        22.0 + 8.0 * fraction
                    }

                    primaryContains -> {
                        16.0 + 6.0 * fraction
                    }

                    else -> {
                        8.0 + 10.0 * (primaryDice - 0.75) / 0.25
                    }
                }
            return ArtistMatch(score, false)
        }

        private fun albumMatchScore(
            queryAlbum: String,
            candidateAlbum: String,
        ): Double {
            val album = normalize(queryAlbum)
            val otherAlbum = normalize(candidateAlbum)
            if (album.isBlank() || otherAlbum.isBlank()) return 0.0
            if (album == otherAlbum) return ALBUM_EXACT_SCORE
            if (album.contains(otherAlbum) || otherAlbum.contains(album)) return ALBUM_PARTIAL_SCORE
            return if (dice(album, otherAlbum) >= 0.7) ALBUM_PARTIAL_SCORE else 0.0
        }

        private fun durationDifference(
            first: Long,
            second: Long,
        ): Long = if (first > 0L && second > 0L) abs(first - second) else 0L

        private fun isBetterEvaluation(
            query: TrackMetadataQuery,
            candidate: TrackMetadataCandidate,
            evaluation: TrackCandidateScore,
            otherCandidate: TrackMetadataCandidate,
            otherEvaluation: TrackCandidateScore,
        ): Boolean {
            if (evaluation.priorityTier != otherEvaluation.priorityTier) {
                return evaluation.priorityTier > otherEvaluation.priorityTier
            }
            if (evaluation.score > otherEvaluation.score + 1e-9) return true
            if (evaluation.score < otherEvaluation.score - 1e-9) return false
            val diff = durationDifference(query.durationMs, candidate.durationMs)
            val otherDiff = durationDifference(query.durationMs, otherCandidate.durationMs)
            if (diff != otherDiff) return diff < otherDiff
            val rank = platformRank(candidate.platform)
            val otherRank = platformRank(otherCandidate.platform)
            if (rank != otherRank) return rank < otherRank
            return candidate.sourceId < otherCandidate.sourceId
        }

        private fun platformRank(platform: MusicPlatform): Int =
            when (platform) {
                MusicPlatform.Netease -> {
                    0
                }

                MusicPlatform.QQMusic -> {
                    1
                }

                MusicPlatform.Kugou -> {
                    2
                }

                MusicPlatform.Local -> {
                    99
                }
            }

        fun matchScore(
            name: String,
            artist: String,
            durationMs: Long,
            candidateName: String,
            candidateArtist: String,
            candidateDurationMs: Long,
        ): Double {
            if (hasVersionConflict(name, candidateName)) return 0.0
            val title = normalize(name)
            val otherTitle = normalize(candidateName)
            if (title.isBlank() || otherTitle.isBlank()) return 0.0
            if (durationMs > 0L && candidateDurationMs > 0L && abs(durationMs - candidateDurationMs) > MAX_DURATION_GAP_MS) {
                return 0.0
            }
            val titleScore =
                when {
                    title == otherTitle -> {
                        60.0
                    }

                    title.contains(otherTitle) || otherTitle.contains(title) -> {
                        val ratio = minOf(title.length, otherTitle.length).toFloat() / maxOf(title.length, otherTitle.length)
                        52.0 * ratio
                    }

                    else -> {
                        60.0 * dice(title, otherTitle)
                    }
                }
            if (titleScore < MIN_TITLE_SCORE) return 0.0
            val artistScore =
                if (isUnknownArtist(artist)) {
                    0.0
                } else {
                    val localArtist = normalize(artist)
                    val candidateArtists =
                        splitArtists(candidateArtist)
                            .map(::normalize)
                            .filter { it.isNotBlank() }
                    when {
                        candidateArtists.any { it == localArtist } -> {
                            30.0
                        }

                        candidateArtists.any { it.contains(localArtist) || localArtist.contains(it) } -> {
                            22.0
                        }

                        candidateArtists.isEmpty() -> {
                            0.0
                        }

                        else -> {
                            val bestDice = candidateArtists.maxOf { dice(localArtist, it) }
                            -25.0 + 25.0 * bestDice
                        }
                    }
                }
            val durationScore =
                if (durationMs <= 0L || candidateDurationMs <= 0L) {
                    0.0
                } else {
                    when (abs(durationMs - candidateDurationMs)) {
                        in 0..2_000 -> 25.0
                        in 2_001..5_000 -> 18.0
                        in 5_001..10_000 -> 8.0
                        in 10_001..15_000 -> 0.0
                        else -> 0.0
                    }
                }
            return titleScore + artistScore + durationScore
        }

        /** 一侧标注 Live / Remix / 伴奏等版本而另一侧没有时拒配，避免把翻唱或现场版当成原曲。 */
        fun hasVersionConflict(
            localName: String,
            candidateName: String,
        ): Boolean = versionMarkers(localName) != versionMarkers(candidateName)

        private fun versionMarkers(text: String): Set<String> {
            val lower = text.lowercase()
            val found = mutableSetOf<String>()
            for (match in ENGLISH_MARKER_REGEX.findAll(lower)) {
                found += canonicalMarker(match.value)
            }
            for (marker in VERSION_MARKERS) {
                if (marker[0].code < 128) continue
                if (lower.contains(marker)) found += canonicalMarker(marker)
            }
            return found
        }

        private fun canonicalMarker(marker: String): String =
            when (marker) {
                "现场", "演唱会" -> "live"
                "伴奏", "纯音乐" -> "instrumental"
                "翻唱" -> "cover"
                "重制" -> "remaster"
                else -> marker
            }

        internal fun isUnknownArtist(artist: String): Boolean {
            val trimmed = artist.trim()
            if (trimmed.isBlank()) return true
            val normalized = normalize(trimmed)
            return normalized.isBlank() ||
                normalized == "未知艺人" ||
                normalized == "未知歌手" ||
                normalized == "unknown" ||
                normalized == "unknownartist" ||
                normalized == "variousartists"
        }

        private val ARTIST_SEPARATOR =
            Regex(
                """\s*(?:/|&|＆|,|，|、|;|；|\bfeat\.?(?=\s|$)|\bft\.?(?=\s|$))\s*""",
                RegexOption.IGNORE_CASE,
            )

        private fun splitArtists(artist: String): List<String> =
            artist
                .split(ARTIST_SEPARATOR)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .ifEmpty { listOf(artist) }

        internal fun normalize(text: String): String =
            buildString {
                for (raw in text.lowercase()) {
                    val ch =
                        when (raw.code) {
                            0x3000 -> {
                                ' '
                            }

                            in 0xFF01..0xFF5E -> {
                                (raw.code - 0xFEE0).toChar()
                            }

                            else -> {
                                raw
                            }
                        }
                    if (ch.isLetterOrDigit()) append(ch)
                }
            }

        /** Sørensen–Dice coefficient over character bigrams; 1.0 for identical strings. */
        internal fun dice(
            a: String,
            b: String,
        ): Double {
            if (a == b) return 1.0
            if (a.length < 2 || b.length < 2) return 0.0
            val left = HashMap<String, Int>()
            for (i in 0 until a.length - 1) {
                val gram = a.substring(i, i + 2)
                left[gram] = (left[gram] ?: 0) + 1
            }
            var overlap = 0
            for (i in 0 until b.length - 1) {
                val gram = b.substring(i, i + 2)
                val count = left[gram] ?: 0
                if (count > 0) {
                    overlap++
                    left[gram] = count - 1
                }
            }
            return 2.0 * overlap / ((a.length - 1) + (b.length - 1))
        }
    }
}

/** 「文档 URI + size + lastModified」指纹：文件替换、重新打标签或大小变化都会得到新指纹。 */
internal object TrackFileFingerprint {
    fun of(
        documentUri: String,
        sizeBytes: Long,
        lastModifiedMs: Long,
    ): String = sha256("$documentUri|${sizeBytes.coerceAtLeast(0L)}|${lastModifiedMs.coerceAtLeast(0L)}")

    private fun sha256(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(byte) }
    }
}

/** 按指纹持久化的匹配结果：匹配成功长期保留；未匹配短期缓存以便稍后重试。 */
internal sealed interface AdaptationCacheLookup {
    data class Matched(
        val match: TrackMetadataMatch,
    ) : AdaptationCacheLookup

    data class Negative(
        val expiresAt: Long,
    ) : AdaptationCacheLookup

    data object Missing : AdaptationCacheLookup
}

internal class AdaptationMatchCache(
    private val storage: OnlineMatchStorage,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    private val memory = ConcurrentHashMap<String, AdaptationCacheLookup>()

    fun lookup(fingerprint: String): AdaptationCacheLookup {
        val cached = memory[fingerprint]
        if (cached != null) return normalize(cached)
        val raw = storage.read(storageKey(fingerprint)) ?: return AdaptationCacheLookup.Missing
        val parsed = decode(raw) ?: return AdaptationCacheLookup.Missing
        memory[fingerprint] = parsed
        return normalize(parsed)
    }

    fun storeMatch(
        fingerprint: String,
        match: TrackMetadataMatch,
    ) {
        val entry = AdaptationCacheLookup.Matched(match)
        memory[fingerprint] = entry
        storage.write(storageKey(fingerprint), encode(entry))
    }

    fun storeNegative(
        fingerprint: String,
        ttlMs: Long = TrackMetadataMatcher.MISS_TTL_MS,
    ) {
        val entry = AdaptationCacheLookup.Negative(now() + ttlMs.coerceAtLeast(0L))
        memory[fingerprint] = entry
        storage.write(storageKey(fingerprint), encode(entry))
    }

    private fun normalize(entry: AdaptationCacheLookup): AdaptationCacheLookup =
        when {
            entry is AdaptationCacheLookup.Negative && now() >= entry.expiresAt -> AdaptationCacheLookup.Missing
            else -> entry
        }

    private fun storageKey(fingerprint: String): String = "fp:$fingerprint"

    private fun encode(entry: AdaptationCacheLookup): String =
        when (entry) {
            is AdaptationCacheLookup.Matched -> {
                val candidate = entry.match.candidate
                JSONObject()
                    .put("type", "match")
                    .put("platform", candidate.platform.id)
                    .put("sourceId", candidate.sourceId)
                    .put("name", candidate.name)
                    .put("artist", candidate.artist)
                    .put("album", candidate.album)
                    .put("durationMs", candidate.durationMs)
                    .put("coverUrl", candidate.coverUrl.orEmpty())
                    .put("isrc", candidate.isrc)
                    .put("score", entry.match.score)
                    .put("confidence", entry.match.confidence.name)
                    .put("reasons", JSONArray(entry.match.reasons.map { it.name }))
                    .toString()
            }

            is AdaptationCacheLookup.Negative -> {
                JSONObject()
                    .put("type", "negative")
                    .put("expiresAt", entry.expiresAt)
                    .toString()
            }

            AdaptationCacheLookup.Missing -> {
                "{}"
            }
        }

    private fun decode(raw: String): AdaptationCacheLookup? =
        runCatching {
            val json = JSONObject(raw)
            when (json.optString("type")) {
                "negative" -> {
                    AdaptationCacheLookup.Negative(json.optLong("expiresAt", 0L))
                }

                "match" -> {
                    val platform =
                        MusicPlatform
                            .fromId(json.optString("platform"))
                            ?.takeIf { it != MusicPlatform.Local }
                            ?: return@runCatching null
                    val sourceId = json.optString("sourceId").trim()
                    if (sourceId.isBlank()) return@runCatching null
                    val candidate =
                        TrackMetadataCandidate(
                            platform = platform,
                            sourceId = sourceId,
                            name = json.optString("name"),
                            artist = json.optString("artist"),
                            album = json.optString("album"),
                            durationMs = json.optLong("durationMs", 0L),
                            coverUrl = json.optString("coverUrl").takeIf { it.isNotBlank() },
                            isrc = json.optString("isrc"),
                        )
                    val confidence =
                        runCatching {
                            TrackMatchConfidence.valueOf(
                                json.optString("confidence", TrackMatchConfidence.HIGH.name),
                            )
                        }.getOrDefault(TrackMatchConfidence.HIGH)
                    val reasons =
                        json
                            .optJSONArray("reasons")
                            ?.let { array ->
                                (0 until array.length()).mapNotNull { index ->
                                    runCatching { TrackMatchReason.valueOf(array.optString(index)) }.getOrNull()
                                }
                            }.orEmpty()
                    AdaptationCacheLookup.Matched(
                        TrackMetadataMatch(
                            candidate = candidate,
                            score = json.optDouble("score", TrackMetadataMatcher.ACCEPT_SCORE),
                            confidence = confidence,
                            reasons = reasons,
                        ),
                    )
                }

                else -> {
                    null
                }
            }
        }.getOrNull()
}

/** 歌单元数据里保存的 lastModified 表：JSON 对象，键为文档 URI。 */
internal object TrackFileStamps {
    fun ofEntries(entries: List<com.asmusic.expressive.ui.folder.FolderAudioEntry>): Map<String, Long> =
        entries.associate { it.documentUri to it.lastModified.coerceAtLeast(0L) }

    fun encode(stamps: Map<String, Long>): String {
        val json = JSONObject()
        for ((uri, value) in stamps) {
            json.put(uri, value)
        }
        return json.toString()
    }

    fun decode(raw: String?): Map<String, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val json = JSONObject(raw)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, json.optLong(key, 0L).coerceAtLeast(0L))
                }
            }
        }.getOrDefault(emptyMap())
    }
}
