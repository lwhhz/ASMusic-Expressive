package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.AudioQuality
import com.kyant.backdrop.catalog.appstore.music.PlayMode
import com.kyant.backdrop.catalog.appstore.music.PlaybackPersistencePolicy
import com.kyant.backdrop.catalog.appstore.music.Song
import org.json.JSONArray
import org.json.JSONObject

/** Extra playback state that is not part of the normal up-next queue. */
data class PlaybackSourceContext(
    val heartMode: Boolean = false,
    val heartModeFromHome: Boolean = false,
    val heartSavedQueue: List<Song> = emptyList(),
    val heartSavedIndex: Int = 0,
)

/** Complete state needed to restore the player bar/queue after a cold start. */
data class PlaybackSnapshot(
    val currentSong: Song,
    val queue: List<Song>,
    val queueIndex: Int,
    val playMode: PlayMode,
    val positionMs: Long,
    val qualityOverride: String? = null,
    val currentQualityLevel: String? = null,
    val source: PlaybackSourceContext = PlaybackSourceContext(),
)

/**
 * Versioned JSON codec for [PlaybackSnapshot]. The queue itself is windowed through
 * [PlaybackQueueCodec] so oversized playlists stay bounded just like before.
 */
internal object PlaybackSnapshotCodec {
    private const val VERSION = 1

    fun encode(snapshot: PlaybackSnapshot): String {
        val current = snapshot.currentSong
        val sourceQueue = snapshot.queue.ifEmpty { listOf(current) }
        val sourceIndex = if (snapshot.queue.isEmpty()) 0 else snapshot.queueIndex
        val (queueJson, queueIndex) = PlaybackQueueCodec.encode(sourceQueue, sourceIndex)
        val source = snapshot.source
        val (heartQueueJson, heartQueueIndex) =
            PlaybackQueueCodec.encode(
                source.heartSavedQueue,
                source.heartSavedIndex,
            )
        return JSONObject()
            .put("version", VERSION)
            .put("current", songToJson(current))
            .put("queue", queueJson)
            .put("queueIndex", queueIndex)
            .put("playMode", snapshot.playMode.name)
            .put(
                "positionMs",
                PlaybackPersistencePolicy.normalizedPosition(
                    snapshot.positionMs,
                    current.durationMs,
                ),
            ).put("qualityOverride", snapshot.qualityOverride ?: JSONObject.NULL)
            .put("currentQualityLevel", snapshot.currentQualityLevel ?: JSONObject.NULL)
            .put(
                "source",
                JSONObject()
                    .put("heartMode", source.heartMode)
                    .put("heartModeFromHome", source.heartModeFromHome)
                    .put("heartSavedQueue", heartQueueJson)
                    .put("heartSavedIndex", heartQueueIndex),
            ).toString()
    }

    fun decode(raw: String): PlaybackSnapshot? {
        if (raw.isBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            val current =
                obj.optJSONObject("current")?.let { songFromJson(it) }
                    ?: return null
            val (queue, index) =
                PlaybackQueueCodec.restore(
                    current,
                    obj.optString("queue", ""),
                    obj.optInt("queueIndex", 0),
                )
            val mode =
                PlayMode.entries.firstOrNull { it.name == obj.optString("playMode") }
                    ?: PlayMode.LoopAll
            val position =
                PlaybackPersistencePolicy.normalizedPosition(
                    obj.optLong("positionMs", 0L),
                    current.durationMs,
                )
            val sourceObj = obj.optJSONObject("source")
            val heartQueue = decodeSongs(sourceObj?.optString("heartSavedQueue").orEmpty())
            val heartIndex =
                if (heartQueue.isEmpty()) {
                    0
                } else {
                    sourceObj?.optInt("heartSavedIndex", 0)!!.coerceIn(0, heartQueue.lastIndex)
                }
            PlaybackSnapshot(
                currentSong = current,
                queue = queue,
                queueIndex = index,
                playMode = mode,
                positionMs = position,
                qualityOverride = optionalString(obj, "qualityOverride"),
                currentQualityLevel =
                    optionalString(obj, "currentQualityLevel")
                        ?.takeIf { level -> AudioQuality.entries.any { it.level == level } },
                source =
                    PlaybackSourceContext(
                        heartMode = sourceObj?.optBoolean("heartMode", false) ?: false,
                        heartModeFromHome = sourceObj?.optBoolean("heartModeFromHome", false) ?: false,
                        heartSavedQueue = heartQueue,
                        heartSavedIndex = heartIndex,
                    ),
            )
        }.getOrNull()
    }

    /** Builds a snapshot from the pre-snapshot keys for a one-time upgrade. */
    fun fromLegacy(
        currentSong: Song,
        queueJson: String,
        queueIndex: Int,
        positionMs: Long,
        playMode: String?,
        qualityOverride: String? = null,
    ): PlaybackSnapshot {
        val (queue, index) = PlaybackQueueCodec.restore(currentSong, queueJson, queueIndex)
        return PlaybackSnapshot(
            currentSong = currentSong,
            queue = queue,
            queueIndex = index,
            playMode =
                PlayMode.entries.firstOrNull { it.name == playMode }
                    ?: PlayMode.LoopAll,
            positionMs =
                PlaybackPersistencePolicy.normalizedPosition(
                    positionMs,
                    currentSong.durationMs,
                ),
            qualityOverride = qualityOverride,
        )
    }

    private fun optionalString(
        obj: JSONObject,
        key: String,
    ): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optString(key).takeIf { it.isNotBlank() }
    }

    private fun decodeSongs(raw: String): List<Song> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { songFromJson(it) }
            }
        }.getOrDefault(emptyList())
    }
}
