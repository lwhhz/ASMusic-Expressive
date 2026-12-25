package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song

/**
 * 下一首预热缓存的前置判断与取流（从 [MusicBridgeImpl.prefetchSongCache] 抽出）：
 * 关闭「预取下一首」或当前不是免流量网络、本地歌曲 / 已下载歌曲、目标音质已有完整缓存时都跳过；
 * 取不到流就放弃，取到后交给 [prefetchToCache] 在不打断播放的情况下预热。
 */
internal class PlaybackPrefetcher(
    private val prefetchEnabled: () -> Boolean,
    private val unmetered: () -> Boolean,
    private val isLocalOrDownloaded: (Song) -> Boolean,
    private val targetQuality: () -> String,
    private val hasCompleteCache: (Song, String) -> Boolean,
    private val resolveUrl: suspend (Song) -> String?,
    private val prefetchToCache: (Long, String, String) -> Unit,
) {
    suspend fun prefetch(song: Song) {
        if (!prefetchEnabled() || !unmetered()) return
        if (isLocalOrDownloaded(song)) return
        val quality = targetQuality()
        if (hasCompleteCache(song, quality)) return
        val url = resolveUrl(song) ?: return
        prefetchToCache(song.id, quality, url)
    }
}
