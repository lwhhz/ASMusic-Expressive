package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.Song
import org.json.JSONArray
import org.json.JSONObject

/**
 * 平台索引（合成 id → 平台/源 id）的恢复与落盘。
 *
 * 从 `MusicBridgeImpl` 抽出的“记住歌曲”持久化职责：
 * - [restore]：启动时把上次保存的索引灌回 [MusicState.platformIndex]；
 * - [onSongRemembered]：搜索/播放记住非网易云歌曲时，限流把最新索引写回设置。
 *
 * 内存索引上限 2000 条，但落盘只取最新 [MAX_PERSISTED] 条，避免搜索一次几十首歌
 * 就反复写入整份设置；写入限流到 [SAVE_INTERVAL_MS] 一次，并且判定与计时在同一把锁内，
 * 并发搜索不会同时触发多次写入。
 */
internal class PlatformIndexStore(
    private val read: () -> String,
    private val write: (String) -> Unit,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    constructor(config: AppConfig, now: () -> Long = { System.currentTimeMillis() }) : this(
        read = { config.platformIndex },
        write = { config.platformIndex = it },
        now = now,
    )

    private val lock = Any()
    private var lastSaveAt = 0L

    /** 从设置恢复合成 id 索引；坏数据直接忽略，不影响启动。 */
    fun restore(state: MusicState) {
        val raw = runCatching { read() }.getOrNull()
        if (raw.isNullOrBlank() || raw == "[]") return
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val platform = MusicPlatform.fromId(item.optString("p")) ?: continue
                val id = item.optLong("id", 0L)
                if (id == 0L) continue
                state.rememberPlatform(id, platform, item.optString("s"))
            }
        }
    }

    /** 导出索引（最多 [MAX_PERSISTED] 条，最新的在后）以便重启后识别非网易云歌曲。 */
    fun encode(state: MusicState): String {
        val snapshot = state.platformIndex.entries()
        val arr = JSONArray()
        for (i in (snapshot.size - MAX_PERSISTED).coerceAtLeast(0) until snapshot.size) {
            val (id, ref) = snapshot[i]
            arr.put(JSONObject().put("id", id).put("p", ref.platform.id).put("s", ref.sourceId))
        }
        return arr.toString()
    }

    /**
     * 歌曲进入 [MusicState.songCache] 后调用（见 `MusicBridge.onSongRemembered`）。
     * 网易云 id 不需要索引；非网易云索引写入很频繁（搜索一次几十首），限流到
     * [SAVE_INTERVAL_MS] 写一次。
     */
    fun onSongRemembered(
        state: MusicState,
        song: Song,
    ) {
        if (song.platform == MusicPlatform.Netease) return
        val t = now()
        synchronized(lock) {
            if (t - lastSaveAt < SAVE_INTERVAL_MS) return
            lastSaveAt = t
        }
        runCatching { write(encode(state)) }
    }

    companion object {
        const val MAX_PERSISTED = 500
        const val SAVE_INTERVAL_MS = 30_000L
    }
}
