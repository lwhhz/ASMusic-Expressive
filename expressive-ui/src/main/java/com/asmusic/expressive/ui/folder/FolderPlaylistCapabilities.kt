package com.asmusic.expressive.ui.folder

import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.asmusic.expressive.ui.registry.PlaylistCapabilityIds

/**
 * 根据来源元数据描述文件夹歌单的能力集合；界面只读取能力，不解析元数据或来源枚举。
 * 元数据中保存了文件树 URI 时，视为由持久化 SAF 目录提供，可重扫、重新授权与联网适配。
 */
object FolderPlaylistCapabilities {
    fun fromMetadata(metadata: Map<String, String>): Set<String> =
        if (FolderPlaylistMeta.treeUriOf(metadata) == null) {
            emptySet()
        } else {
            setOf(
                PlaylistCapabilityIds.RESCAN,
                PlaylistCapabilityIds.REAUTHORIZE,
                PlaylistCapabilityIds.ADAPT_METADATA,
            )
        }
}
