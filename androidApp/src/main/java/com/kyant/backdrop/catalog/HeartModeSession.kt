package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song

/**
 * 心动模式的进行态数据：前瞻窗口、预取池、进入前的队列快照。
 *
 * 从 [MusicBridgeImpl] 内的 heartStream / heartPool / heartSavedQueue / heartSavedIndex
 * 抽出的纯状态容器（不碰状态栏与播放器）：
 * - [begin]：进入心动模式时保存当前队列与索引，清空前瞻窗口；
 * - [offer] / [poll] / [needsFill]：前瞻窗口的入队、出队与是否需要补充；
 * - [restore]：退出心动模式时清空窗口与预取池，把进入前的队列快照还原出来，
 *   索引越界会被夹回有效范围；没有快照时返回 null；
 * - [leaveForNewQueue]：从歌单开始新队列时，只清空窗口与快照（保留预取池）。
 */
internal class HeartModeSession {
    /** 心动模式预取的推荐曲，避免每切一首就发一次网络请求。 */
    val pool = ArrayDeque<Song>()

    private val stream = ArrayDeque<Song>()

    /** 心动模式进入前的队列快照，用于退出时恢复。 */
    var savedQueue: List<Song>? = null
        private set
    var savedIndex: Int = 0
        private set

    data class Restored(
        val queue: List<Song>,
        val index: Int,
    )

    fun begin(
        queue: List<Song>,
        index: Int,
    ) {
        savedQueue = queue
        savedIndex = index
        stream.clear()
    }

    /** 冷启动恢复播放快照时，还原进入心动模式前的队列快照。 */
    fun restoreSnapshot(
        queue: List<Song>,
        index: Int,
    ) {
        savedQueue = queue.takeIf { it.isNotEmpty() }
        savedIndex = index
    }

    fun offer(song: Song) {
        stream.addLast(song)
    }

    fun poll(): Song? = stream.removeFirstOrNull()

    fun peekHead(): Song? = stream.firstOrNull()

    fun needsFill(target: Int): Boolean = stream.size < target

    fun streamContains(id: Long): Boolean = stream.any { it.id == id }

    fun streamTailId(): Long? = stream.lastOrNull()?.id

    fun restore(): Restored? {
        stream.clear()
        pool.clear()
        val saved = savedQueue
        savedQueue = null
        val index = if (saved.isNullOrEmpty()) 0 else savedIndex.coerceIn(0, saved.lastIndex)
        savedIndex = 0
        if (saved.isNullOrEmpty()) return null
        return Restored(saved, index)
    }

    fun leaveForNewQueue() {
        stream.clear()
        savedQueue = null
        savedIndex = 0
    }
}
