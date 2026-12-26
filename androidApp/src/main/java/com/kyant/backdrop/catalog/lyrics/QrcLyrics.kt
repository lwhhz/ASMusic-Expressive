package com.kyant.backdrop.catalog.lyrics

import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.LyricWord
import java.io.ByteArrayOutputStream

/** 无 Android 依赖的标准 Base64 编解码，QQ 请求参数与酷狗文本歌词都会用到。 */
object Base64Codec {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val REVERSE =
        IntArray(128) { -1 }.apply {
            for (i in ALPHABET.indices) this[ALPHABET[i].code] = i
            this['-'.code] = 62
            this['_'.code] = 63
        }

    fun encode(bytes: ByteArray): String {
        val sb = StringBuilder((bytes.size + 2) / 3 * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xFF else 0
            sb.append(ALPHABET[b0 ushr 2])
            sb.append(ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (i + 1 < bytes.size) {
                sb.append(ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            } else {
                sb.append('=')
            }
            if (i + 2 < bytes.size) {
                sb.append(ALPHABET[b2 and 0x3F])
            } else {
                sb.append('=')
            }
            i += 3
        }
        return sb.toString()
    }

    fun encodeText(text: String): String = encode(text.toByteArray(Charsets.UTF_8))

    fun decode(text: String): ByteArray? {
        val clean = text.filterNot { it.isWhitespace() }
        if (clean.isEmpty()) return null
        val out = ByteArrayOutputStream(clean.length * 3 / 4)
        var buffer = 0
        var bits = 0
        for (ch in clean) {
            if (ch == '=') break
            val value = if (ch.code < 128) REVERSE[ch.code] else -1
            if (value < 0) return null
            buffer = (buffer shl 6) or value
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer ushr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    fun decodeText(text: String): String? = decode(text)?.toString(Charsets.UTF_8)
}

/** 通用增强 LRC 解析：普通 `[mm:ss.xx]` 行 + 可选 `<mm:ss.xx>` 行内字时间，也用作 QRC 的纯 LRC 兜底。 */
object EnhancedLrcParser {
    private val META = Regex("^\\[([A-Za-z#]+):(.*)]$")
    private val TIMESTAMP_GROUP = Regex("^(?:\\[\\d{1,3}:\\d{1,3}(?:[.:]\\d{1,3})?])+")
    private val TIMESTAMP = Regex("\\[(\\d{1,3}):(\\d{1,3})(?:[.:](\\d{1,3}))?]")
    private val WORD_TIMESTAMP = Regex("<(\\d{1,3}):(\\d{1,3})(?:[.:](\\d{1,3}))?>")

    private fun parseTimestamp(
        minutes: String,
        seconds: String,
        fraction: String?,
    ): Long {
        val min = minutes.toLongOrNull() ?: 0L
        val sec = seconds.toLongOrNull() ?: 0L
        val frac =
            when (fraction?.length ?: 0) {
                0 -> 0L
                1 -> (fraction!!.toLongOrNull() ?: 0L) * 100L
                2 -> (fraction!!.toLongOrNull() ?: 0L) * 10L
                else -> fraction!!.take(3).toLongOrNull() ?: 0L
            }
        return (min * 60L + sec) * 1000L + frac
    }

    private fun splitWordSegments(content: String): List<Pair<Long, String>> {
        val markers = WORD_TIMESTAMP.findAll(content).toList()
        if (markers.isEmpty()) return emptyList()
        val out = ArrayList<Pair<Long, String>>()
        for (index in markers.indices) {
            val marker = markers[index]
            val start = parseTimestamp(marker.groupValues[1], marker.groupValues[2], marker.groupValues[3].ifEmpty { null })
            val textStart = marker.range.last + 1
            val textEnd = if (index + 1 < markers.size) markers[index + 1].range.first else content.length
            if (textStart <= textEnd) out += start to content.substring(textStart, textEnd)
        }
        return out
    }

    fun parse(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<LyricLine>()
        for (rawLine in raw.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (META.matches(line)) continue
            val groupMatch = TIMESTAMP_GROUP.find(line) ?: continue
            val stamps =
                TIMESTAMP
                    .findAll(groupMatch.value)
                    .map {
                        parseTimestamp(it.groupValues[1], it.groupValues[2], it.groupValues[3].ifEmpty { null })
                    }.toList()
            if (stamps.isEmpty()) continue
            val content = line.substring(groupMatch.range.last + 1)
            val segments = splitWordSegments(content)
            if (segments.isEmpty()) {
                val text = content.trim()
                if (text.isNotEmpty()) stamps.forEach { out += LyricLine(it, text) }
                continue
            }
            val lineStart = stamps.first()
            val words = ArrayList<LyricWord>()
            val leading = content.substring(0, WORD_TIMESTAMP.find(content)!!.range.first)
            if (leading.isNotBlank()) {
                val firstWordStart = segments.first().first
                words += LyricWord(lineStart, (firstWordStart - lineStart).coerceAtLeast(0L), leading)
            }
            for (index in segments.indices) {
                val (start, text) = segments[index]
                if (text.isEmpty()) continue
                val nextStart = segments.getOrNull(index + 1)?.first
                val duration = if (nextStart != null) (nextStart - start).coerceAtLeast(0L) else 400L
                words += LyricWord(start, duration, text)
            }
            if (words.isEmpty()) continue
            val text = words.joinToString("") { it.text }
            out += LyricLine(lineStart, text.trim(), words = words)
        }
        return out.sortedBy { it.timeMs }
    }
}

/** QQ QRC 文本解析：`<Lyric_1 LyricContent="[lineStart,lineDur]text(wordStart,wordDur)..." />`。 */
object QrcParser {
    private val LYRIC_CONTENT = Regex("""<Lyric_1[^>]*LyricContent="([\s\S]*?)"\s*/>""")
    private val LINE = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val WORD_TUPLE = Regex("""\((\d+),(\d+)\)""")

    private fun decodeXmlEntities(text: String): String {
        if (!text.contains('&')) return text
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            if (text[i] != '&') {
                sb.append(text[i])
                i++
                continue
            }
            val end = text.indexOf(';', i + 1)
            if (end < 0) {
                sb.append(text[i])
                i++
                continue
            }
            val entity = text.substring(i + 1, end)
            val decoded =
                when {
                    entity == "quot" -> {
                        '"'
                    }

                    entity == "apos" -> {
                        '\''
                    }

                    entity == "lt" -> {
                        '<'
                    }

                    entity == "gt" -> {
                        '>'
                    }

                    entity == "amp" -> {
                        '&'
                    }

                    entity.startsWith("#x") || entity.startsWith("#X") -> {
                        entity.substring(2).toIntOrNull(16)?.takeIf { Character.isValidCodePoint(it) }?.let {
                            String(Character.toChars(it))
                        }
                    }

                    entity.startsWith("#") -> {
                        entity.substring(1).toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }?.let {
                            String(Character.toChars(it))
                        }
                    }

                    else -> {
                        null
                    }
                }
            if (decoded != null) {
                sb.append(decoded)
                i = end + 1
            } else {
                sb.append(text[i])
                i++
            }
        }
        return sb.toString()
    }

    fun extractLyricContent(raw: String): String {
        val match = LYRIC_CONTENT.find(raw)
        return if (match != null) decodeXmlEntities(match.groupValues[1]) else decodeXmlEntities(raw)
    }

    fun parse(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val content = extractLyricContent(raw)
        val out = ArrayList<LyricLine>()
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val match = LINE.find(line) ?: continue
            val lineStart = match.groupValues[1].toLongOrNull() ?: continue
            val lineDuration = match.groupValues[2].toLongOrNull() ?: 0L
            val lineEnd = lineStart + lineDuration
            val body = match.groupValues[3]
            val tuples = WORD_TUPLE.findAll(body).toList()
            if (tuples.isEmpty()) {
                val text = body.trim()
                if (text.isNotEmpty()) out += LyricLine(lineStart, text)
                continue
            }

            data class RawWord(
                val start: Long,
                val duration: Long,
                val text: String,
            )
            val rawWords = ArrayList<RawWord>()
            var cursor = 0
            for (tuple in tuples) {
                val text = body.substring(cursor, tuple.range.first)
                cursor = tuple.range.last + 1
                val start = tuple.groupValues[1].toLongOrNull() ?: 0L
                val duration = tuple.groupValues[2].toLongOrNull() ?: 0L
                if (text.isNotEmpty()) rawWords += RawWord(start, duration, text)
            }
            if (rawWords.isEmpty()) continue
            val trailing = body.substring(cursor)
            if (trailing.isNotEmpty()) rawWords += RawWord(rawWords.last().start + rawWords.last().duration, 0L, trailing)
            // 正常 QRC 字时间是全曲绝对毫秒；极少数版本给行内相对值，统一检测后换算为绝对。
            val relative = lineStart > 0L && rawWords.all { it.start < lineStart }
            val base = if (relative) lineStart else 0L
            val words = ArrayList<LyricWord>(rawWords.size)
            for (index in rawWords.indices) {
                val item = rawWords[index]
                val start = base + item.start
                val nextStart = rawWords.getOrNull(index + 1)?.let { base + it.start }
                val duration =
                    when {
                        item.duration > 0L -> item.duration
                        nextStart != null && nextStart > start -> nextStart - start
                        lineEnd > start -> lineEnd - start
                        else -> 0L
                    }
                words += LyricWord(start, duration, item.text)
            }
            val text = words.joinToString("") { it.text }.trim()
            if (text.isNotEmpty()) out += LyricLine(lineStart, text, words = words)
        }
        return out.sortedBy { it.timeMs }
    }
}

/** QQ 歌词载荷解码：QRC 密文/裸 XML/Base64/明文按顺序回退，解析失败再用增强 LRC。 */
object QqLyrics {
    fun decodePayload(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        QrcCipher.decodeHexHexPayload(trimmed)?.let { if (it.isNotBlank()) return it }
        if (trimmed.contains("<Lyric_1") || trimmed.startsWith("[") || trimmed.contains("\n[")) return trimmed
        val decoded = Base64Codec.decodeText(trimmed)
        if (decoded != null && (decoded.contains("<Lyric_1") || decoded.contains('['))) return decoded
        return trimmed
    }

    fun parse(
        raw: String,
        translationRaw: String? = null,
    ): List<LyricLine> {
        val text = decodePayload(raw)
        val original = QrcParser.parse(text).ifEmpty { EnhancedLrcParser.parse(text) }
        if (original.isEmpty() || translationRaw.isNullOrBlank()) return original
        val transText = decodePayload(translationRaw)
        val translated = QrcParser.parse(transText).ifEmpty { EnhancedLrcParser.parse(transText) }
        return mergeLyricTranslations(original, translated, toleranceMs = 700L)
    }
}
