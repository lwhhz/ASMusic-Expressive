package com.kyant.backdrop.catalog.appstore.music

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter

/**
 * Local on-disk, hash-bucketed index for `raw-lyrics-index.jsonl`.
 *
 * The downloaded JSONL can be tens of megabytes; scanning it line by line for every
 * song is O(N) per lookup. Building the buckets once turns each lookup into reading
 * only one small id bucket and/or one small normalized-title bucket.
 */
object AmllLyricIndex {
    private const val META_FILE = "meta"
    private const val ID_PREFIX = "id_"
    private const val TITLE_PREFIX = "title_"
    private const val BUCKET_COUNT = AmllLookupPolicy.BUCKET_COUNT

    private data class Entry(
        val raw: String,
        val title: String,
        val artist: String,
        val ids: List<String>,
    )

    fun signature(source: File): String = "${source.length()}:${source.lastModified()}"

    fun isReady(
        source: File,
        dir: File,
    ): Boolean {
        if (!source.isFile || !dir.isDirectory) return false
        val meta = File(dir, META_FILE)
        if (!meta.isFile || meta.length() > 256L) return false
        val value = runCatching { meta.readText().trim() }.getOrNull() ?: return false
        return value == signature(source)
    }

    /** Builds all buckets into a temp directory and publishes them atomically. */
    fun build(
        source: File,
        dir: File,
    ): Boolean {
        if (!source.isFile) return false
        val parent = dir.parentFile ?: return false
        if (!parent.isDirectory && !parent.mkdirs()) return false
        val temp = File(parent, dir.name + ".tmp_" + System.nanoTime())
        if (temp.exists()) temp.deleteRecursively()
        if (!temp.mkdirs()) return false
        val idWriters = arrayOfNulls<BufferedWriter>(BUCKET_COUNT)
        val titleWriters = arrayOfNulls<BufferedWriter>(BUCKET_COUNT)
        try {
            for (i in 0 until BUCKET_COUNT) {
                val suffix = bucketName(i)
                idWriters[i] = writer(File(temp, "$ID_PREFIX$suffix"))
                titleWriters[i] = writer(File(temp, "$TITLE_PREFIX$suffix"))
            }
            source.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.length > RemoteLimits.MAX_INDEX_LINE_CHARS) continue
                    val entry = parse(line) ?: continue
                    for (id in entry.ids) {
                        val writer = idWriters[AmllLookupPolicy.bucketOf(id)] ?: continue
                        writer
                            .append(id)
                            .append('\t')
                            .append(entry.raw)
                            .append('\n')
                    }
                    if (entry.title.isNotEmpty()) {
                        val writer = titleWriters[AmllLookupPolicy.bucketOf(entry.title)] ?: continue
                        writer
                            .append(entry.title)
                            .append('\t')
                            .append(entry.raw)
                            .append('\t')
                            .append(entry.artist)
                            .append('\n')
                    }
                }
            }
            idWriters.forEach { it?.close() }
            titleWriters.forEach { it?.close() }
            idWriters.fill(null)
            titleWriters.fill(null)
            File(temp, META_FILE).writeText(signature(source))
            if (dir.exists() && !dir.deleteRecursively()) return false
            if (!temp.renameTo(dir)) return false
            return true
        } catch (_: Throwable) {
            return false
        } finally {
            idWriters.forEach { runCatching { it?.close() } }
            titleWriters.forEach { runCatching { it?.close() } }
            if (temp.exists()) runCatching { temp.deleteRecursively() }
        }
    }

    /** Exact song-id hit first, then normalized title with an artist-match boost. */
    fun lookup(
        dir: File,
        songId: Long,
        title: String,
        artist: String,
    ): String? {
        if (!dir.isDirectory) return null
        val id = songId.toString()
        val idBucket = File(dir, "$ID_PREFIX${bucketName(AmllLookupPolicy.bucketOf(id))}")
        if (idBucket.isFile) {
            runCatching {
                idBucket.bufferedReader(Charsets.UTF_8).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.startsWith(id) && line.length > id.length &&
                            line[id.length] == '\t'
                        ) {
                            return line.substring(id.length + 1)
                        }
                    }
                }
            }
        }
        val wantTitle = AmllLookupPolicy.normalize(title)
        if (wantTitle.isEmpty()) return null
        val wantArtist = AmllLookupPolicy.normalize(artist)
        val titleBucket =
            File(dir, "$TITLE_PREFIX${bucketName(AmllLookupPolicy.bucketOf(wantTitle))}")
        if (!titleBucket.isFile) return null
        var best: String? = null
        var bestScore = 0
        runCatching {
            titleBucket.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val firstTab = line.indexOf('\t')
                    if (firstTab <= 0) continue
                    if (line.substring(0, firstTab) != wantTitle) continue
                    val secondTab = line.indexOf('\t', firstTab + 1)
                    val raw =
                        if (secondTab < 0) {
                            line.substring(firstTab + 1)
                        } else {
                            line.substring(firstTab + 1, secondTab)
                        }
                    if (raw.isEmpty()) continue
                    val entryArtist = if (secondTab < 0) "" else line.substring(secondTab + 1)
                    val score =
                        if (wantArtist.isNotEmpty() && entryArtist.contains(wantArtist)) 2 else 1
                    if (score > bestScore) {
                        bestScore = score
                        best = raw
                        if (score == 2) return@use
                    }
                }
            }
        }
        return best
    }

    private fun parse(line: String): Entry? =
        runCatching {
            if (line.isBlank()) return null
            val json = JSONObject(line)
            val raw = json.optString("rawLyricFile").trim()
            if (raw.isEmpty() || raw.any { it == '\t' || it == '\n' || it == '\r' }) return null
            val meta = json.optJSONArray("metadata") ?: return null
            var name = ""
            var artist = ""
            val ids = mutableListOf<String>()
            for (i in 0 until meta.length()) {
                val pair = meta.optJSONArray(i) ?: continue
                val key = pair.optString(0)
                val values: JSONArray = pair.optJSONArray(1) ?: continue
                when (key) {
                    "musicName" -> if (values.length() > 0) name = values.optString(0)

                    "artists" -> if (values.length() > 0) artist = values.optString(0)

                    "ncmMusicId" -> for (j in 0 until values.length()) {
                        val value = values.optString(j).trim()
                        if (value.isNotEmpty()) ids += value
                    }
                }
            }
            val normalizedTitle = AmllLookupPolicy.normalize(name)
            val normalizedArtist = AmllLookupPolicy.normalize(artist)
            if (ids.isEmpty() && normalizedTitle.isEmpty()) return null
            Entry(raw, normalizedTitle, normalizedArtist, ids.distinct())
        }.getOrNull()

    private fun writer(file: File): BufferedWriter = BufferedWriter(OutputStreamWriter(FileOutputStream(file), Charsets.UTF_8), 4096)

    private fun bucketName(index: Int): String = index.toString().padStart(2, '0') + ".txt"
}
