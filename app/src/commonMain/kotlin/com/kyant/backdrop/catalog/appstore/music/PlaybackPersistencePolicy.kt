package com.kyant.backdrop.catalog.appstore.music

/**
 * Event-driven persistence rules for the last loaded song/position. While playback
 * is paused nothing is written periodically; during playback progress is checkpointed
 * at most once every 20 seconds, with immediate saves on song changes, pause, seek
 * and release.
 */
object PlaybackPersistencePolicy {
    const val PROGRESS_INTERVAL_MS = 20_000L

    fun shouldPersistProgress(
        nowMs: Long,
        lastPersistMs: Long,
        playing: Boolean,
    ): Boolean {
        if (!playing) return false
        if (lastPersistMs <= 0L) return true
        return nowMs - lastPersistMs >= PROGRESS_INTERVAL_MS
    }

    /** Don't restore a track right at its end as a finished position. */
    fun normalizedPosition(
        positionMs: Long,
        durationMs: Long,
    ): Long {
        if (positionMs <= 0L) return 0L
        if (durationMs <= 0L) return positionMs
        if (positionMs >= durationMs - 1_000L) return 0L
        return positionMs.coerceAtMost(durationMs)
    }
}
