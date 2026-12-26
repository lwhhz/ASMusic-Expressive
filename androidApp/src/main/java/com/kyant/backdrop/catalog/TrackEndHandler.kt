package com.kyant.backdrop.catalog

/**
 * 一首歌自然播放结束后的收尾与流转（从 [MusicBridgeImpl.onTrackEnded] 抽出）：
 * 1. 先结束本次播放会话并落盘当前播放快照；
 * 2. 心动模式进行中优先切到心动流下一首；取不到再回落到普通队列规则；
 * 3. 队列为空 → 停止播放；
 * 4. 顺序播放到最后一首 → 停止播放并停在末尾位置；
 * 5. 单曲循环，或队列只有一首（循环 / 随机）→ 重播当前曲；
 * 6. 其余情况 → 越界钳制后切到下一首。
 * 下一首索引由 [PlaybackQueueController.onTrackEnded] 决定。
 */
internal class TrackEndHandler(
    private val queueSize: () -> Int,
    private val queueIndex: () -> Int,
    private val nextIndex: () -> Int?,
    private val onTrackFinished: () -> Unit,
    private val onQueueEmpty: () -> Unit,
    private val onSequentialEnd: () -> Unit,
    private val onReplaySameTrack: () -> Unit,
    private val onAdvance: (Int) -> Unit,
    private val heartMode: () -> Boolean = { false },
    private val advanceHeart: () -> Boolean = { false },
) {
    fun onTrackEnded() {
        onTrackFinished()
        if (heartMode() && advanceHeart()) return
        val size = queueSize()
        if (size == 0) {
            onQueueEmpty()
            return
        }
        val next = nextIndex()
        if (next == null) {
            // Sequential mode reached the last track: stop, keep the last song loaded.
            onSequentialEnd()
            return
        }
        if (next == queueIndex() || size <= 1) {
            // RepeatOne, or single-track LoopAll/Shuffle: replay the same track.
            onReplaySameTrack()
            return
        }
        onAdvance(next.coerceIn(0, size - 1))
    }
}
