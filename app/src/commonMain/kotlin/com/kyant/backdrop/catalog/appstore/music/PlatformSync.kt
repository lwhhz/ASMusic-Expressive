package com.kyant.backdrop.catalog.appstore.music

/**
 * Runs [block] while holding a lock on [lock].
 *
 * Used by in-memory caches in [MusicState] that are written from Dispatchers.IO (search
 * results, playback) and read from both the main thread and background coroutines.
 * Android/JVM targets use a real monitor; single-threaded targets just run the block.
 */
internal expect fun <T> platformSynchronized(
    lock: Any,
    block: () -> T,
): T
