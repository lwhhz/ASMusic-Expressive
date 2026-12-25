package com.asmusic.expressive.ui.folder

/** 从文件名推断出的基础信息：标题必有，歌手与曲目号可能缺失。 */
data class ParsedTrackFileName(
    val title: String,
    val artist: String? = null,
    val trackNumber: Int? = null,
)

/**
 * 从文件名（可带扩展名）推断歌名、歌手与曲目号，支持「01 - 歌手 - 歌名」「02 - 歌名」
 * 「歌手 - 歌名」「03.歌名」等常见格式；无法判断时整段名词干作为标题。
 */
object TrackFileNameParser {
    private val leadingTrack =
        Regex("""^(?:\[(\d{1,3})]|\((\d{1,3})\)|(\d{1,3}))(?:\s*[-._、)）]\s*|\s+)(.+)$""")
    private val spacedDash = Regex("""\s+[-–—－]\s+""")
    private val longDash = Regex("""\s*[–—]\s*""")

    fun parse(rawName: String): ParsedTrackFileName {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return ParsedTrackFileName(title = "未知曲目")
        val stem = stripExtension(trimmed).trim().ifEmpty { trimmed }
        var rest = stem
        var trackNumber: Int? = null
        val match = leadingTrack.find(stem)
        if (match != null) {
            val numberGroup = match.groups[1] ?: match.groups[2] ?: match.groups[3]
            val numberText = numberGroup?.value
            val number = numberText?.toIntOrNull()
            val remainderGroup = match.groups[4]
            val remainder = remainderGroup?.value.orEmpty().trim()
            if (number != null && number > 0 && remainder.isNotEmpty()) {
                trackNumber = number
                rest = remainder
            }
        }
        val parts = splitParts(rest)
        val title: String
        val artist: String?
        when {
            parts.isEmpty() -> {
                title = rest
                artist = null
            }

            parts.size == 1 -> {
                title = parts[0]
                artist = null
            }

            else -> {
                artist = parts[0]
                title = parts.drop(1).joinToString(" - ").ifBlank { rest }
            }
        }
        return ParsedTrackFileName(
            title = title.ifBlank { stem },
            artist = artist?.takeIf { it.isNotBlank() },
            trackNumber = trackNumber,
        )
    }

    private fun stripExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.lastIndex) return name
        val suffix = name.substring(dot + 1)
        val asciiSuffix = suffix.length in 1..5 && suffix.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }
        if (asciiSuffix) return name.substring(0, dot)
        return name
    }

    private fun splitParts(text: String): List<String> {
        val byDash = spacedDash.split(text).map { it.trim() }.filter { it.isNotBlank() }
        if (byDash.size > 1) return byDash
        return longDash.split(text).map { it.trim() }.filter { it.isNotBlank() }
    }
}
