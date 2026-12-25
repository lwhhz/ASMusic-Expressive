package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.BoundedCache
import com.kyant.backdrop.catalog.appstore.music.CommentItem
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.SongQuality
import org.json.JSONObject

/**
 * 网易云歌曲的评论列表与可选音质查询。
 *
 * 从 [MusicBridgeImpl.comments]、[MusicBridgeImpl.allComments]、[MusicBridgeImpl.songQualities] 抽出：
 * - 评论：一天 TTL 内命中直接返回并后台静默刷新；没有评论就是没有，不再回落到占位评论；
 * - 全部评论：缓存优先，拉取失败则退回 [comments]；
 * - 可选音质：进程内 [BoundedCache] 缓存并同步到 [MusicState.availableQualities]。
 * 非网易云歌曲（合成 id）不请求接口，直接返回空。
 */
internal class SongExtrasRepository(
    private val state: MusicState,
    private val isForeignSong: (Long) -> Boolean,
    private val readCache: suspend (String, Long) -> JSONObject?,
    private val writeCache: suspend (String, JSONObject) -> Unit,
    private val refreshCommentsInBackground: (String, suspend () -> List<CommentItem>?) -> Unit,
    private val fetchComments: suspend (Long) -> List<CommentItem>?,
    private val fetchAllComments: suspend (Long) -> List<CommentItem>?,
    private val fetchQualities: suspend (Long) -> List<SongQuality>?,
    qualityCacheCapacity: Int = DEFAULT_QUALITY_CACHE_SIZE,
) {
    private val qualityCache = BoundedCache<Long, List<SongQuality>>(qualityCacheCapacity)

    suspend fun comments(id: Long): List<CommentItem> {
        if (isForeignSong(id)) return emptyList()
        val key = "comments:$id"
        readCache(key, TTL_DAY)?.let { cached ->
            val value = commentsFromJson(cached)
            if (value.isNotEmpty()) {
                refreshCommentsInBackground(key) { fetchComments(id) }
                return value
            }
        }
        val fresh = fetchComments(id)
        if (!fresh.isNullOrEmpty()) writeCache(key, commentsToJson(fresh))
        readCache(key, Long.MAX_VALUE)?.let { stale ->
            val value = commentsFromJson(stale)
            if (value.isNotEmpty()) return value
        }
        // 没有评论就是没有：不再回落到占位评论，否则新歌会显示几条不存在的热门评论。
        return fresh.orEmpty()
    }

    suspend fun allComments(id: Long): List<CommentItem> {
        if (isForeignSong(id)) return emptyList()
        val key = "allcomments2:$id"
        readCache(key, TTL_DAY)?.let { cached ->
            val value = commentsFromJson(cached)
            if (value.isNotEmpty()) return value
        }
        val fresh = fetchAllComments(id)
        if (!fresh.isNullOrEmpty()) {
            writeCache(key, commentsToJson(fresh))
            return fresh
        }
        return comments(id)
    }

    suspend fun songQualities(id: Long): List<SongQuality> {
        if (isForeignSong(id)) return emptyList()
        qualityCache[id]?.let {
            state.availableQualities = it
            return it
        }
        val list = runCatching { fetchQualities(id) }.getOrNull().orEmpty()
        if (list.isNotEmpty()) qualityCache.put(id, list)
        state.availableQualities = list
        return list
    }

    private companion object {
        const val TTL_DAY = 24 * 3_600_000L
        const val DEFAULT_QUALITY_CACHE_SIZE = 300
    }
}
