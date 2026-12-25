package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey

/**
 * 批量下载的纯规则：
 * - [batch]：本地歌曲不需要下载（提示「已在本机」），同一批里按 platformKey 去重；
 * - [summary]：批量结束后的统计提示；有失败时追加检查音源 / 网络 / 存储空间的提醒。
 */
internal object DownloadPolicy {
    fun batch(songs: List<Song>): List<Song> = songs.filter { it.platform != MusicPlatform.Local }.distinctBy { it.platformKey }

    fun summary(
        saved: Int,
        skipped: Int,
        failed: Int,
    ): String =
        "已下载 $saved 首，已存在 $skipped 首，失败 $failed 首" +
            if (failed > 0) "。请检查音源、网络和存储空间" else ""
}
