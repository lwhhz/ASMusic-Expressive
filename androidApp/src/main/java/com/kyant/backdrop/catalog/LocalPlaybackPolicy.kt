package com.kyant.backdrop.catalog

import com.asmusic.expressive.ui.folder.SafTreeUris
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song

/**
 * 本地播放 URI 的纯逻辑判定：`content://` 只接受 MediaStore 或当前持久授权文档树下的 SAF 文档，
 * `file://` 只接受旧版下载索引里登记过的文件，其他任意 `content://` 与 scheme 一律拒绝。
 */
internal object LocalPlaybackPolicy {
    fun canPlay(
        value: String,
        mediaStoreAuthority: String,
        persistedReadTrees: List<String>,
        isIndexedDownload: (String) -> Boolean,
    ): Boolean {
        val trimmed = value.trim()
        val separator = trimmed.indexOf("://")
        if (separator <= 0) return false
        val scheme = trimmed.substring(0, separator).lowercase()
        val rest = trimmed.substring(separator + 3)
        return when (scheme) {
            "content" -> {
                val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
                authority == mediaStoreAuthority ||
                    SafTreeUris.isDocumentUnderAnyTree(trimmed, persistedReadTrees)
            }

            "file" -> {
                isIndexedDownload(trimmed)
            }

            else -> {
                false
            }
        }
    }

    /**
     * 本地歌曲里属于 SAF 文档、但 [isReadable] 判定当前不可读的 sourceId 集合（去重）。
     * MediaStore 与旧版 `file://` 下载不在此处探测，保持原有播放行为。
     */
    fun unreadableLocalDocuments(
        songs: List<Song>,
        isReadable: (String) -> Boolean,
    ): Set<String> =
        songs
            .asSequence()
            .filter { it.platform == MusicPlatform.Local && SafTreeUris.isDocumentUri(it.sourceId) }
            .map { it.sourceId }
            .distinct()
            .filterNot(isReadable)
            .toSet()
}
