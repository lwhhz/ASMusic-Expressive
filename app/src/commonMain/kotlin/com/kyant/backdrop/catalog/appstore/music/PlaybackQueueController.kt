package com.kyant.backdrop.catalog.appstore.music

import kotlin.random.Random

/**
 * Pure playback-order controller for the up-next queue.
 *
 * Keeps Sequential / LoopAll / RepeatOne / Shuffle rules in one tested place,
 * including edge cases for empty, single-item and N-item queues. Shuffle uses a
 * stable shuffled order plus a cursor, and records the actual path so Previous
 * walks back along what really played.
 */
class PlaybackQueueController(
    private val random: (Int) -> Int = { bound -> Random.nextInt(bound) },
) {
    var queueSize: Int = 0
        private set
    var currentIndex: Int = 0
        private set
    var mode: PlayMode = PlayMode.LoopAll
        private set

    private val shuffleOrder = ArrayList<Int>()
    private var shuffleCursor = 0
    private val history = ArrayDeque<Int>()

    /** Reset for a brand new queue / snapshot restore. */
    fun reset(
        size: Int,
        index: Int,
        mode: PlayMode,
    ) {
        queueSize = size.coerceAtLeast(0)
        this.mode = mode
        currentIndex = if (queueSize == 0) 0 else index.coerceIn(0, queueSize - 1)
        history.clear()
        rebuildShuffleIfNeeded()
    }

    fun setMode(newMode: PlayMode) {
        if (newMode == mode) return
        mode = newMode
        history.clear()
        shuffleOrder.clear()
        shuffleCursor = 0
        rebuildShuffleIfNeeded()
    }

    /** User picked an item from the queue panel. Returns false for an invalid index. */
    fun select(index: Int): Boolean {
        if (index !in 0 until queueSize) return false
        if (index != currentIndex) {
            if (mode == PlayMode.Shuffle) recordHistory(currentIndex)
            currentIndex = index
            if (mode == PlayMode.Shuffle) {
                val position = shuffleOrder.indexOf(index)
                if (position >= 0) {
                    shuffleCursor = position
                } else {
                    rebuildShuffleIfNeeded()
                }
            }
        }
        return true
    }

    /** Manual Next button. */
    fun skipNext(): Int? {
        if (queueSize <= 0) return null
        return when (mode) {
            PlayMode.RepeatOne, PlayMode.LoopAll -> {
                if (queueSize == 1) currentIndex else moveSequential(1)
            }

            PlayMode.Sequential -> {
                if (currentIndex < queueSize - 1) {
                    currentIndex += 1
                    currentIndex
                } else {
                    null
                }
            }

            PlayMode.Shuffle -> {
                if (queueSize == 1) currentIndex else advanceShuffle()
            }
        }
    }

    /** Manual Previous button. */
    fun skipPrevious(): Int? {
        if (queueSize <= 0) return null
        if (mode == PlayMode.Shuffle) {
            if (history.isNotEmpty()) {
                val previous = history.removeLast().coerceIn(0, queueSize - 1)
                currentIndex = previous
                val position = shuffleOrder.indexOf(previous)
                if (position >= 0) shuffleCursor = position else rebuildShuffleIfNeeded()
                return currentIndex
            }
            if (queueSize == 1) return currentIndex
            ensureShuffleOrder()
            shuffleCursor = (shuffleCursor - 1 + shuffleOrder.size) % shuffleOrder.size
            currentIndex = shuffleOrder[shuffleCursor]
            return currentIndex
        }
        if (queueSize == 1) return currentIndex
        currentIndex = (currentIndex - 1 + queueSize) % queueSize
        return currentIndex
    }

    /**
     * Natural track end. Returns null when playback should stop (Sequential last
     * track); returning [currentIndex] means replay the same track (RepeatOne or
     * single-item LoopAll/Shuffle).
     */
    fun onTrackEnded(): Int? {
        if (queueSize <= 0) return null
        return when (mode) {
            PlayMode.RepeatOne -> {
                currentIndex
            }

            PlayMode.Sequential -> {
                if (currentIndex < queueSize - 1) {
                    currentIndex += 1
                    currentIndex
                } else {
                    null
                }
            }

            PlayMode.LoopAll -> {
                if (queueSize == 1) {
                    currentIndex
                } else {
                    moveSequential(1)
                }
            }

            PlayMode.Shuffle -> {
                if (queueSize == 1) currentIndex else advanceShuffle()
            }
        }
    }

    /** Index the next natural/manual advance would land on, or null if none. */
    fun peekNextIndex(): Int? {
        if (queueSize <= 1) return null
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
                ensureShuffleOrder()
                shuffleOrder[(shuffleCursor + 1) % shuffleOrder.size]
            }
        }
    }

    private fun moveSequential(delta: Int): Int {
        currentIndex = (currentIndex + delta + queueSize) % queueSize
        return currentIndex
    }

    private fun advanceShuffle(): Int {
        ensureShuffleOrder()
        recordHistory(currentIndex)
        shuffleCursor = (shuffleCursor + 1) % shuffleOrder.size
        currentIndex = shuffleOrder[shuffleCursor]
        return currentIndex
    }

    private fun recordHistory(index: Int) {
        if (queueSize <= 1) return
        history.addLast(index)
        while (history.size > 200) history.removeFirst()
    }

    private fun ensureShuffleOrder() {
        if (shuffleOrder.size != queueSize || mode != PlayMode.Shuffle) rebuildShuffleIfNeeded()
    }

    private fun rebuildShuffleIfNeeded() {
        shuffleOrder.clear()
        shuffleCursor = 0
        if (mode != PlayMode.Shuffle || queueSize <= 0) return
        val start = currentIndex.coerceIn(0, queueSize - 1)
        val rest = (0 until queueSize).filter { it != start }.toMutableList()
        for (i in rest.indices.reversed()) {
            val j = random(i + 1).coerceIn(0, i)
            val swap = rest[i]
            rest[i] = rest[j]
            rest[j] = swap
        }
        shuffleOrder.add(start)
        shuffleOrder.addAll(rest)
        shuffleCursor = 0
    }
}
