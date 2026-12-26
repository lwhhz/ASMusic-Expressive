package com.kyant.backdrop.catalog.appstore.music

/**
 * Thread-safe bounded FIFO map for [MusicState]'s in-memory song / platform caches.
 *
 * - Writes are serialized, so concurrent searches / playback cannot corrupt the map.
 * - Updating an existing key keeps its position and never evicts another entry.
 * - Reads return values or immutable snapshots, so callers can iterate without holding
 *   the lock and without hitting ConcurrentModificationException.
 */
class BoundedCache<K : Any, V : Any>(
    private val maxSize: Int,
) {
    private val lock = Any()
    private val map = LinkedHashMap<K, V>()

    val size: Int
        get() = platformSynchronized(lock) { map.size }

    operator fun get(key: K): V? = platformSynchronized(lock) { map[key] }

    fun containsKey(key: K): Boolean = platformSynchronized(lock) { map.containsKey(key) }

    fun put(
        key: K,
        value: V,
    ) {
        platformSynchronized(lock) {
            if (!map.containsKey(key) && map.size >= maxSize) {
                map.keys.firstOrNull()?.let { map.remove(it) }
            }
            map[key] = value
        }
    }

    fun remove(key: K) {
        platformSynchronized(lock) { map.remove(key) }
    }

    /** Snapshot of keys in insertion order. */
    fun keys(): List<K> = platformSynchronized(lock) { map.keys.toList() }

    /** Snapshot of entries in insertion order. */
    fun entries(): List<Pair<K, V>> = platformSynchronized(lock) { map.entries.map { it.key to it.value } }

    fun clear() {
        platformSynchronized(lock) { map.clear() }
    }
}
