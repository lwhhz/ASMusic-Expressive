package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.PlayMode
import com.kyant.backdrop.catalog.appstore.music.PlaybackQueueController
import com.kyant.backdrop.catalog.appstore.music.Song

/**
 * 队列导航与播放模式切换（从 [MusicBridgeImpl.next] / [previous] / [playQueueIndex] /
 * [setPlayMode] / [refreshPlannedShuffleIndex] 抽出）：
 * - [next]：心动模式下优先从窗口取下一首（取不到先补窗口再试，仍取不到才回落普通队列）；
 *   普通队列用 [PlaybackQueueController.skipNext]；单首队列不响应手动切歌；
 * - [previous] / [playAt]：沿实际播放路径前进 / 回退，越界索引忽略；
 * - [setPlayMode]：持久化 → 内存状态 → 控制器 → 重算随机计划 → 写快照；
 * - [refreshPlannedShuffleIndex]：只有随机模式且非心动模式才预计算下一首，其余清空。
 */
internal class QueueNavigator(
    private val controller: PlaybackQueueController,
    private val queue: () -> List<Song>,
    private val queueIndex: () -> Int,
    private val heartMode: () -> Boolean,
    private val pollHeartNext: () -> Song?,
    private val refillHeart: () -> Unit,
    private val rememberPlayed: (Long) -> Unit,
    private val setQueueIndex: (Int) -> Unit,
    private val start: (Song) -> Unit,
    private val playMode: () -> PlayMode,
    private val persistMode: (PlayMode) -> Unit,
    private val applyMode: (PlayMode) -> Unit,
    private val setPlannedShuffleIndex: (Int?) -> Unit,
    private val refreshPlannedShuffle: () -> Unit,
    private val writeSnapshot: () -> Unit,
) {
    fun next() {
        if (heartMode()) {
            val nextSong = pollHeartNext()
            if (nextSong != null) {
                rememberPlayed(nextSong.id)
                start(nextSong)
                refillHeart()
                return
            }
            // 窗口空了：先补一次，补不到就回落到普通队列。
            refillHeart()
            val fallback = pollHeartNext()
            if (fallback != null) {
                rememberPlayed(fallback.id)
                start(fallback)
                return
            }
        }
        val list = queue()
        if (list.size <= 1) return
        val nextIndex = controller.skipNext() ?: return
        if (nextIndex == queueIndex()) return
        setQueueIndex(nextIndex)
        start(list[nextIndex])
    }

    fun previous() {
        val list = queue()
        if (list.size <= 1) return
        val prevIndex = controller.skipPrevious() ?: return
        if (prevIndex == queueIndex()) return
        setQueueIndex(prevIndex)
        start(list[prevIndex])
    }

    fun playAt(index: Int) {
        if (!controller.select(index)) return
        val selected = controller.currentIndex
        setQueueIndex(selected)
        start(queue()[selected])
    }

    fun setPlayMode(mode: PlayMode) {
        persistMode(mode)
        applyMode(mode)
        controller.setMode(mode)
        refreshPlannedShuffle()
        writeSnapshot()
    }

    fun refreshPlannedShuffleIndex() {
        val planned =
            if (playMode() == PlayMode.Shuffle && !heartMode()) {
                controller.peekNextIndex()
            } else {
                null
            }
        setPlannedShuffleIndex(planned)
    }
}
