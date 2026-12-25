package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.PlayMode
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 下一首预取调度。
 *
 * 从 [MusicBridgeImpl.schedulePrefetchNext] / [MusicBridgeImpl.prefetchNextTrack] 抽出：
 * - 只在「开启预取 + 当前是非计费网络」时安排；
 * - 随机模式下若还没有计划索引，先刷新计划索引再决定下一首；
 * - 每次安排会取消上一次预取任务；
 * - 心动模式预取心动窗口的第一首；普通队列按 [PrefetchPolicy.nextIndex] 选下一首，
 *   与当前歌曲相同则不预取。
 *
 * 播放状态读取、计划索引刷新、心动窗口头部、队列与缓存写入都通过构造参数注入，
 * 便于单测覆盖各种模式分支。
 */
internal class PrefetchScheduler(
    private val scope: CoroutineScope,
    private val enabled: () -> Boolean,
    private val unmetered: () -> Boolean,
    private val playMode: () -> PlayMode,
    private val heartMode: () -> Boolean,
    private val plannedShuffleIndex: () -> Int?,
    private val ensurePlannedShuffleIndex: () -> Unit,
    private val heartStreamHead: () -> Song?,
    private val queue: () -> List<Song>,
    private val queueIndex: () -> Int,
    private val prefetchSongCache: suspend (Song) -> Unit,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private var job: Job? = null

    fun schedule(current: Song) {
        if (!enabled() || !unmetered()) return
        if (playMode() == PlayMode.Shuffle && plannedShuffleIndex() == null) {
            ensurePlannedShuffleIndex()
        }
        job?.cancel()
        job = scope.launch(dispatcher) { runCatching { prefetchNextTrack(current) } }
    }

    /** Downloads the next queue song into the playback cache while this one plays. */
    suspend fun prefetchNextTrack(current: Song) {
        if (!enabled() || !unmetered()) return
        if (heartMode()) {
            heartStreamHead()?.let { prefetchSongCache(it) }
            return
        }
        val nextIndex =
            PrefetchPolicy.nextIndex(
                mode = playMode(),
                queueSize = queue().size,
                currentIndex = queueIndex(),
                plannedShuffleIndex = plannedShuffleIndex(),
            ) ?: return
        val nextSong = queue().getOrNull(nextIndex) ?: return
        if (nextSong.id == current.id) return
        prefetchSongCache(nextSong)
    }

    fun cancel() {
        job?.cancel()
        job = null
    }
}
