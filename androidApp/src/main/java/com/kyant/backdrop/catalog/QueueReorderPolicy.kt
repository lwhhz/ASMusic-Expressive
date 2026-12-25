package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song

/**
 * 播放队列重排（从 [MusicBridgeImpl.moveQueueItem] 抽出，纯逻辑便于 JVM 单测）：
 * - 把 [from] 的歌移动到 [to]，其余歌曲相对顺序不变；
 * - [currentIndex] 始终跟着当前播放的歌走，重排后索引指向同一首歌；
 * - 索引越界或原地移动返回 null，调用方忽略即可。
 */
internal object QueueReorderPolicy {
    data class Result(
        val queue: List<Song>,
        val index: Int,
    )

    fun move(
        queue: List<Song>,
        currentIndex: Int,
        from: Int,
        to: Int,
    ): Result? {
        if (from !in queue.indices || to !in queue.indices || from == to) return null
        val moved = queue.toMutableList().apply { add(to, removeAt(from)) }
        val newIndex =
            when {
                currentIndex == from -> to
                from < currentIndex && to >= currentIndex -> currentIndex - 1
                from > currentIndex && to <= currentIndex -> currentIndex + 1
                else -> currentIndex
            }
        return Result(moved, newIndex.coerceIn(0, moved.lastIndex))
    }
}
