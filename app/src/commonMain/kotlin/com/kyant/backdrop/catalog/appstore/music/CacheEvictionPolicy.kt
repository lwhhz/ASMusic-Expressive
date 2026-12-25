package com.kyant.backdrop.catalog.appstore.music

/** Headroom policy for the audio span cache: evict in batches down to 90% of the limit. */
object CacheEvictionPolicy {
    fun targetBytes(limitBytes: Long): Long {
        if (limitBytes <= 0L) return 0L
        return limitBytes / 10L * 9L + (limitBytes % 10L) * 9L / 10L
    }

    fun shouldEvict(
        limitBytes: Long,
        currentBytes: Long,
    ): Boolean = limitBytes > 0L && currentBytes > limitBytes
}

/** In-memory cover-image cache limits, shared by MusicCache and its boundary tests. */
object MemoryImageCachePolicy {
    const val MAX_ENTRIES = 128
    const val MAX_BYTES = 36L * 1024 * 1024

    fun shouldEvict(
        entryCount: Int,
        currentBytes: Long,
    ): Boolean = entryCount > MAX_ENTRIES || currentBytes > MAX_BYTES
}
