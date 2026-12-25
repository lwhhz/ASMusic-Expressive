package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MemoryImageCachePolicy

/**
 * Thread-safe access-order LRU for decoded cover bitmaps.
 *
 * Eviction removes the eldest entry through [Iterator.remove] and reads the cached weight from
 * the entry itself. Do not look entries up in the access-order map while iterating it: `get()`
 * mutates the linked list (and modCount), which throws ConcurrentModificationException once the
 * memory cache reaches its entry/byte limit. That exception previously escaped
 * [MusicCache.image] after a successful disk decode, making cached covers fall back to the
 * placeholder.
 */
internal class ImageMemoryLru<T>(
    private val sizeOf: (T) -> Long,
    private val shouldEvict: (entries: Int, bytes: Long) -> Boolean = MemoryImageCachePolicy::shouldEvict,
) {
    private data class Entry<T>(
        val value: T,
        val bytes: Long,
    )

    private val entries = LinkedHashMap<String, Entry<T>>(32, 0.75f, true)
    private var currentBytes = 0L
    private val lock = Any()

    fun get(key: String): T? =
        synchronized(lock) {
            entries[key]?.value
        }

    fun put(
        key: String,
        value: T,
    ) {
        synchronized(lock) {
            val bytes = sizeOf(value)
            entries.put(key, Entry(value, bytes))?.let { currentBytes -= it.bytes }
            currentBytes += bytes
            val iterator = entries.entries.iterator()
            while (shouldEvict(entries.size, currentBytes) && iterator.hasNext()) {
                val entry = iterator.next()
                currentBytes -= entry.value.bytes
                iterator.remove()
            }
            if (currentBytes < 0L) currentBytes = 0L
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            currentBytes = 0L
        }
    }

    internal fun size(): Int = synchronized(lock) { entries.size }

    internal fun bytes(): Long = synchronized(lock) { currentBytes }

    internal fun keysOldestFirst(): List<String> = synchronized(lock) { entries.keys.toList() }
}
