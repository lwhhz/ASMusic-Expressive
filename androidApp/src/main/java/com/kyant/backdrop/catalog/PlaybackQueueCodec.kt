package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song
import org.json.JSONArray

/** Encodes/restores the persisted play queue snapshot for cold-start resumption. */
internal object PlaybackQueueCodec {
    private const val MAX_SAVED_ITEMS = 300
    private const val CENTER_OFFSET = 150

    fun encode(
        queue: List<Song>,
        queueIndex: Int,
    ): Pair<String, Int> {
        if (queue.isEmpty()) return "" to 0
        val saved: List<Song>
        val savedIndex: Int
        if (queue.size > MAX_SAVED_ITEMS) {
            val from = (queueIndex - CENTER_OFFSET).coerceIn(0, queue.size - MAX_SAVED_ITEMS)
            saved = queue.subList(from, from + MAX_SAVED_ITEMS).toList()
            savedIndex = (queueIndex - from).coerceIn(0, saved.lastIndex)
        } else {
            saved = queue
            savedIndex = queueIndex.coerceIn(0, saved.lastIndex)
        }
        val arr = JSONArray()
        saved.forEach { arr.put(songToJson(it)) }
        return arr.toString() to savedIndex
    }

    fun restore(
        savedSong: Song,
        raw: String,
        persistedIndex: Int,
    ): Pair<List<Song>, Int> {
        val restored =
            runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { songFromJson(it) }
                }
            }.getOrDefault(emptyList())
        if (restored.isEmpty()) return listOf(savedSong) to 0
        val atPersisted =
            restored
                .getOrNull(persistedIndex)
                ?.takeIf { it.id == savedSong.id && it.platform == savedSong.platform }
                ?.let { persistedIndex.coerceIn(0, restored.lastIndex) }
        val index =
            atPersisted
                ?: restored.indexOfFirst { it.id == savedSong.id && it.platform == savedSong.platform }
        if (index < 0) return listOf(savedSong) to 0
        return restored to index.coerceIn(0, restored.lastIndex)
    }
}
