package com.kyant.backdrop.catalog.appstore.music

/** Lifecycle rules for the on-demand local Node service. */
object NodeLifecyclePolicy {
    /** Release Node (and its QQ / Kugou upstreams) after 5 minutes without requests. */
    const val IDLE_TIMEOUT_MS = 5 * 60_000L

    fun isIdle(
        nowElapsedMs: Long,
        lastUsedElapsedMs: Long,
    ): Boolean = lastUsedElapsedMs > 0L && nowElapsedMs - lastUsedElapsedMs >= IDLE_TIMEOUT_MS
}
