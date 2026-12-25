package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import org.json.JSONObject

/**
 * 切歌时把歌词与封面预热进本地缓存（从 [MusicBridgeImpl.prefetch] 抽出）：
 * 只处理网易云歌曲；歌词缓存（key 与歌词入口共用）未命中时拉取并写入非空结果；
 * 封面未缓存时拉取并落盘。取不到的内容不写缓存。
 * [I] 是平台图片类型（应用里为 ImageBitmap），便于纯逻辑单测。
 */
internal class SongPrefetcher<I>(
    private val lyricCacheKey: (Long) -> String,
    private val readLyricCache: suspend (String) -> JSONObject?,
    private val writeLyricCache: suspend (String, JSONObject) -> Unit,
    private val fetchLyric: suspend (Long) -> List<LyricLine>?,
    private val encodeLyric: (List<LyricLine>) -> JSONObject,
    private val isImageCached: suspend (String) -> Boolean,
    private val fetchImage: suspend (String) -> I?,
    private val putImage: suspend (String, I) -> Unit,
) {
    suspend fun prefetch(song: Song) {
        if (song.platform != MusicPlatform.Netease) return
        val key = lyricCacheKey(song.id)
        if (readLyricCache(key) == null) {
            fetchLyric(song.id)
                ?.takeIf { it.isNotEmpty() }
                ?.let { writeLyricCache(key, encodeLyric(it)) }
        }
        song.coverUrl?.let { url ->
            if (!isImageCached(url)) {
                fetchImage(url)?.let { putImage(url, it) }
            }
        }
    }
}
