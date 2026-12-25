package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey

/**
 * Product rules for what counts as one effective play and how local stats are grouped.
 *
 * A play only becomes valid after the listener has actually heard
 * `min(30s, 50% of the track)` of playback. Pausing does not start a new play;
 * the same session resumes accumulating active milliseconds.
 */
internal object PlaySessionPolicy {
    const val VALID_PLAY_MAX_MS = 30_000L

    fun validThresholdMs(durationMs: Long): Long =
        if (durationMs <= 0L) {
            VALID_PLAY_MAX_MS
        } else {
            minOf(VALID_PLAY_MAX_MS, (durationMs / 2L).coerceAtLeast(1L))
        }

    fun isValidPlay(
        playedMs: Long,
        durationMs: Long,
    ): Boolean = playedMs >= validThresholdMs(durationMs)

    /** Use the platform-qualified key so equal numeric ids on different platforms never collide. */
    fun songGroupKey(song: Song): String = song.platformKey

    /** First listed artist, trimmed, for display; e.g. "周杰伦 / 方文山" -> "周杰伦". */
    fun primaryArtist(song: Song): String {
        val listed =
            song.artists
                .firstOrNull()
                ?.name
                ?.trim()
                .orEmpty()
        if (listed.isNotBlank()) return listed
        return primaryArtistName(song.artist)
    }

    fun primaryArtistName(raw: String): String {
        val first =
            ARTIST_SPLIT
                .split(raw)
                .firstOrNull()
                ?.trim()
                .orEmpty()
        return first.ifBlank { raw.trim() }
    }

    /** Stable, case/space-insensitive key for merging the same artist written differently. */
    fun artistKey(song: Song): String = normalizeArtistName(primaryArtist(song))

    fun normalizeArtistName(raw: String): String = raw.trim().lowercase().replace(WHITESPACE, " ")

    private val ARTIST_SPLIT = Regex("\\s*(?:/|、|\\bfeat\\.?|\\bft\\.?)\\s*", RegexOption.IGNORE_CASE)
    private val WHITESPACE = Regex("\\s+")
}
