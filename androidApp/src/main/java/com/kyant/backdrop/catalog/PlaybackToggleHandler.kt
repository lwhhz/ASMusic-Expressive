package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song

/**
 * 播放 / 暂停切换（从 [MusicBridgeImpl.toggle] 抽出）：
 * 没有当前歌曲时什么都不做；冷启动恢复出来的歌曲还没装媒体项时，按上次位置重新起播并同步待处理寻址与状态位置；
 * 已有媒体项时直接交给播放器切换播放 / 暂停。
 */
internal class PlaybackToggleHandler(
    private val currentSong: () -> Song?,
    private val hasMediaItem: () -> Boolean,
    private val positionMs: () -> Long,
    private val onRestart: (Song) -> Unit,
    private val onPendingSeek: (Long) -> Unit,
    private val onPositionUpdate: (Long) -> Unit,
    private val onToggle: () -> Unit,
) {
    fun toggle() {
        val song = currentSong() ?: return
        if (!hasMediaItem()) {
            val resumeAt = positionMs()
            onRestart(song)
            onPendingSeek(resumeAt)
            onPositionUpdate(resumeAt)
            return
        }
        onToggle()
    }
}
