package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song

/** 启动时解析出的播放快照，以及它是否由旧版散落字段迁移而来。 */
internal data class PlaybackRestore(
    val snapshot: PlaybackSnapshot,
    val restoredFromLegacy: Boolean,
)

/**
 * 启动恢复决策：优先解析新的完整播放快照；新快照缺失或无法解析时，再用旧版的
 * `lastSongJson` / `lastQueueJson` / `lastQueueIndex` / `lastSongPosMs` 字段拼一份快照，
 * 并把结果标记为「来自旧版」以便启动后立刻写回新格式。
 *
 * 什么都不存在（或旧版歌曲 JSON 解析不出歌曲）时返回 null，表示没有可恢复的播放状态。
 */
internal object PlaybackRestorePolicy {
    fun resolve(
        snapshotJson: String,
        legacySongJson: String,
        legacyQueueJson: String,
        legacyQueueIndex: Int,
        legacyPositionMs: Long,
        legacyPlayMode: String,
        parseLegacySong: (String) -> Song?,
    ): PlaybackRestore? {
        PlaybackSnapshotCodec.decode(snapshotJson)?.let {
            return PlaybackRestore(it, restoredFromLegacy = false)
        }
        if (legacySongJson.isBlank()) return null
        val saved = parseLegacySong(legacySongJson) ?: return null
        val snapshot =
            PlaybackSnapshotCodec.fromLegacy(
                currentSong = saved,
                queueJson = legacyQueueJson,
                queueIndex = legacyQueueIndex,
                positionMs = legacyPositionMs,
                playMode = legacyPlayMode,
            )
        return PlaybackRestore(snapshot, restoredFromLegacy = true)
    }
}
