package com.kyant.backdrop.catalog

import android.util.Log
import com.kyant.backdrop.catalog.appstore.music.Song
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

internal data class PlayRecord(
    val song: Song,
    val at: Long,
    val sessionId: String = "",
    /** Actual playing milliseconds for this session; legacy records fall back to full duration. */
    val playedMs: Long = song.durationMs,
)

/**
 * Durable storage for the local play log.
 *
 * Lives under filesDir/user_data instead of filesDir/music_cache so clearing
 * cached data/images never deletes listening history. Writes use a sibling
 * temp file, fsync, and an atomic rename; the previous snapshot stays in .bak
 * and is used if the primary file cannot be parsed.
 */
internal class PlayHistoryStore(
    rootDir: File,
    private val legacyFile: File? = null,
    private val rename: (File, File) -> Unit = ::posixRename,
) {
    private val dir = rootDir
    private val file = File(dir, FILE_NAME)
    private val backup = File(dir, "$FILE_NAME.bak")
    private val temp = File(dir, "$FILE_NAME.tmp")
    private val backupTemp = File(dir, "$FILE_NAME.bak.tmp")

    @Synchronized
    fun load(): List<PlayRecord> {
        readFile(file)?.let { return it }
        readFile(backup)?.let { records ->
            runCatching { write(records, keepBackup = false) }
            return records
        }
        val legacy = legacyFile
        if (legacy != null && legacy.isFile) {
            val raw = runCatching { legacy.readText(Charsets.UTF_8) }.getOrNull()
            parse(raw)?.let { records ->
                val migrated = runCatching { write(records, keepBackup = false) }.isSuccess
                if (migrated) runCatching { legacy.delete() }
                return records
            }
        }
        return emptyList()
    }

    @Synchronized
    fun append(
        song: Song,
        at: Long = System.currentTimeMillis(),
    ): Boolean {
        val records = load().toMutableList()
        records.add(PlayRecord(song, at))
        return save(records.takeLast(MAX_RECORDS))
    }

    /** Inserts a session record or updates the same session in place (never double-counts). */
    @Synchronized
    fun upsertSession(record: PlayRecord): Boolean {
        val records = load().toMutableList()
        val index =
            if (record.sessionId.isBlank()) {
                -1
            } else {
                records.indexOfLast { it.sessionId == record.sessionId }
            }
        if (index >= 0) {
            // Out-of-order IO completions must not move a session's progress backwards.
            if (records[index].playedMs >= record.playedMs) return true
            records[index] = record
        } else {
            records.add(record)
        }
        return save(records.takeLast(MAX_RECORDS))
    }

    @Synchronized
    private fun save(records: List<PlayRecord>): Boolean =
        runCatching {
            write(records, keepBackup = true)
            true
        }.getOrElse { error ->
            Log.w(TAG, "save play history failed: ${error.javaClass.simpleName}")
            false
        }

    private fun readFile(target: File): List<PlayRecord>? {
        if (!target.isFile) return null
        val raw = runCatching { target.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return parse(raw)
    }

    private fun write(
        records: List<PlayRecord>,
        keepBackup: Boolean,
    ) {
        ensureDir()
        val arr = JSONArray()
        records.forEach {
            val item =
                JSONObject()
                    .put("song", songToJson(it.song))
                    .put("ts", it.at)
                    .put("ms", it.playedMs)
            if (it.sessionId.isNotBlank()) item.put("sid", it.sessionId)
            arr.put(item)
        }
        val bytes = arr.toString().toByteArray(Charsets.UTF_8)
        if (keepBackup && file.isFile) {
            runCatching {
                writeTemp(backupTemp, file.readBytes())
                replace(backupTemp, backup)
            }.onFailure { backupTemp.delete() }
        }
        writeTemp(temp, bytes)
        replace(temp, file)
        backupTemp.delete()
    }

    private fun ensureDir() {
        if (dir.isDirectory) return
        if (!dir.mkdirs() && !dir.isDirectory) throw IOException("cannot create " + dir.name)
    }

    private fun writeTemp(
        target: File,
        bytes: ByteArray,
    ) {
        try {
            FileOutputStream(target).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
        } catch (error: Exception) {
            target.delete()
            throw error
        }
    }

    private fun replace(
        source: File,
        target: File,
    ) = rename(source, target)

    private fun parse(raw: String?): List<PlayRecord>? {
        if (raw == null) return null
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return null
        val out = ArrayList<PlayRecord>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val song = o.optJSONObject("song") ?: continue
            val parsed = songFromJson(song)
            out +=
                PlayRecord(
                    song = parsed,
                    at = o.optLong("ts", 0L),
                    sessionId = o.optString("sid", ""),
                    playedMs = o.optLong("ms", parsed.durationMs).coerceAtLeast(0L),
                )
        }
        return out
    }

    companion object {
        private const val TAG = "PlayHistoryStore"
        const val FILE_NAME = "plays.json"
        const val MAX_RECORDS = 800
    }
}
