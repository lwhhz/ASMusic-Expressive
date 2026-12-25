package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song

/**
 * 启动时的播放快照恢复（从 [MusicBridgeImpl.initState] 的恢复段抽出）：
 * 只有当前没有歌曲时才尝试恢复；先用 [PlaybackRestorePolicy] 决定用新快照还是旧版字段拼出的快照，
 * 再回调 [applySnapshot] 把快照写进内存状态；解码 / 应用过程中任何异常都视作「没有可恢复状态」。
 */
internal class PlaybackSnapshotRestorer(
    private val inputs: () -> Inputs,
    private val decodeSong: (String) -> Song?,
    private val applySnapshot: (PlaybackSnapshot) -> Unit,
) {
    data class Inputs(
        val hasCurrentSong: Boolean,
        val rawSnapshotJson: String,
        val legacySongJson: String,
        val legacyQueueJson: String,
        val legacyQueueIndex: Int,
        val legacyPositionMs: Long,
        val legacyPlayMode: String,
    )

    sealed interface Outcome {
        /** 当前已有歌曲，不覆盖。 */
        data object Skipped : Outcome

        /** 没有快照、解析失败或应用失败。 */
        data object Unavailable : Outcome

        data class Restored(
            val snapshot: PlaybackSnapshot,
            val fromLegacy: Boolean,
            val rawSnapshotJson: String,
        ) : Outcome
    }

    fun restore(): Outcome {
        val input = runCatching { inputs() }.getOrNull() ?: return Outcome.Unavailable
        if (input.hasCurrentSong) return Outcome.Skipped
        val restored =
            runCatching {
                PlaybackRestorePolicy.resolve(
                    snapshotJson = input.rawSnapshotJson,
                    legacySongJson = input.legacySongJson,
                    legacyQueueJson = input.legacyQueueJson,
                    legacyQueueIndex = input.legacyQueueIndex,
                    legacyPositionMs = input.legacyPositionMs,
                    legacyPlayMode = input.legacyPlayMode,
                    parseLegacySong = decodeSong,
                )
            }.getOrNull() ?: return Outcome.Unavailable
        val applied = runCatching { applySnapshot(restored.snapshot) }.isSuccess
        if (!applied) return Outcome.Unavailable
        return Outcome.Restored(
            snapshot = restored.snapshot,
            fromLegacy = restored.restoredFromLegacy,
            rawSnapshotJson = input.rawSnapshotJson,
        )
    }
}
