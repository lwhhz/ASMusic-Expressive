package com.asmusic.expressive.ui.design

import com.asmusic.expressive.ui.port.LyricLineUi

/** Binary search for the active lyric line; returns -1 before the first timestamp. */
object LyricsIndex {
    fun currentLine(
        lines: List<LyricLineUi>,
        positionMs: Long,
    ): Int {
        var low = 0
        var high = lines.lastIndex
        var answer = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                answer = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return answer
    }

    /**
     * Index of the last karaoke word whose start time has been reached, or -1 when the line
     * has no word timings or the position precedes its first word.
     */
    fun activeWordIndex(
        line: LyricLineUi,
        positionMs: Long,
    ): Int {
        val words = line.words
        var low = 0
        var high = words.lastIndex
        var answer = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (words[mid].timeMs <= positionMs) {
                answer = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return answer
    }

    /** True when word timings can replace the plain line without losing or changing its text. */
    fun hasUsableWords(line: LyricLineUi): Boolean = line.words.size > 1 && line.words.joinToString(separator = "") { it.text } == line.text
}
