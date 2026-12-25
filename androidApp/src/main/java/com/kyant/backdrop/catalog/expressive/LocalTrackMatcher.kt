package com.kyant.backdrop.catalog.expressive

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/** A local/downloaded song matched to an online catalogue entry for its cover and lyrics. */
internal data class OnlineTrackMatch(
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

internal interface OnlineMatchStorage {
    fun read(key: String): String?

    fun write(
        key: String,
        value: String,
    )
}

/**
 * 本地歌曲在线匹配：按「歌名 + 歌手 + 时长」在网易云搜索结果里选最可信的一条，
 * 用来给本地文件补在线封面与歌词。
 *
 * - 结果写入内存与持久化 [storage]，重启后无需重复搜索；
 * - 同一首歌的并发请求共享同一个搜索任务，网络请求由 [searchPermits] 限流；
 * - 匹配失败只短期记忆（[MISS_TTL_MS]），避免每次刷新封面都重复请求。
 */
internal class LocalTrackMatcher(
    private val storage: OnlineMatchStorage,
    private val search: suspend (String) -> SearchResults,
    private val scope: CoroutineScope,
    searchPermits: Int = 2,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    private val memory = ConcurrentHashMap<String, OnlineTrackMatch>()
    private val misses = ConcurrentHashMap<String, Long>()
    private val inFlight = ConcurrentHashMap<String, Deferred<OnlineTrackMatch?>>()
    private val gate = Mutex()
    private val permits = Semaphore(searchPermits.coerceAtLeast(1))

    fun cached(
        name: String,
        artist: String,
        durationMs: Long,
    ): OnlineTrackMatch? {
        val key = matchKey(name, artist, durationMs)
        memory[key]?.let { return it }
        val stored = storage.read(key) ?: return null
        val parsed = decode(stored) ?: return null
        memory[key] = parsed
        return parsed
    }

    suspend fun match(
        name: String,
        artist: String,
        durationMs: Long,
    ): OnlineTrackMatch? {
        if (!TrackMetadataMatcher.isMatchableTitle(name)) return null
        val key = matchKey(name, artist, durationMs)
        cached(name, artist, durationMs)?.let { return it }
        val lastMiss = misses[key]
        if (lastMiss != null && now() - lastMiss < MISS_TTL_MS) return null
        val job =
            gate.withLock {
                cached(name, artist, durationMs)?.let { return@withLock null }
                inFlight[key] ?: scope
                    .async(start = CoroutineStart.LAZY) {
                        try {
                            val found = searchWithPermits(name, artist, durationMs)
                            if (found != null) {
                                memory[key] = found
                                storage.write(key, encode(found))
                                misses.remove(key)
                            } else {
                                misses[key] = now()
                            }
                            found
                        } finally {
                            inFlight.remove(key)
                        }
                    }.also {
                        inFlight[key] = it
                        it.start()
                    }
            }
        return job?.await() ?: cached(name, artist, durationMs)
    }

    private suspend fun searchWithPermits(
        name: String,
        artist: String,
        durationMs: Long,
    ): OnlineTrackMatch? =
        permits.withPermit {
            val title = name.trim()
            val artistText = artist.trim()
            val query = if (TrackMetadataMatcher.isUnknownArtist(artistText)) title else "$title $artistText".trim()
            for (q in listOf(query, title).distinct()) {
                val result = runCatching { search(q) }.getOrNull() ?: continue
                val best = pickBest(result.songs, title, artistText, durationMs)
                if (best != null) return@withPermit best.toMatch()
            }
            null
        }

    internal companion object {
        private const val MISS_TTL_MS = TrackMetadataMatcher.MISS_TTL_MS

        fun matchKey(
            name: String,
            artist: String,
            durationMs: Long,
        ): String {
            val title = TrackMetadataMatcher.normalize(name)
            val artistKey = if (TrackMetadataMatcher.isUnknownArtist(artist)) "" else TrackMetadataMatcher.normalize(artist)
            val bucket = if (durationMs > 0L) durationMs / 5_000L else 0L
            return "$title|$artistKey|$bucket"
        }

        fun pickBest(
            candidates: List<Song>,
            name: String,
            artist: String,
            durationMs: Long,
        ): Song? {
            val best =
                TrackMetadataMatcher.pickBest(
                    candidates = candidates.map { it.toMetadataCandidate() },
                    query = TrackMetadataQuery(name = name, artist = artist, durationMs = durationMs),
                ) ?: return null
            val candidate = best.candidate
            return candidates.firstOrNull { song ->
                song.platform == candidate.platform &&
                    song.sourceId.ifBlank { song.id.toString() } == candidate.sourceId
            } ?: candidate.toSong()
        }

        internal fun matchScore(
            name: String,
            artist: String,
            durationMs: Long,
            candidateName: String,
            candidateArtist: String,
            candidateDurationMs: Long,
        ): Double =
            TrackMetadataMatcher.matchScore(
                name = name,
                artist = artist,
                durationMs = durationMs,
                candidateName = candidateName,
                candidateArtist = candidateArtist,
                candidateDurationMs = candidateDurationMs,
            )

        private fun Song.toMatch(): OnlineTrackMatch =
            OnlineTrackMatch(
                platform = platform,
                sourceId = sourceId.ifBlank { id.toString() },
                name = name,
                artist = artist,
                album = album,
                durationMs = durationMs,
                coverUrl = coverUrl,
            )

        private fun encode(match: OnlineTrackMatch): String =
            JSONObject()
                .put("platform", match.platform.id)
                .put("sourceId", match.sourceId)
                .put("name", match.name)
                .put("artist", match.artist)
                .put("album", match.album)
                .put("durationMs", match.durationMs)
                .put("coverUrl", match.coverUrl.orEmpty())
                .toString()

        private fun decode(raw: String): OnlineTrackMatch? =
            runCatching {
                val json = JSONObject(raw)
                val platform =
                    MusicPlatform
                        .fromId(json.optString("platform"))
                        ?.takeIf { it != MusicPlatform.Local }
                        ?: return@runCatching null
                val sourceId = json.optString("sourceId").trim()
                if (sourceId.isBlank()) return@runCatching null
                OnlineTrackMatch(
                    platform = platform,
                    sourceId = sourceId,
                    name = json.optString("name"),
                    artist = json.optString("artist"),
                    album = json.optString("album"),
                    durationMs = json.optLong("durationMs", 0L),
                    coverUrl = json.optString("coverUrl").takeIf { it.isNotBlank() },
                )
            }.getOrNull()
    }
}
