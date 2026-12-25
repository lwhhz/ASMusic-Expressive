package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.PlayMode

/** Pure queue-order rules shared by playback advancement and next-track prefetch. */
object PrefetchPolicy {
    fun nextIndex(
        mode: PlayMode,
        queueSize: Int,
        currentIndex: Int,
        plannedShuffleIndex: Int?,
    ): Int? {
        if (queueSize <= 1 || currentIndex !in 0 until queueSize) return null
        return when (mode) {
            PlayMode.RepeatOne -> {
                null
            }

            PlayMode.Sequential -> {
                if (currentIndex < queueSize - 1) currentIndex + 1 else null
            }

            PlayMode.LoopAll -> {
                (currentIndex + 1) % queueSize
            }

            PlayMode.Shuffle -> {
                plannedShuffleIndex?.takeIf {
                    it in 0 until queueSize && it != currentIndex
                }
            }
        }
    }

    fun pickShuffleIndex(
        queueSize: Int,
        currentIndex: Int,
        random: () -> Int,
    ): Int? {
        if (queueSize <= 1 || currentIndex !in 0 until queueSize) return null
        var candidate = currentIndex
        var attempts = 0
        while (candidate == currentIndex && attempts < 16) {
            candidate = random().coerceIn(0, queueSize - 1)
            attempts++
        }
        return if (candidate != currentIndex) candidate else (currentIndex + 1) % queueSize
    }
}
