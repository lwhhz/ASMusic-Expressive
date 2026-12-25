package com.kyant.backdrop.catalog.appstore.music

/**
 * Standard LRC parser shared by the lyric providers and the AMLL fallback.
 *
 * Supported syntax:
 *  - Multiple time tags at the start of one line: `[00:10.00][00:05.50]text`
 *  - `[mm:ss]`, `[mm:ss.xx]`, `[mm:ss.xxx]` and `:` as the decimal separator
 *  - Global `[offset:ms]` tag: a positive value makes lyrics appear earlier
 *  - Enhanced LRC inline word tags: `[00:10.00]<00:10.00>Hello <00:10.40>world`
 *  - Metadata tags (`[ti:]`, `[ar:]`, `[al:]`, …) and CRLF / BOM input
 */
object LrcParser {
    private const val DEFAULT_WORD_DURATION_MS = 400L
    private val TIME_TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET_TAG = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val WORD_TAG = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")

    private data class EnhancedLine(
        val text: String,
        val words: List<LyricWord>,
    )

    fun parse(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val source = raw.removePrefix("\uFEFF")
        // LRC offset: +N shifts every timestamp N ms earlier (lyrics appear sooner).
        var offsetMs = 0L
        OFFSET_TAG.findAll(source).forEach { match ->
            match.groupValues[1].toLongOrNull()?.let { offsetMs = it }
        }
        val out = ArrayList<LyricLine>()
        source.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            val timeTags = ArrayList<Long>()
            var cursor = 0
            while (cursor < line.length) {
                val match = TIME_TAG.find(line, cursor) ?: break
                if (match.range.first != cursor) break
                val ms =
                    timeToMs(
                        match.groupValues[1],
                        match.groupValues[2],
                        match.groupValues[3],
                    ) ?: break
                timeTags += ms
                cursor = match.range.last + 1
            }
            if (timeTags.isEmpty()) return@forEach
            val content = line.substring(cursor).trim()
            if (content.isEmpty()) return@forEach

            val hasWordTags = WORD_TAG.containsMatchIn(content)
            val enhanced = if (hasWordTags) parseEnhanced(content) else null
            val text = if (hasWordTags) enhanced?.text.orEmpty() else content
            if (text.isBlank()) return@forEach

            timeTags.forEach { rawTime ->
                val lineTime = (rawTime - offsetMs).coerceAtLeast(0L)
                val words =
                    enhanced
                        ?.words
                        ?.map { word ->
                            word.copy(timeMs = (word.timeMs - offsetMs).coerceAtLeast(0L))
                        }.orEmpty()
                out += LyricLine(lineTime, text, words = words)
            }
        }
        // Stable sort keeps the original line order for identical timestamps.
        return out.sortedBy { it.timeMs }
    }

    private fun parseEnhanced(content: String): EnhancedLine? {
        val tags = WORD_TAG.findAll(content).toList()
        if (tags.isEmpty()) return null

        data class Piece(
            val timeMs: Long,
            val text: String,
        )
        val pieces =
            tags.mapIndexed { index, tag ->
                val end = tags.getOrNull(index + 1)?.range?.first ?: content.length
                val time =
                    timeToMs(
                        tag.groupValues[1],
                        tag.groupValues[2],
                        tag.groupValues[3],
                    ) ?: 0L
                Piece(time, content.substring(tag.range.last + 1, end))
            }
        val text = pieces.joinToString("") { it.text }.trim()
        if (text.isBlank()) return null
        val words =
            pieces.mapIndexedNotNull { index, piece ->
                if (piece.text.isEmpty()) return@mapIndexedNotNull null
                val nextTime = pieces.getOrNull(index + 1)?.timeMs
                val duration =
                    if (nextTime != null) {
                        (nextTime - piece.timeMs).coerceAtLeast(1L)
                    } else {
                        DEFAULT_WORD_DURATION_MS
                    }
                LyricWord(piece.timeMs, duration, piece.text)
            }
        return EnhancedLine(text, words)
    }

    private fun timeToMs(
        minutes: String,
        seconds: String,
        fraction: String,
    ): Long? {
        val min = minutes.toLongOrNull() ?: return null
        val sec = seconds.toLongOrNull() ?: return null
        val millis =
            if (fraction.isEmpty()) {
                0L
            } else {
                fraction.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
            }
        return min * 60_000L + sec * 1_000L + millis
    }
}
