package com.kyant.backdrop.catalog.appstore.music

/**
 * Monotonic request generation for manual quality switches. Every new switch
 * invalidates older in-flight work; only the latest generation may touch the
 * player state or replace the current stream.
 */
class PlaybackQualitySwitchGate {
    private var generation: Long = 0L

    @Synchronized
    fun begin(): Long {
        generation += 1
        return generation
    }

    @Synchronized
    fun isCurrent(token: Long): Boolean = token == generation

    /** Invalidate any pending switch, e.g. when the song or queue changes. */
    @Synchronized
    fun invalidate() {
        generation += 1
    }
}
