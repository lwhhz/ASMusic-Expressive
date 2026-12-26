package com.kyant.backdrop.catalog.lyrics

import java.io.File
import java.security.MessageDigest

/** 普通在线歌词缓存端口（由 MusicCache 承载，可被「清除缓存」清掉）；返回的 ageMs 由存储层计算。 */
data class CachedLyricPayload(
    val encodedBundle: String,
    val wordsProbedEmpty: Boolean,
    val ageMs: Long,
)

interface LyricCacheStore {
    suspend fun read(key: String): CachedLyricPayload?

    suspend fun write(
        key: String,
        encodedBundle: String,
        wordsProbedEmpty: Boolean,
    )
}

/**
 * 已下载歌曲专用的持久歌词库（filesDir 下独立目录，不随普通缓存清理）。
 *
 * 文件名是 key 的 SHA-256，文件头保存平台/平台内 ID/时长用于跨时长分桶找回同一首歌；
 * 内容主体复用 [LyricBundleCodec]。保存时禁止用行级歌词覆盖已有的真实逐字歌词。
 */
class LyricLibrary(
    private val dir: File,
) {
    private data class Meta(
        val platformId: String,
        val sourceId: String,
        val durationMs: Long,
        val fetchedAtMs: Long,
    )

    private fun escapeField(value: String): String =
        buildString {
            for (ch in value) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '\t' -> append("\\t")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    else -> append(ch)
                }
            }
        }

    private fun unescapeField(value: String): String {
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    '\\' -> out.append('\\')
                    else -> out.append(value[i + 1])
                }
                i += 2
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun fileFor(
        platformId: String,
        sourceId: String,
        durationMs: Long,
    ): File = File(dir, sha256(LyricCacheKey.libraryKey(platformId, sourceId, durationMs)) + ".lyr")

    private fun readFile(file: File): Pair<Meta, LyricBundle>? {
        if (!file.isFile || file.length() <= 0L || file.length() > 4_000_000L) return null
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        val headerEnd = text.indexOf("\nLYRICBUNDLE\t")
        if (headerEnd <= 0) return null
        val headerLines = text.substring(0, headerEnd).split('\n')
        if (headerLines.firstOrNull() != "LYRICLIB\t1") return null
        val fields = headerLines.getOrNull(1)?.split('\t') ?: return null
        if (fields.size < 8 || fields[0] != "M") return null
        val platform = unescapeField(fields[1])
        val source = unescapeField(fields[3])
        val duration = fields[5].toLongOrNull() ?: return null
        val payload = text.substring(headerEnd + 1)
        val bundle = LyricBundleCodec.decode(payload) ?: return null
        return Meta(platform, source, duration, bundle.fetchedAtMs) to bundle
    }

    private fun writeFile(
        file: File,
        platformId: String,
        sourceId: String,
        durationMs: Long,
        bundle: LyricBundle,
    ): Boolean =
        runCatching {
            dir.mkdirs()
            val header =
                buildString {
                    append("LYRICLIB\t1\n")
                    append("M\t")
                    append(escapeField(platformId))
                    append('\t')
                    append("src\t")
                    append(escapeField(sourceId))
                    append("\tdur\t")
                    append(durationMs)
                    append("\tbucket\t")
                    append(LyricCacheKey.durationBucket(durationMs))
                    append('\n')
                }
            val tmp = File(dir, file.name + ".tmp")
            tmp.writeText(header + LyricBundleCodec.encode(bundle))
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                file.writeText(header + LyricBundleCodec.encode(bundle))
                tmp.delete()
            }
            true
        }.getOrDefault(false)

    fun find(
        platformId: String,
        sourceId: String,
        durationMs: Long,
    ): LyricBundle? {
        fileFor(platformId, sourceId, durationMs).let { exact ->
            val hit = readFile(exact)
            if (hit != null && hit.first.platformId == platformId && hit.first.sourceId == sourceId) return hit.second
        }
        var best: LyricBundle? = null
        var bestTime = Long.MIN_VALUE
        dir.listFiles()?.filter { it.isFile && it.name.endsWith(".lyr") }?.forEach { file ->
            val hit = readFile(file) ?: return@forEach
            if (hit.first.platformId != platformId || hit.first.sourceId != sourceId) return@forEach
            if (hit.first.fetchedAtMs > bestTime) {
                bestTime = hit.first.fetchedAtMs
                best = hit.second
            }
        }
        return best
    }

    /** 不降级保存：已有真实逐字时，行级新结果不覆盖。 */
    fun save(
        platformId: String,
        sourceId: String,
        durationMs: Long,
        bundle: LyricBundle,
    ): LyricBundle {
        val existing = find(platformId, sourceId, durationMs)
        if (existing != null && existing.hasRealWordTimings && !bundle.hasRealWordTimings) return existing
        val target = fileFor(platformId, sourceId, durationMs)
        writeFile(target, platformId, sourceId, durationMs, bundle)
        dir.listFiles()?.filter { it.isFile && it.name.endsWith(".lyr") && it.name != target.name }?.forEach { file ->
            val hit = readFile(file) ?: return@forEach
            if (hit.first.platformId == platformId && hit.first.sourceId == sourceId) file.delete()
        }
        return bundle
    }

    fun remove(
        platformId: String,
        sourceId: String,
    ) {
        dir.listFiles()?.filter { it.isFile && it.name.endsWith(".lyr") }?.forEach { file ->
            val hit = readFile(file) ?: return@forEach
            if (hit.first.platformId == platformId && hit.first.sourceId == sourceId) file.delete()
        }
    }
}
