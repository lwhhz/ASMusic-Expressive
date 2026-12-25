package com.kyant.backdrop.catalog

import android.os.SystemClock
import com.kyant.backdrop.catalog.appstore.music.Song
import java.util.UUID

/** A persisted snapshot of one continuous listening session (pauses included in the same id). */
internal data class ActivePlay(
    val song: Song,
    val sessionId: String,
    val startedAtWall: Long,
    val playedMs: Long,
)

/**
 * Accumulates only the time the player reports as actually playing. Pausing and
 * resuming keeps the same session, so one track produces at most one play record.
 */
internal class PlaySessionTracker(
    private val monotonicNow: () -> Long = { SystemClock.elapsedRealtime() },
    private val wallNow: () -> Long = { System.currentTimeMillis() },
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
) {
    private var song: Song? = null
    private var sessionId: String = ""
    private var startedAtWall: Long = 0L
    private var accumulatedMs: Long = 0L
    private var playingSince: Long? = null
    private var lastSavedMs: Long = 0L
    private var saved = false

    /** Starts a new session and returns a final snapshot of the previous one, if still unsaved. */
    fun begin(song: Song): ActivePlay? {
        val previous = finish()
        this.song = song
        sessionId = idFactory()
        startedAtWall = wallNow()
        accumulatedMs = 0L
        playingSince = null
        lastSavedMs = 0L
        saved = false
        return previous
    }

    fun setPlaying(isPlaying: Boolean): ActivePlay? {
        if (song == null) return null
        val now = monotonicNow()
        if (isPlaying) {
            if (playingSince == null) playingSince = now
            return null
        }
        stopPlayingAt(now)
        return snapshotIfNeeded()
    }

    /** Called periodically while playing; persists at the threshold and every checkpoint step. */
    fun tick(): ActivePlay? {
        val currentSong = song ?: return null
        val since = playingSince ?: return null
        val total = accumulatedMs + (monotonicNow() - since).coerceAtLeast(0L)
        if (!PlaySessionPolicy.isValidPlay(total, currentSong.durationMs)) return null
        if (!saved || total - lastSavedMs >= CHECKPOINT_STEP_MS) {
            saved = true
            lastSavedMs = total
            return progress(total)
        }
        return null
    }

    /** Ends the current session and returns its final snapshot when it has not been saved yet. */
    fun finish(): ActivePlay? {
        val currentSong = song ?: return null
        stopPlayingAt(monotonicNow())
        val total = accumulatedMs
        val result =
            if (PlaySessionPolicy.isValidPlay(total, currentSong.durationMs) &&
                (!saved || total > lastSavedMs)
            ) {
                saved = true
                lastSavedMs = total
                progress(total)
            } else {
                null
            }
        song = null
        sessionId = ""
        startedAtWall = 0L
        accumulatedMs = 0L
        playingSince = null
        lastSavedMs = 0L
        saved = false
        return result
    }

    private fun stopPlayingAt(now: Long) {
        playingSince?.let { since ->
            accumulatedMs += (now - since).coerceAtLeast(0L)
            playingSince = null
        }
    }

    private fun snapshotIfNeeded(): ActivePlay? {
        val currentSong = song ?: return null
        val total = accumulatedMs
        if (!PlaySessionPolicy.isValidPlay(total, currentSong.durationMs)) return null
        if (saved && total <= lastSavedMs) return null
        saved = true
        lastSavedMs = total
        return progress(total)
    }

    private fun progress(total: Long): ActivePlay? {
        val currentSong = song ?: return null
        return ActivePlay(
            song = currentSong,
            sessionId = sessionId,
            startedAtWall = startedAtWall,
            playedMs = total,
        )
    }

    private companion object {
        const val CHECKPOINT_STEP_MS = 30_000L
    }
}
