package com.kyant.backdrop.catalog

/**
 * Approximate per-key LRU order for the audio cache evictor. Actions like adding or
 * touching a span move just that key to the newest position, so eviction walks keys
 * from oldest to newest without re-sorting or scanning the entire cache every time.
 */
class ApproxLruTracker {
    private val entries = LinkedHashMap<String, Long>(64, 0.75f, true)

    @Synchronized
    fun seed(sortedOldestFirst: List<Pair<String, Long>>) {
        for ((key, timestamp) in sortedOldestFirst) {
            if (!entries.containsKey(key)) entries[key] = timestamp
        }
    }

    @Synchronized
    fun touch(
        key: String,
        now: Long = System.currentTimeMillis(),
    ) {
        entries.remove(key)
        entries[key] = now
    }

    @Synchronized
    fun remove(key: String) {
        entries.remove(key)
    }

    @Synchronized
    fun contains(key: String): Boolean = entries.containsKey(key)

    /** Snapshot in eviction order: least recently touched first. */
    @Synchronized
    fun snapshotOldestFirst(): List<String> = entries.keys.toList()
}
