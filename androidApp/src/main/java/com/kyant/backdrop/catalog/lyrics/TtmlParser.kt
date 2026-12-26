package com.kyant.backdrop.catalog.lyrics

import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.LyricWord

/**
 * AMLL TTML DB 的 TTML 解析器（纯 Kotlin，不依赖 Android XML 实现，JVM 单测可直接运行）。
 *
 * 支持：`<p begin end>` 行、`<span begin end>` 字级时间、`ttm:role="x-translation"` 翻译、
 * `x-roman`/`x-bg`（背景和声）跳过、多行/无时间 span 的纯文本行。时间格式支持 `hh:mm:ss.SSS` 与 `mm:ss.SSS`。
 */
object TtmlParser {
    private val TAG_OR_TEXT = Regex("<[^>]+>|[^<]+")
    private val ATTR = Regex("""([A-Za-z0-9_:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
    private val ENTITY = Regex("&(#x[0-9A-Fa-f]+|#\\d+|quot|apos|lt|gt|amp);")
    private val SKIP_ROLES = setOf("x-bg", "x-roman", "x-transliteration")
    private val TRANSLATION_ROLES = setOf("x-translation", "x-zh", "x-translation-zh")

    private fun decodeEntities(text: String): String =
        if (!text.contains('&')) {
            text
        } else {
            ENTITY.replace(text) { match ->
                val entity = match.groupValues[1]
                when {
                    entity == "quot" -> {
                        "\""
                    }

                    entity == "apos" -> {
                        "'"
                    }

                    entity == "lt" -> {
                        "<"
                    }

                    entity == "gt" -> {
                        ">"
                    }

                    entity == "amp" -> {
                        "&"
                    }

                    entity.startsWith("#x") || entity.startsWith("#X") -> {
                        entity.substring(2).toIntOrNull(16)?.takeIf { Character.isValidCodePoint(it) }?.let {
                            String(Character.toChars(it))
                        } ?: match.value
                    }

                    entity.startsWith("#") -> {
                        entity.substring(1).toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }?.let {
                            String(Character.toChars(it))
                        } ?: match.value
                    }

                    else -> {
                        match.value
                    }
                }
            }
        }

    internal fun parseTimeMs(raw: String?): Long? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        if (value.endsWith("ms", ignoreCase = true)) {
            return value
                .dropLast(2)
                .trim()
                .toDoubleOrNull()
                ?.toLong()
        }
        if (value.endsWith("s", ignoreCase = true)) {
            return value
                .dropLast(1)
                .trim()
                .toDoubleOrNull()
                ?.let { (it * 1000.0).toLong() }
        }
        val parts = value.split(':')
        if (parts.size !in 2..3) return value.toDoubleOrNull()?.let { (it * 1000.0).toLong() }
        val hours = if (parts.size == 3) parts[0].toLongOrNull() ?: return null else 0L
        val minutes = if (parts.size == 3) parts[1].toLongOrNull() ?: return null else parts[0].toLongOrNull() ?: return null
        val secPart = if (parts.size == 3) parts[2] else parts[1]
        val secPieces = secPart.split('.', limit = 2)
        val wholeSeconds = secPieces[0].toLongOrNull() ?: return null
        val millis =
            if (secPieces.size == 2) {
                secPieces[1].take(3).padEnd(3, '0').toLongOrNull() ?: return null
            } else {
                0L
            }
        return ((hours * 60L + minutes) * 60L + wholeSeconds) * 1000L + millis
    }

    private data class SpanFrame(
        val role: String,
        val beginMs: Long?,
        val endMs: Long?,
        val nestedSkip: Boolean,
        val text: StringBuilder = StringBuilder(),
    )

    private class Paragraph(
        val beginMs: Long,
        val role: String,
    ) {
        val words = ArrayList<LyricWord>()
        val plain = StringBuilder()
        val translation = StringBuilder()
    }

    private fun attrsOf(tag: String): Map<String, String> {
        val out = HashMap<String, String>()
        for (match in ATTR.findAll(tag)) {
            val value = match.groupValues[2].ifEmpty { match.groupValues[3] }
            out[match.groupValues[1]] = value
        }
        return out
    }

    private fun roleOf(attrs: Map<String, String>): String =
        (attrs["ttm:role"] ?: attrs["role"] ?: attrs.entries.firstOrNull { it.key.endsWith(":role") }?.value)
            ?.trim()
            ?.lowercase()
            .orEmpty()

    private fun isTag(
        token: String,
        name: String,
    ): Boolean =
        token.startsWith("<$name", ignoreCase = true) &&
            token.length > name.length + 1 &&
            (token[name.length + 1].isWhitespace() || token[name.length + 1] == '>' || token[name.length + 1] == '/')

    fun parse(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val mainLines = ArrayList<LyricLine>()
        val translations = ArrayList<LyricLine>()
        var paragraph: Paragraph? = null
        val spans = ArrayList<SpanFrame>()

        fun finishSpan() {
            if (spans.isEmpty()) return
            val frame = spans.removeAt(spans.size - 1)
            val parentSkipping = spans.any { it.nestedSkip }
            val current = paragraph ?: return
            val text = frame.text.toString()
            when {
                frame.role in SKIP_ROLES -> {
                    return
                }

                parentSkipping -> {
                    return
                }

                frame.role in TRANSLATION_ROLES -> {
                    current.translation.append(decodeEntities(text))
                }

                frame.beginMs != null -> {
                    if (text.isNotEmpty()) {
                        val end = frame.endMs ?: frame.beginMs
                        current.words += LyricWord(frame.beginMs, (end - frame.beginMs).coerceAtLeast(0L), decodeEntities(text))
                    }
                }

                else -> {
                    current.plain.append(decodeEntities(text))
                }
            }
        }

        fun finishParagraph() {
            val current = paragraph ?: return
            while (spans.isNotEmpty()) finishSpan()
            if (current.role in TRANSLATION_ROLES) {
                val text =
                    current.translation
                        .toString()
                        .ifBlank { decodeEntities(current.plain.toString()) }
                        .trim()
                if (text.isNotEmpty()) translations += LyricLine(current.beginMs, text)
            } else if (current.role !in SKIP_ROLES) {
                val words = current.words.toList()
                val text =
                    if (words.isNotEmpty()) {
                        words.joinToString("") { it.text }
                    } else {
                        decodeEntities(current.plain.toString())
                    }.trim()
                if (text.isNotEmpty()) {
                    val trans =
                        current.translation
                            .toString()
                            .trim()
                            .takeIf { it.isNotEmpty() }
                    mainLines += LyricLine(current.beginMs, text, translation = trans, words = words)
                }
            }
            paragraph = null
        }

        for (token in TAG_OR_TEXT.findAll(raw).map { it.value }) {
            if (token.startsWith("<!--") ||
                token.startsWith("<?") ||
                (token.startsWith("<!") && !token.startsWith("<![CDATA["))
            ) {
                continue
            }
            when {
                token.startsWith("<![CDATA[") -> {
                    val text = token.removePrefix("<![CDATA[").removeSuffix("]]>")
                    val current = paragraph ?: continue
                    if (spans.isNotEmpty()) spans.last().text.append(text) else current.plain.append(text)
                }

                token.startsWith("</p", ignoreCase = true) -> {
                    finishParagraph()
                }

                token.startsWith("</span", ignoreCase = true) -> {
                    finishSpan()
                }

                token.startsWith("<") -> {
                    val selfClosing = token.endsWith("/>")
                    when {
                        isTag(token, "p") -> {
                            finishParagraph()
                            val attrs = attrsOf(token)
                            val begin =
                                parseTimeMs(attrs["begin"])
                                    ?: parseTimeMs(attrs["end"])
                                    ?: mainLines.lastOrNull()?.timeMs
                                    ?: 0L
                            paragraph = Paragraph(begin, roleOf(attrs))
                            if (selfClosing) finishParagraph()
                        }

                        isTag(token, "span") -> {
                            val current = paragraph
                            if (current != null) {
                                val attrs = attrsOf(token)
                                val role = roleOf(attrs)
                                val begin = parseTimeMs(attrs["begin"])
                                val end = parseTimeMs(attrs["end"])
                                val skip = role in SKIP_ROLES
                                spans += SpanFrame(role = role, beginMs = begin, endMs = end, nestedSkip = skip)
                                if (selfClosing) finishSpan()
                            }
                        }

                        isTag(token, "br") -> {
                            val current = paragraph
                            if (current != null && !selfClosing) {
                                if (spans.isNotEmpty()) spans.last().text.append('\n') else current.plain.append('\n')
                            }
                        }
                        // 其他标签（head/metadata/div/tt）不参与歌词正文；不自动闭合 p。
                    }
                }

                else -> {
                    val current = paragraph ?: continue
                    if (spans.isNotEmpty()) spans.last().text.append(token) else current.plain.append(token)
                }
            }
        }
        finishParagraph()
        return mergeLyricTranslations(mainLines.sortedBy { it.timeMs }, translations, toleranceMs = 900L)
    }
}
