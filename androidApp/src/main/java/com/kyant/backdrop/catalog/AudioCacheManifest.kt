package com.kyant.backdrop.catalog

import android.content.Context
import org.json.JSONObject

/**
 * Small index describing which audio-cache keys were fully prefetched.
 *
 * The cache itself can contain partial spans after an interrupted prefetch or a
 * playback failure, so "some bytes exist" is not enough to skip URL resolution.
 * An entry is only written after a prefetch reached EOF, together with the total
 * byte count; [MusicPlayer.hasCompleteCache] additionally verifies that the
 * SimpleCache spans still cover the whole file.
 */
class AudioCacheManifest(
    context: Context,
    prefsName: String = "audio_cache_manifest",
) {
    data class Entry(
        val url: String,
        val totalBytes: Long,
        val complete: Boolean,
        val updatedAt: Long,
    )

    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    @Synchronized
    fun get(key: String): Entry? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val total = json.optLong("totalBytes", 0L)
            if (total <= 0L) return null
            Entry(
                url = json.optString("url"),
                totalBytes = total,
                complete = json.optBoolean("complete", false),
                updatedAt = json.optLong("updatedAt", 0L),
            )
        }.getOrNull()
    }

    @Synchronized
    fun markComplete(
        key: String,
        url: String,
        totalBytes: Long,
    ) {
        if (totalBytes <= 0L) return
        val json =
            JSONObject()
                .put("url", url)
                .put("totalBytes", totalBytes)
                .put("complete", true)
                .put("updatedAt", System.currentTimeMillis())
        prefs.edit().putString(key, json.toString()).apply()
        pruneIfNeeded()
    }

    @Synchronized
    fun remove(key: String) {
        if (prefs.contains(key)) prefs.edit().remove(key).apply()
    }

    @Synchronized
    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun pruneIfNeeded() {
        val all = prefs.all
        if (all.size <= MAX_ENTRIES) return
        val oldest =
            all.entries
                .filter { it.key != "cache_policy_version" }
                .mapNotNull { (key, value) ->
                    val updatedAt =
                        (value as? String)?.let { raw ->
                            runCatching { JSONObject(raw).optLong("updatedAt", 0L) }.getOrDefault(0L)
                        } ?: 0L
                    key to updatedAt
                }.sortedBy { it.second }
                .take(all.size - MAX_ENTRIES)
        val editor = prefs.edit()
        oldest.forEach { editor.remove(it.first) }
        editor.apply()
    }

    private companion object {
        const val MAX_ENTRIES = 500
    }
}
