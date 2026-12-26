package com.kyant.backdrop.catalog.lyrics

import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.LyricWord
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import java.util.Locale
import kotlin.math.abs

/** 一次在线歌词加载的统一输入；本地歌曲不进入在线歌词引擎。 */
data class LyricQuery(
    val platform: MusicPlatform,
    val sourceId: String,
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    /** 仅当平台额外 ID 确实是数字时才设置（旧数据可能是取流 media id）。 */
    val numericId: String? = null,
) {
    /** 与 [Song.platformKey] 相同口径：下载标记、持久歌词库都靠它在离线时认回同一首歌。 */
    val songKey: String
        get() = platform.id + ":" + sourceId.ifBlank { songId.toString() }

    companion object {
        fun from(song: Song): LyricQuery? {
            if (song.platform == MusicPlatform.Local) return null
            if (song.name.isBlank() && song.sourceId.isBlank()) return null
            val sid = song.sourceId.ifBlank { song.id.toString() }
            val numeric =
                when (song.platform) {
                    MusicPlatform.Netease -> (song.sourceId.toLongOrNull() ?: song.id).takeIf { it > 0L }?.toString()
                    MusicPlatform.QQMusic -> song.platformExtra.trim().takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
                    MusicPlatform.Kugou -> null
                    else -> null
                }
            return LyricQuery(
                platform = song.platform,
                sourceId = sid,
                songId = song.id,
                title = song.name.trim(),
                artist = song.artist.trim(),
                album = song.album.trim(),
                durationMs = song.durationMs.coerceAtLeast(0L),
                numericId = numeric,
            )
        }
    }
}

/** 一个在线歌词源最终返回的歌词；[hasRealWordTimings] 只表示含真实字级时间，不含渲染期合成。 */
data class LyricBundle(
    val lines: List<LyricLine>,
    val hasRealWordTimings: Boolean,
    val source: String,
    val fetchedAtMs: Long,
    val durationMs: Long = 0L,
)

/** 解析结果统一出口：清理空行、排序，并按覆盖率决定是否保留字级时间（覆盖不足退回行级）。 */
object LyricTimingPolicy {
    const val MIN_WORD_LINES = 2
    const val MIN_WORD_LINE_PERCENT = 40

    fun qualify(
        rawLines: List<LyricLine>,
        source: String,
        fetchedAtMs: Long,
        durationMs: Long = 0L,
    ): LyricBundle? {
        val cleaned =
            rawLines
                .asSequence()
                .map { line ->
                    val words = line.words.filter { it.text.isNotEmpty() }.sortedBy { it.timeMs }
                    val text = if (words.isNotEmpty()) words.joinToString("") { it.text } else line.text
                    LyricLine(
                        timeMs = line.timeMs.coerceAtLeast(0L),
                        text = text,
                        translation = line.translation?.trim()?.takeIf { it.isNotEmpty() },
                        words = words,
                    )
                }.filter { it.text.isNotBlank() || it.words.isNotEmpty() }
                .sortedBy { it.timeMs }
                .toList()
        if (cleaned.isEmpty()) return null
        val wordLines = cleaned.count { it.words.any { word -> word.text.isNotBlank() } }
        val realWords =
            wordLines >= MIN_WORD_LINES &&
                wordLines * 100 >= cleaned.size * MIN_WORD_LINE_PERCENT
        val lines =
            if (realWords) {
                cleaned
            } else {
                cleaned.map { line -> line.copy(words = emptyList()) }
            }
        return LyricBundle(
            lines = lines,
            hasRealWordTimings = realWords,
            source = source,
            fetchedAtMs = fetchedAtMs,
            durationMs = durationMs,
        )
    }
}

/** 解析并合并翻译时共用：按时间就近把翻译贴到原歌词行上。 */
internal fun mergeLyricTranslations(
    lines: List<LyricLine>,
    translations: List<LyricLine>,
    toleranceMs: Long = 700L,
): List<LyricLine> {
    if (lines.isEmpty() || translations.isEmpty()) return lines
    return lines.map { line ->
        if (!line.translation.isNullOrBlank()) {
            line
        } else {
            val nearest = translations.minByOrNull { abs(it.timeMs - line.timeMs) }
            if (nearest != null && abs(nearest.timeMs - line.timeMs) <= toleranceMs && nearest.text.isNotBlank()) {
                line.copy(translation = nearest.text)
            } else {
                line
            }
        }
    }
}

/** 缓存键：平台 + 平台内 ID + 5 秒时长分桶 + 解析版本。 */
object LyricCacheKey {
    const val SCHEMA_VERSION = 1
    const val CACHE_PREFIX = "lyric3:"

    fun durationBucket(durationMs: Long): Long = if (durationMs <= 0L) 0L else ((durationMs + 2_500L) / 5_000L) * 5_000L

    fun cacheKey(query: LyricQuery): String =
        CACHE_PREFIX +
            query.platform.id +
            ":" +
            query.sourceId +
            ":" +
            durationBucket(query.durationMs) +
            ":v" +
            SCHEMA_VERSION

    fun libraryKey(
        platformId: String,
        sourceId: String,
        durationMs: Long,
    ): String = "$platformId|$sourceId|${durationBucket(durationMs)}|v$SCHEMA_VERSION"
}

/** 纯文本行式序列化，避免依赖 Android org.json，便于 JVM 单测和持久歌词库复用。 */
object LyricBundleCodec {
    private const val HEADER = "LYRICBUNDLE\t1"

    private fun escape(value: String): String {
        val out = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> out.append("\\\\")
                '\t' -> out.append("\\t")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

    private fun unescape(value: String): String {
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch != '\\' || i + 1 >= value.length) {
                out.append(ch)
                i++
                continue
            }
            when (value[i + 1]) {
                't' -> {
                    out.append('\t')
                }

                'n' -> {
                    out.append('\n')
                }

                'r' -> {
                    out.append('\r')
                }

                '\\' -> {
                    out.append('\\')
                }

                else -> {
                    out.append(ch)
                    out.append(value[i + 1])
                }
            }
            i += 2
        }
        return out.toString()
    }

    fun encode(bundle: LyricBundle): String {
        val sb = StringBuilder()
        sb.append(HEADER).append('\n')
        sb
            .append("M")
            .append('\t')
            .append(if (bundle.hasRealWordTimings) '1' else '0')
            .append('\t')
            .append(bundle.fetchedAtMs)
            .append('\t')
            .append(escape(bundle.source))
            .append('\t')
            .append(bundle.durationMs)
            .append('\n')
        for (line in bundle.lines) {
            sb
                .append("L")
                .append('\t')
                .append(line.timeMs)
                .append('\t')
                .append(escape(line.text))
                .append('\t')
                .append(escape(line.translation.orEmpty()))
                .append('\t')
                .append(line.words.size)
                .append('\n')
            for (word in line.words) {
                sb
                    .append("W")
                    .append('\t')
                    .append(word.timeMs)
                    .append('\t')
                    .append(word.durationMs)
                    .append('\t')
                    .append(escape(word.text))
                    .append('\n')
            }
        }
        return sb.toString()
    }

    fun decode(encoded: String): LyricBundle? {
        val rows = encoded.split('\n')
        if (rows.isEmpty() || rows[0] != HEADER) return null
        var hasWords = false
        var source = ""
        var fetchedAt = 0L
        var durationMs = 0L
        var metaSeen = false
        val lines = ArrayList<LyricLine>()
        var pending: LyricLine? = null
        val pendingWords = ArrayList<LyricWord>()

        fun flush() {
            val line = pending ?: return
            lines += line.copy(words = pendingWords.toList())
            pending = null
            pendingWords.clear()
        }
        for (index in 1 until rows.size) {
            val row = rows[index]
            if (row.isEmpty()) continue
            val cols = row.split('\t')
            when (cols[0]) {
                "M" -> {
                    if (cols.size < 5) return null
                    hasWords = cols[1] == "1"
                    fetchedAt = cols[2].toLongOrNull() ?: return null
                    source = unescape(cols[3])
                    durationMs = cols[4].toLongOrNull() ?: 0L
                    metaSeen = true
                }

                "L" -> {
                    flush()
                    if (cols.size < 5) return null
                    val time = cols[1].toLongOrNull() ?: return null
                    val text = unescape(cols[2])
                    val translation = unescape(cols[3]).takeIf { it.isNotEmpty() }
                    val wordCount = cols[4].toIntOrNull() ?: return null
                    if (wordCount < 0) return null
                    pending = LyricLine(time, text, translation, emptyList())
                }

                "W" -> {
                    if (pending == null || cols.size < 4) return null
                    val time = cols[1].toLongOrNull() ?: return null
                    val dur = cols[2].toLongOrNull() ?: return null
                    pendingWords += LyricWord(time, dur, unescape(cols[3]))
                }
            }
        }
        flush()
        if (!metaSeen) return null
        return LyricBundle(lines, hasWords, source, fetchedAt, durationMs)
    }
}

/** 元数据候选命中结果；[accepted] 为 false 时候选必须丢弃（宁缺勿错）。 */
data class LyricMatchResult(
    val accepted: Boolean,
    val score: Double,
)

/**
 * 跨平台歌词候选匹配：规范化标题、歌手与时长三道硬门槛，再加变体标记（Live/伴奏/Remix 等）一致性校验。
 * 任何一道硬门槛拿不准都宁可拒绝，不拿别人的逐字歌词凑数。
 */
object LyricMatchPolicy {
    const val MAX_DURATION_DELTA_MS = 8_000L
    private val VARIANT_WORDS =
        listOf(
            "live",
            "现场",
            "演唱会",
            "伴奏",
            "instrumental",
            "纯音乐",
            "remix",
            "dj",
            "翻唱",
            "cover",
            "acoustic",
            "karaoke",
            "ktv",
            "降调",
            "升调",
            "加速",
            "慢速",
        )
    private val BRACKETS =
        listOf(
            '(' to ')',
            '（' to '）',
            '[' to ']',
            '【' to '】',
            '《' to '》',
        )
    private val ARTIST_SPLIT = Regex("""[/,、&;；]|(?i)\b(?:feat\.?|ft\.?|with)\b""")

    internal fun normalizeTitle(raw: String): String {
        val sb = StringBuilder()
        var closing: Char? = null
        for (rawCh in raw.lowercase(Locale.ROOT)) {
            if (closing != null) {
                if (rawCh == closing) closing = null
                continue
            }
            val pair = BRACKETS.firstOrNull { it.first == rawCh }
            if (pair != null) {
                closing = pair.second
                continue
            }
            if (rawCh.isLetterOrDigit()) sb.append(rawCh)
        }
        return sb.toString()
    }

    private fun variantTags(raw: String): Set<String> {
        val lower = raw.lowercase(Locale.ROOT)
        val out = LinkedHashSet<String>()
        for (tag in VARIANT_WORDS) {
            if (tag.all { it.code < 128 }) {
                if (Regex("""(?<![a-z])${Regex.escape(tag)}(?![a-z])""").containsMatchIn(lower)) out += tag
            } else if (lower.contains(tag)) {
                out += tag
            }
        }
        // “Live” 只由英文变体表命中；中文“现场”等由中文表命中。
        return out
    }

    private fun normalizeArtist(raw: String): String = raw.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    private fun artistTokens(raw: String): List<String> =
        raw
            .lowercase(Locale.ROOT)
            .split(ARTIST_SPLIT)
            .map { token -> token.filter { it.isLetterOrDigit() } }
            .filter { it.isNotEmpty() }

    private fun levenshtein(
        a: String,
        b: String,
    ): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            previous = current
        }
        return previous[b.length]
    }

    private fun titleScore(
        queryTitle: String,
        candidateTitle: String,
    ): Double? {
        val a = normalizeTitle(queryTitle)
        val b = normalizeTitle(candidateTitle)
        if (a.isEmpty() || b.isEmpty()) return null
        if (a == b) return 1.0
        if (variantTags(queryTitle) != variantTags(candidateTitle)) return null
        val maxLen = maxOf(a.length, b.length)
        if (minOf(a.length, b.length) < 2) return null
        val similarity = 1.0 - levenshtein(a, b).toDouble() / maxLen
        return similarity.takeIf { it >= 0.86 }
    }

    private fun artistScore(
        queryArtist: String,
        candidateArtist: String,
    ): Double? {
        val qTokens = artistTokens(queryArtist)
        val cTokens = artistTokens(candidateArtist)
        if (qTokens.isEmpty()) return 0.7
        if (cTokens.isEmpty()) return null
        val qJoined = qTokens.joinToString("")
        val cJoined = cTokens.joinToString("")
        if (qJoined == cJoined) return 1.0
        if (qJoined.contains(cJoined) || cJoined.contains(qJoined)) return 0.9
        val overlap = qTokens.count { q -> cTokens.any { c -> c == q || c.contains(q) || q.contains(c) } }
        if (overlap == 0) return null
        return 0.6 + 0.3 * overlap / maxOf(qTokens.size, cTokens.size)
    }

    /**
     * @param candidateDurationMs <=0 表示候选没有时长（如 AMLL 搜索结果）；此时只对标题/歌手给分并降低总分。
     */
    fun evaluate(
        query: LyricQuery,
        candidateTitle: String,
        candidateArtist: String,
        candidateDurationMs: Long,
    ): LyricMatchResult {
        // 变体一致性先于标题相似度，避免 Live/伴奏被去掉括号后误配到录音室版。
        if (variantTags(query.title) != variantTags(candidateTitle)) return LyricMatchResult(false, 0.0)
        val tScore = titleScore(query.title, candidateTitle) ?: return LyricMatchResult(false, 0.0)
        val aScore = artistScore(query.artist, candidateArtist) ?: return LyricMatchResult(false, 0.0)
        val hasQueryDuration = query.durationMs > 0L
        val hasCandidateDuration = candidateDurationMs > 0L
        val dScore =
            if (hasQueryDuration && hasCandidateDuration) {
                val delta = abs(query.durationMs - candidateDurationMs)
                if (delta > MAX_DURATION_DELTA_MS) return LyricMatchResult(false, 0.0)
                1.0 - delta.toDouble() / MAX_DURATION_DELTA_MS * 0.5
            } else {
                0.5
            }
        val score = 0.55 * tScore + 0.35 * aScore + 0.10 * dScore
        return LyricMatchResult(accepted = score >= 0.78, score = score)
    }
}

/** 单源短时熔断：连续失败达到阈值后打开一段时间；冷却后放行一次半开探测，成功即恢复。 */
class SourceCircuitBreaker(
    private val failureThreshold: Int = 2,
    private val cooldownMs: Long = 60_000L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class State(
        val consecutiveFailures: Int = 0,
        val openUntilMs: Long = 0L,
        val halfOpen: Boolean = false,
    )

    private val states = HashMap<String, State>()

    @Synchronized
    fun isAvailable(sourceId: String): Boolean {
        val state = states[sourceId] ?: return true
        if (state.openUntilMs <= 0L) return true
        return clock() >= state.openUntilMs
    }

    @Synchronized
    fun recordSuccess(sourceId: String) {
        states.remove(sourceId)
    }

    @Synchronized
    fun recordFailure(sourceId: String) {
        val state = states[sourceId] ?: State()
        val now = clock()
        if (state.openUntilMs > 0L && now >= state.openUntilMs) {
            // 半开探测也失败：直接再冷却一轮。
            states[sourceId] = State(consecutiveFailures = failureThreshold, openUntilMs = now + cooldownMs)
            return
        }
        val failures = state.consecutiveFailures + 1
        states[sourceId] =
            if (failures >= failureThreshold) {
                State(consecutiveFailures = failures, openUntilMs = now + cooldownMs)
            } else {
                State(consecutiveFailures = failures)
            }
    }

    @Synchronized
    fun reset() {
        states.clear()
    }
}
