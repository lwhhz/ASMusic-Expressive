package com.kyant.backdrop.catalog

/** 本地文件不可用时的用户提示文案。 */
internal object LocalPlaybackMessages {
    const val UNAVAILABLE = "文件不可用，请重新扫描或重新授权"

    fun skipped(title: String): String = "《$title》文件不可用，已自动跳过"
}

/**
 * 本地文件不可用自动跳过的防循环追踪（纯逻辑）。
 *
 * 记录同一轮自动跳过里已经失败过的歌曲：只有队列里仍有未失败歌曲时才继续跳下一首；
 * 再次命中已失败歌曲（循环回到同一首）或所有候选都失败时停止，避免整列文件不可用时无限切歌。
 * 成功起播、用户手动切歌或重新选歌时由调用方 [reset]。
 */
internal class LocalUnavailableSkipTracker {
    private val failedSongIds = mutableSetOf<Long>()

    fun reset() {
        failedSongIds.clear()
    }

    fun recordAndShouldSkip(
        songId: Long,
        queueSongIds: List<Long>,
    ): Boolean {
        if (!failedSongIds.add(songId)) return false
        return queueSongIds.any { it !in failedSongIds }
    }
}
