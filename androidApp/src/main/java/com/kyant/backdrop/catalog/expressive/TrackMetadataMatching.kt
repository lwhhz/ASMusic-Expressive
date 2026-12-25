package com.kyant.backdrop.catalog.expressive

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
        artist = artist,
        album = album,
        durationMs = durationMs,
        coverUrl = coverUrl,
    )

/** 一次本地歌曲元数据匹配查询；[album] 只用于优先构造检索词，不参与硬性筛选。 */
internal data class TrackMetadataQuery(
    val name: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
)

internal data class TrackMetadataMatch(
    val candidate: TrackMetadataCandidate,
    val score: Double,
)

/** 可替换的在线元数据来源：网易云先接入，后续 QQ / 酷狗来源实现同一接口即可参与匹配。 */
internal interface MetadataSource {
    val platform: MusicPlatform

    suspend fun search(query: String): List<TrackMetadataCandidate>
}

/** 元数据来源注册表：按来源顺序查询并聚合候选；单个来源失败不影响其他来源，全部失败才抛错。 */
internal class MetadataSourceRegistry(
    private val sources: List<MetadataSource>,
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
                if (firstFailure == null) firstFailure = error
            }
        }
        if (successes == 0 && firstFailure != null) throw firstFailure
        return results
    }
}

/** 网易云元数据来源：复用现有搜索入口，把搜索结果转换成统一候选。 */
internal class NeteaseMetadataSource(
    private val searchProvider: suspend (String) -> SearchResults,
) : MetadataSource {
    override val platform: MusicPlatform = MusicPlatform.Netease

    override suspend fun search(query: String): List<TrackMetadataCandidate> = searchProvider(query).songs.map { it.toMetadataCandidate() }
}

/**
 * 共享的歌曲元数据匹配器：查询词来自本地歌名 / 歌手 / 专辑，候选来自 [MetadataSourceRegistry]；
 * 评分与版本 / 时长冲突判定集中在伴生对象，供现有封面匹配与新歌单联网适配共用。
 */
internal class TrackMetadataMatcher(
    private val sources: MetadataSourceRegistry,
    searchPermits: Int = 2,
) {
    private val permits = Semaphore(searchPermits.coerceAtLeast(1))

    suspend fun match(query: TrackMetadataQuery): TrackMetadataMatch? {
        if (!isMatchableTitle(query.name)) return null
        if (sources.isEmpty()) return null
        val title = query.name.trim()
        val artistText = query.artist.trim()
        val albumText = query.album.trim()
        val queries =
            buildList {
                add(if (isUnknownArtist(artistText)) title else "$title $artistText".trim())
                if (albumText.isNotBlank() && !isUnknownArtist(artistText)) {
                    add("$title $artistText $albumText".trim())
                }
                add(title)
            }.filter { it.isNotBlank() }.distinct()
        for (candidateQuery in queries) {
            val candidates = permits.withPermit { sources.search(candidateQuery) }
            val best = pickBest(candidates, query)
            if (best != null) return best
        }
        return null
    }

    internal companion object {
        const val MISS_TTL_MS: Long = 10 * 60_000L
        const val MIN_TITLE_SCORE: Double = 34.0
        const val ACCEPT_SCORE: Double = 60.0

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
            var best: TrackMetadataMatch? = null
            var bestDiff = Long.MAX_VALUE
            for (candidate in candidates) {
                val score =
                    matchScore(
                        name = query.name,
                        artist = query.artist,
                        durationMs = query.durationMs,
                        candidateName = candidate.name,
                        candidateArtist = candidate.artist,
                        candidateDurationMs = candidate.durationMs,
                    )
                if (score < ACCEPT_SCORE) continue
                val diff =
                    if (query.durationMs > 0L && candidate.durationMs > 0L) {
                        abs(query.durationMs - candidate.durationMs)
                    } else {
                        0L
                    }
                val current = best
                if (current == null || score > current.score || (score == current.score && diff < bestDiff)) {
                    best = TrackMetadataMatch(candidate = candidate, score = score)
                    bestDiff = diff
                }
            }
            return best
        }

        fun matchScore(
            query: TrackMetadataQuery,
            candidate: TrackMetadataCandidate,
        ): Double =
            matchScore(
                name = query.name,
                artist = query.artist,
                durationMs = query.durationMs,
                candidateName = candidate.name,
                candidateArtist = candidate.artist,
                candidateDurationMs = candidate.durationMs,
            )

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
            if (durationMs > 0L && candidateDurationMs > 0L && abs(durationMs - candidateDurationMs) > 20_000L) {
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
                        in 10_001..20_000 -> 0.0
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

        private fun splitArtists(artist: String): List<String> =
            artist
                .split('/', '&', ',', '，', '、', ';', '；')
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .ifEmpty { listOf(artist) }

        internal fun normalize(text: String): String =
            buildString {
                for (ch in text.lowercase()) {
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
                    .put("score", entry.match.score)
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
                        )
                    AdaptationCacheLookup.Matched(
                        TrackMetadataMatch(
                            candidate = candidate,
                            score = json.optDouble("score", TrackMetadataMatcher.ACCEPT_SCORE),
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
