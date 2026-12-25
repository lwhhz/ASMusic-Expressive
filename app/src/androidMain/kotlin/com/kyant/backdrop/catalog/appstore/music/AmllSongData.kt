package com.kyant.backdrop.catalog.appstore.music

import android.content.Context
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Data the AMLL WebView page needs: the TTML lyric (CC0 amll-ttml-db, any mirror), an
 * LRCLIB line-level fallback, and the album cover as a same-origin local URL served by
 * the asset loader. The page no longer runs from `file://`, so WebGL can upload the
 * cover without inlining the whole image as a base64 data URL.
 *
 * Lookup order for lyrics:
 *  1. `{neteaseId}.ttml` from the configured mirror (`%p` = dir, `%s` = file stem)
 *  2. `metadata/raw-lyrics-index.jsonl` → by Netease id, then fuzzy title + artist
 *  3. `raw-lyrics/{file}.ttml`
 *  4. Netease yrc lines (fallback, pushed from Kotlin)
 *  5. LRCLIB line-level lyrics, only when Netease returned nothing
 */
internal object AmllSongData {
    const val DEFAULT_SOURCE = "https://amlldb.bikonoo.com/%p/%s.ttml"

    /** Fallback hosts, used when the configured mirror does not answer. */
    private val FALLBACK_ROOTS =
        listOf(
            "https://cdn.jsdelivr.net/gh/amll-dev/amll-ttml-db@main",
            "https://raw.githubusercontent.com/amll-dev/amll-ttml-db/main",
        )

    private const val MISS_TTL_MS = 7L * 24 * 60 * 60 * 1000
    private const val INDEX_TTL_MS = 7L * 24 * 60 * 60 * 1000

    private data class FetchResult(
        val bytes: ByteArray?,
        val complete: Boolean,
    )

    private data class IndexFetch(
        val file: File?,
        val complete: Boolean,
    )

    private data class LookupResult(
        val file: String?,
        val complete: Boolean,
    )

    private class IndexBuild(
        val signature: String,
    ) {
        val done = CountDownLatch(1)

        @Volatile var success = false
    }

    private val indexLock = Any()
    private var activeBuild: IndexBuild? = null

    private fun ttmlDir(ctx: Context) = File(ctx.cacheDir, "amll_ttml").apply { mkdirs() }

    private fun coverDir(ctx: Context) = File(ctx.cacheDir, "amll_cover").apply { mkdirs() }

    private fun indexDir(ctx: Context) = File(ctx.cacheDir, "amll_index")

    private fun fetch(
        url: String,
        maxBytes: Long,
        deadlineAt: Long,
    ): ByteArray? =
        runCatching {
            val remaining = AmllLookupPolicy.remaining(deadlineAt, System.currentTimeMillis())
            if (remaining <= 0L) return null
            val connection =
                (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = remaining.coerceAtMost(8_000L).toInt()
                    readTimeout = remaining.coerceAtMost(20_000L).toInt()
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "MusicApp-AMLL")
                }
            try {
                if (System.currentTimeMillis() >= deadlineAt) return null
                if (connection.responseCode !in 200..299) {
                    null
                } else if (BoundedIo.declaredLengthExceeds(connection, maxBytes)) {
                    null
                } else {
                    connection.inputStream.use { BoundedIo.readBounded(it, maxBytes) }
                }
            } finally {
                connection.disconnect()
            }
        }.getOrNull()

    /**
     * Probes all mirrors concurrently and returns the first non-empty body before
     * [deadlineAt]. `complete` is false when the deadline interrupted pending probes,
     * so callers won't cache a negative result based on an inconclusive attempt.
     */
    private fun firstNonEmpty(
        urls: List<String>,
        maxBytes: Long,
        deadlineAt: Long,
    ): FetchResult {
        if (urls.isEmpty()) return FetchResult(null, true)
        if (AmllLookupPolicy.remaining(deadlineAt, System.currentTimeMillis()) <= 0L) {
            return FetchResult(null, false)
        }
        val executor =
            Executors.newFixedThreadPool(urls.size) { runnable ->
                Thread(runnable, "amll-fetch").apply { isDaemon = true }
            }
        try {
            val completion = ExecutorCompletionService<ByteArray?>(executor)
            for (url in urls) completion.submit { fetch(url, maxBytes, deadlineAt) }
            var completed = 0
            while (completed < urls.size) {
                val remaining = AmllLookupPolicy.remaining(deadlineAt, System.currentTimeMillis())
                if (remaining <= 0L) return FetchResult(null, false)
                val future =
                    completion.poll(remaining, TimeUnit.MILLISECONDS)
                        ?: return FetchResult(null, false)
                completed++
                val bytes = runCatching { future.get() }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) return FetchResult(bytes, true)
            }
            return FetchResult(null, true)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            return FetchResult(null, false)
        } finally {
            executor.shutdownNow()
        }
    }

    private fun rootOf(template: String): String = template.substringBefore("/%p").ifEmpty { "https://amlldb.bikonoo.com" }

    /** The configured template plus the built-in mirrors, in order. */
    private fun songUrls(
        template: String,
        dir: String,
        stem: String,
    ): List<String> {
        val urls = mutableListOf<String>()
        if (template.contains("%p") && template.contains("%s")) {
            urls += template.replace("%p", dir).replace("%s", stem)
        } else if (template.isNotBlank()) {
            urls += template.trimEnd('/') + "/$dir/$stem.ttml"
        }
        for (root in FALLBACK_ROOTS) urls += "$root/$dir/$stem.ttml"
        return urls.distinct()
    }

    private fun indexUrls(template: String): List<String> =
        (listOf(rootOf(template)) + FALLBACK_ROOTS)
            .map { "$it/metadata/raw-lyrics-index.jsonl" }
            .distinct()

    /** TTML text for a song, or null when nothing is available within the lookup budget. */
    fun ttml(
        ctx: Context,
        songId: Long,
        title: String,
        artist: String,
        enabled: Boolean,
        template: String,
    ): String? {
        if (!enabled) return null
        val dir = ttmlDir(ctx)
        val hit = File(dir, "$songId.ttml")
        if (hit.isFile && hit.length() > 0L) {
            if (hit.length() <= RemoteLimits.MAX_LYRIC_BYTES) {
                return runCatching { hit.readText() }.getOrNull()
            }
            hit.delete()
        }
        val miss = File(dir, "$songId.miss")
        if (miss.isFile && System.currentTimeMillis() - miss.lastModified() < MISS_TTL_MS) {
            return null
        }

        val overallEnd = System.currentTimeMillis() + AmllLookupPolicy.TOTAL_BUDGET_MS
        var conclusive = true

        val directEnd =
            AmllLookupPolicy.stageDeadline(
                overallEnd,
                System.currentTimeMillis(),
                AmllLookupPolicy.DIRECT_STAGE_MS,
            )
        val direct =
            firstNonEmpty(
                songUrls(template, "ncm-lyrics", songId.toString()),
                RemoteLimits.MAX_LYRIC_BYTES,
                directEnd,
            )
        var bytes = direct.bytes
        if (bytes == null && !direct.complete) conclusive = false

        if (bytes == null) {
            val now = System.currentTimeMillis()
            val indexEnd =
                AmllLookupPolicy.stageDeadline(
                    overallEnd,
                    now,
                    AmllLookupPolicy.INDEX_STAGE_MS,
                )
            val lookup =
                if (now < overallEnd) {
                    indexLookup(ctx, songId, title, artist, template, indexEnd)
                } else {
                    LookupResult(null, false)
                }
            if (!lookup.complete) conclusive = false
            val rawFile = lookup.file
            if (rawFile != null && System.currentTimeMillis() < overallEnd) {
                val stem = rawFile.removeSuffix(".ttml")
                val rawEnd =
                    AmllLookupPolicy.stageDeadline(
                        overallEnd,
                        System.currentTimeMillis(),
                        AmllLookupPolicy.RAW_STAGE_MS,
                    )
                val raw =
                    firstNonEmpty(
                        songUrls(template, "raw-lyrics", stem),
                        RemoteLimits.MAX_LYRIC_BYTES,
                        rawEnd,
                    )
                bytes = raw.bytes
                if (bytes == null && !raw.complete) conclusive = false
            }
        }

        if (bytes == null || bytes.isEmpty()) {
            // Only cache a miss when every attempted stage finished conclusively; a
            // budget timeout or still-building index must stay retryable.
            if (conclusive) {
                runCatching { miss.writeText("") }
                runCatching { miss.setLastModified(System.currentTimeMillis()) }
            }
            return null
        }
        runCatching { hit.writeBytes(bytes) }
            .onSuccess { runCatching { miss.delete() } }
        return runCatching { hit.readText() }.getOrNull()
    }

    // ---------------------------------------------------------------- index lookup

    private fun indexFile(
        ctx: Context,
        template: String,
        deadlineAt: Long,
    ): IndexFetch {
        val file = File(ttmlDir(ctx), "raw-lyrics-index.jsonl")
        val fresh =
            file.isFile && file.length() in 1L..RemoteLimits.MAX_INDEX_BYTES &&
                System.currentTimeMillis() - file.lastModified() < INDEX_TTL_MS
        if (fresh) return IndexFetch(file, true)
        val fetched =
            firstNonEmpty(
                indexUrls(template),
                RemoteLimits.MAX_INDEX_BYTES,
                deadlineAt,
            )
        val bytes = fetched.bytes
        if (bytes != null && bytes.isNotEmpty()) {
            val written = runCatching { file.writeBytes(bytes) }.isSuccess
            if (written) return IndexFetch(file, true)
            return IndexFetch(null, false)
        }
        val stale = file.takeIf { it.isFile && it.length() in 1L..RemoteLimits.MAX_INDEX_BYTES }
        if (stale != null) return IndexFetch(stale, true)
        return IndexFetch(null, fetched.complete)
    }

    private fun ensureIndexBuckets(
        ctx: Context,
        source: File,
        deadlineAt: Long,
    ): Boolean {
        val dir = indexDir(ctx)
        val signature = AmllLyricIndex.signature(source)
        if (AmllLyricIndex.isReady(source, dir)) return true
        val build =
            synchronized(indexLock) {
                if (AmllLyricIndex.isReady(source, dir)) return true
                val current = activeBuild
                if (current != null && current.signature == signature) {
                    current
                } else {
                    val created = IndexBuild(signature)
                    activeBuild = created
                    Thread({
                        try {
                            created.success = AmllLyricIndex.build(source, dir)
                        } finally {
                            created.done.countDown()
                            synchronized(indexLock) {
                                if (activeBuild === created) activeBuild = null
                            }
                        }
                    }, "amll-index-build").apply {
                        isDaemon = true
                        priority = Thread.MIN_PRIORITY
                        start()
                    }
                    created
                }
            }
        val remaining = AmllLookupPolicy.remaining(deadlineAt, System.currentTimeMillis())
        if (remaining <= 0L) return false
        val finished =
            runCatching {
                build.done.await(remaining, TimeUnit.MILLISECONDS)
            }.getOrDefault(false)
        return finished && build.success && AmllLyricIndex.isReady(source, dir)
    }

    private fun indexLookup(
        ctx: Context,
        songId: Long,
        title: String,
        artist: String,
        template: String,
        deadlineAt: Long,
    ): LookupResult {
        val fetched = indexFile(ctx, template, deadlineAt)
        val file = fetched.file ?: return LookupResult(null, fetched.complete)
        if (!ensureIndexBuckets(ctx, file, deadlineAt)) return LookupResult(null, false)
        val dir = indexDir(ctx)
        val hit =
            synchronized(indexLock) {
                AmllLyricIndex.lookup(dir, songId, title, artist)
            }
        return LookupResult(hit, true)
    }

    // -------------------------------------------------------------------- LRCLIB

    /**
     * Line-level lyrics from LRCLIB (free, huge catalogue) — used only when Netease
     * returned no lyric at all. Returns the same simple JSON shape as [linesJson].
     */
    fun lrclibLines(
        ctx: Context,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
    ): String? {
        if (title.isBlank()) return null
        val cache = File(ttmlDir(ctx), "lrclib_" + Integer.toHexString("$title|$artist".hashCode()) + ".json")
        if (cache.isFile && cache.length() > 0L) {
            if (cache.length() <= RemoteLimits.MAX_LYRIC_BYTES) {
                return runCatching { cache.readText() }.getOrNull()
            }
            cache.delete()
        }
        val encoded =
            runCatching {
                "track_name=" + URLEncoder.encode(title, "UTF-8") +
                    "&artist_name=" + URLEncoder.encode(artist, "UTF-8") +
                    (if (album.isNotBlank()) "&album_name=" + URLEncoder.encode(album, "UTF-8") else "") +
                    (if (durationMs > 0) "&duration=" + (durationMs / 1000) else "")
            }.getOrNull() ?: return null
        val deadline = System.currentTimeMillis() + AmllLookupPolicy.TOTAL_BUDGET_MS
        val bytes =
            firstNonEmpty(
                listOf("https://lrclib.net/api/get?$encoded"),
                RemoteLimits.MAX_LYRIC_BYTES,
                deadline,
            ).bytes ?: firstNonEmpty(
                listOf(
                    "https://lrclib.net/api/search?q=" +
                        URLEncoder.encode("$title $artist", "UTF-8"),
                ),
                RemoteLimits.MAX_LYRIC_BYTES,
                deadline,
            ).bytes ?: return null
        val text = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull() ?: return null
        val synced =
            runCatching {
                val trimmed = text.trim()
                if (trimmed.startsWith("[")) {
                    val arr = JSONArray(trimmed)
                    (0 until arr.length())
                        .mapNotNull { i -> arr.optJSONObject(i)?.optString("syncedLyrics") }
                        .firstOrNull { it.isNotBlank() }
                } else {
                    JSONObject(trimmed).optString("syncedLyrics").takeIf { it.isNotBlank() }
                }
            }.getOrNull() ?: return null
        val json = lrcToJson(synced) ?: return null
        runCatching { cache.writeText(json) }
        return json
    }

    /** Standard LRC (multi-tag / offset / enhanced words) -> AMLL line JSON. */
    private fun lrcToJson(lrc: String): String? {
        val lines = LrcParser.parse(lrc)
        if (lines.isEmpty()) return null
        val out = StringBuilder("[")
        lines.forEachIndexed { index, line ->
            if (index > 0) out.append(',')
            out.append('{').append("\"t\":").append(line.timeMs)
            out.append(",\"text\":").append(quote(line.text))
            if (line.words.isNotEmpty()) {
                out.append(",\"w\":[")
                line.words.forEachIndexed { wi, word ->
                    if (wi > 0) out.append(',')
                    out.append('{')
                    out.append("\"t\":").append(word.timeMs)
                    out.append(",\"d\":").append(word.durationMs)
                    out.append(",\"s\":").append(quote(word.text))
                    out.append('}')
                }
                out.append(']')
            }
            out.append('}')
        }
        out.append(']')
        return out.toString()
    }

    // ---------------------------------------------------------------------- cover

    /** Album cover cached on disk and returned as a same-origin asset URL; null on failure. */
    fun coverLocalUrl(
        ctx: Context,
        url: String?,
    ): String? {
        if (url.isNullOrBlank()) return null
        val name = Integer.toHexString(url.hashCode()) + ".img"
        val file = File(coverDir(ctx), name)
        if (file.isFile && (
                file.length() <= 0L || file.length() > RemoteLimits.MAX_IMAGE_BYTES ||
                    !acceptableCoverFile(file)
            )
        ) {
            file.delete()
        }
        if (!file.isFile) {
            val bytes =
                firstNonEmpty(
                    listOf(url),
                    RemoteLimits.MAX_IMAGE_BYTES,
                    System.currentTimeMillis() + AmllLookupPolicy.TOTAL_BUDGET_MS,
                ).bytes
            if (bytes == null || bytes.isEmpty() || !acceptableCoverBytes(bytes)) return null
            runCatching { file.writeBytes(bytes) }.onFailure { return null }
        }
        if (!file.isFile || file.length() <= 0L || file.length() > RemoteLimits.MAX_IMAGE_BYTES) {
            file.delete()
            return null
        }
        return AmllWebPolicy.coverUrl(name)
    }

    private fun acceptableCoverFile(file: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
        return RemoteLimits.isAcceptableDimensions(bounds.outWidth, bounds.outHeight)
    }

    private fun acceptableCoverBytes(bytes: ByteArray): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) }
        return RemoteLimits.isAcceptableDimensions(bounds.outWidth, bounds.outHeight)
    }

    // --------------------------------------------------------------------- lyrics

    /**
     * Netease lyric lines as JSON for the page. Word timings are kept when the yrc
     * parser produced them, so AMLL still gets karaoke timing without a TTML file.
     */
    fun linesJson(
        lines: List<LyricLine>,
        allowSynth: Boolean = true,
    ): String {
        val sb = StringBuilder("[")
        lines.forEachIndexed { index, line ->
            if (index > 0) sb.append(',')
            sb.append('{')
            sb.append("\"t\":").append(line.timeMs)
            sb.append(",\"text\":").append(quote(line.text))
            line.translation?.let { sb.append(",\"tr\":").append(quote(it)) }
            val timed =
                line.timedWords(
                    lines.getOrNull(index + 1)?.timeMs ?: (line.timeMs + 3_000L),
                    allowSynth,
                )
            if (timed.isNotEmpty()) {
                sb.append(",\"w\":[")
                timed.forEachIndexed { wi, word ->
                    if (wi > 0) sb.append(',')
                    sb.append('{')
                    sb.append("\"t\":").append(word.timeMs)
                    sb.append(",\"d\":").append(word.durationMs)
                    sb.append(",\"s\":").append(quote(word.text))
                    sb.append('}')
                }
                sb.append(']')
            }
            sb.append('}')
        }
        sb.append(']')
        return sb.toString()
    }

    private fun quote(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> {
                    sb.append("\\\"")
                }

                '\\' -> {
                    sb.append("\\\\")
                }

                '\n' -> {
                    sb.append("\\n")
                }

                '\r' -> {
                    sb.append("\\r")
                }

                '\t' -> {
                    sb.append("\\t")
                }

                '<' -> {
                    sb.append("\\u003c")
                }

                '>' -> {
                    sb.append("\\u003e")
                }

                '&' -> {
                    sb.append("\\u0026")
                }

                '\u2028' -> {
                    sb.append("\\u2028")
                }

                '\u2029' -> {
                    sb.append("\\u2029")
                }

                else -> {
                    if (ch < ' ') {
                        sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }
}
