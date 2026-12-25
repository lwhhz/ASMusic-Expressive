package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.PlayStats
import com.kyant.backdrop.catalog.appstore.music.Playlist
import com.kyant.backdrop.catalog.appstore.music.Song
import org.json.JSONObject

/**
 * 通用「缓存优先 + 后台静默刷新 + 失败回落旧缓存」读取器。
 *
 * 从 [MusicBridgeImpl] 的 cache helpers（cachedSongs / cachedPlaylists / remoteStats /
 * refreshInBackground）抽出，供新歌新碟、每日推荐、排行榜、个人歌单、专辑歌曲、歌手歌曲、
 * 搜索页与统计等查询复用：
 * - TTL 内命中立即返回，同时后台重拉一次，下次访问即为最新；
 * - 新结果为空时不覆盖已有缓存（`keepWhenEmpty`）；
 * - 拉取失败或结果为空时回落到过期旧缓存，避免页面突然变空。
 *
 * 后台任务调度通过 [launchBackground] 注入，单测可同步执行断言。
 */
internal class CacheFirstLoader(
    private val cache: MusicCache,
    private val fetchStats: suspend () -> PlayStats?,
    private val launchBackground: (suspend () -> Unit) -> Unit,
    private val statsKey: String = "stats",
    private val ttlHour: Long = 3_600_000L,
    private val ttlShort: Long = 6 * ttlHour,
    private val ttlWeek: Long = 7 * 24 * ttlHour,
) {
    suspend fun cachedSongs(
        key: String,
        ttlMs: Long = ttlWeek,
        allowEmpty: Boolean = false,
        fetch: suspend () -> List<Song>?,
    ): List<Song>? {
        cache.read(key, ttlMs)?.let { cached ->
            val value = songsFromJson(cached)
            if (value.isNotEmpty() || allowEmpty) {
                refreshInBackground(
                    key,
                    fetch = { fetch() },
                    encode = { songsToJson(it) },
                    keepWhenEmpty = value.isNotEmpty(),
                )
                return value
            }
        }
        val fresh = fetch()
        if (fresh != null && (fresh.isNotEmpty() || allowEmpty)) {
            cache.write(key, songsToJson(fresh))
            return fresh
        }
        // Network failed — serve whatever we had, even if it is past its TTL.
        cache.read(key)?.let { stale ->
            val value = songsFromJson(stale)
            if (value.isNotEmpty() || allowEmpty) return value
        }
        return null
    }

    suspend fun cachedPlaylists(
        key: String,
        fallback: List<Playlist>,
        ttlMs: Long = ttlShort,
        fetch: suspend () -> List<Playlist>?,
    ): List<Playlist> {
        cache.read(key, ttlMs)?.let { cached ->
            val value = playlistsFromJson(cached)
            if (value.isNotEmpty()) {
                refreshInBackground(key, fetch = { fetch() }, encode = { playlistsToJson(it) })
                return value
            }
        }
        val fresh = fetch()
        if (!fresh.isNullOrEmpty()) {
            cache.write(key, playlistsToJson(fresh))
            return fresh
        }
        cache.read(key)?.let { stale ->
            val value = playlistsFromJson(stale)
            if (value.isNotEmpty()) return value
        }
        return fallback
    }

    suspend fun remoteStats(): PlayStats? {
        cache.read(statsKey, ttlHour)?.let { cached ->
            statsFromJson(cached)?.let { value ->
                refreshInBackground(statsKey, fetch = { fetchStats() }, encode = { statsToJson(it) })
                return value
            }
        }
        val fresh = fetchStats()
        if (fresh != null) {
            cache.write(statsKey, statsToJson(fresh))
            return fresh
        }
        return cache.read(statsKey)?.let { statsFromJson(it) }
    }

    /**
     * Return cached data immediately, then update the entry in the background so the
     * next visit is fresh even though this one was instant.
     */
    fun <T> refreshInBackground(
        key: String,
        fetch: suspend () -> T?,
        encode: (T) -> JSONObject,
        keepWhenEmpty: Boolean = false,
    ) {
        launchBackground {
            val fresh = runCatching { fetch() }.getOrNull() ?: return@launchBackground
            if (!keepWhenEmpty && fresh is List<*> && fresh.isEmpty()) return@launchBackground
            runCatching { cache.write(key, encode(fresh)) }
        }
    }
}
