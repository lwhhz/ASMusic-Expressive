package com.asmusic.expressive.ui.port

import com.asmusic.expressive.ui.registry.PlaylistCapabilityIds

/**
 * 根据导入歌单元数据描述来源能力；界面只读取能力，不解析元数据或平台枚举。
 * 仍有未匹配曲目时提供“重新匹配未匹配项”，全部匹配后能力自动消失。
 */
object ImportedPlaylistCapabilities {
    fun fromMetadata(metadata: Map<String, String>): Set<String> =
        if (ImportedPlaylistMeta.hasPendingEntries(metadata)) {
            setOf(PlaylistCapabilityIds.REMATCH_UNMATCHED)
        } else {
            emptySet()
        }
}
