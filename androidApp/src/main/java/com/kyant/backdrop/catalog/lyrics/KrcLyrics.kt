package com.kyant.backdrop.catalog.lyrics

import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.LyricWord

/** 酷狗 KRC 解码（Base64 → 跳过 4 字节头 → 16 字节循环 XOR → zlib）与解析。 */
object KrcLyrics {
    private val XOR_KEY =
        intArrayOf(
            0x40,
            0x47,
            0x61,
            0x77,
            0x5E,
            0x32,
            0x74,
            0x47,
            0x51,
            0x36,
            0x31,
            0x2D,
            0xCE,
            0xD2,
            0x6E,
            0x69,
        )
    private val LINE = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val WORD = Regex("""<(\d+),(\d+),\d+>([^<]*)""")

    fun decodeKrc(
        content: String,
        maxBytes: Int = 2_000_000,
    ): String? {
        val raw = Base64Codec.decode(content.filterNot { it.isWhitespace() }) ?: return null
        if (raw.size <= 4) return null
        val body = ByteArray(raw.size - 4)
        for (i in body.indices) {
            body[i] = (raw[i + 4].toInt() xor XOR_KEY[i % XOR_KEY.size]).toByte()
        }
        val bytes = QrcCipher.inflateBytes(body, maxBytes) ?: return null
        if (bytes.isEmpty()) return null
        val skip =
            if (bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte()
            ) {
                3
            } else {
                1
            }
        if (skip >= bytes.size) return null
        return String(bytes, skip, bytes.size - skip, Charsets.UTF_8)
    }

    fun parse(text: String): List<LyricLine> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<LyricLine>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            val match = LINE.find(line) ?: continue
            val start = match.groupValues[1].toLongOrNull() ?: continue
            val body = match.groupValues[3]
            val words = ArrayList<LyricWord>()
            for (word in WORD.findAll(body)) {
                val offset = word.groupValues[1].toLongOrNull() ?: continue
                val duration = word.groupValues[2].toLongOrNull() ?: 0L
                val chunk = word.groupValues[3]
                if (chunk.isEmpty()) continue
                words += LyricWord(start + offset, duration, chunk)
            }
            if (words.isEmpty()) {
                val text = body.trim()
                if (text.isNotEmpty()) out += LyricLine(start, text)
                continue
            }
            val text = words.joinToString("") { it.text }.trim()
            if (text.isNotEmpty()) out += LyricLine(start, text, words = words)
        }
        if (out.isNotEmpty()) return out.sortedBy { it.timeMs }
        return EnhancedLrcParser.parse(text)
    }

    /** 酷狗下载接口 contenttype=2 时 content 是 Base64 的普通文本歌词，其余是 KRC。 */
    fun decodeAndParse(
        content: String,
        contentType: Int,
    ): List<LyricLine> {
        val text =
            if (contentType == 2) {
                Base64Codec.decodeText(content.filterNot { it.isWhitespace() })
            } else {
                decodeKrc(content)
            } ?: return emptyList()
        return parse(text)
    }
}
