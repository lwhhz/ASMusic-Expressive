package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song

/**
 * 播放入口对队列的决策（从 [MusicBridgeImpl.play] / [MusicBridgeImpl.playFrom] 抽出）：
 * - [single]：单曲播放把队列替换成这一首，索引 0；
 * - [fromList]：从歌单点播时队列替换为整张列表；列表为空则退化为单曲；
 *   找不到当前歌曲（按 id 匹配）时索引回到 0；
 * - [shouldResumeInsteadOfRestart]：目标歌曲就是已加载的当前歌曲时，只恢复播放不重启。
 */
internal object QueueEntryPolicy {
    data class Entry(
        val queue: List<Song>,
        val index: Int,
    )

    fun single(song: Song): Entry = Entry(listOf(song), 0)

    fun fromList(
        songs: List<Song>,
        song: Song,
    ): Entry {
        val list = songs.ifEmpty { listOf(song) }
        val index = list.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        return Entry(list, index)
    }

    fun shouldResumeInsteadOfRestart(
        currentSongId: Long?,
        targetSongId: Long,
    ): Boolean = currentSongId != null && currentSongId == targetSongId
}
