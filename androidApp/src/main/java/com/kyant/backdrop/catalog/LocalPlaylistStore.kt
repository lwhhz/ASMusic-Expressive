package com.kyant.backdrop.catalog

import android.util.Log
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylistOrigin
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Durable storage for user-created local playlists.
 *
 * This lives under filesDir/user_data instead of filesDir/music_cache so that
 * clearing cached API payloads never removes playlists. Writes go to a sibling
 * temporary file, are fsynced, and are then atomically renamed over the target.
 * The previous good file is kept as a .bak fallback for a damaged primary file.
 */
internal class LocalPlaylistStore(
    rootDir: File,
    private val rename: (File, File) -> Unit = ::posixRename,
) {
    private val dir = rootDir
    private val file = File(dir, FILE_NAME)
    private val backup = File(dir, "$FILE_NAME.bak")
    private val temp = File(dir, "$FILE_NAME.tmp")
    private val backupTemp = File(dir, "$FILE_NAME.bak.tmp")

    /**
     * Loads the current file, repairs from .bak when the primary is corrupt,
     * and migrates the legacy cache payload on first run after upgrade.
     */
    @Synchronized
    fun load(legacyJson: String?): List<LocalPlaylist> {
        readFile(file)?.let { return it }
        readFile(backup)?.let { list ->
            runCatching { write(list, keepBackup = false) }
            return list
        }
        if (!legacyJson.isNullOrBlank()) {
            parse(legacyJson)?.let { list ->
                runCatching { write(list, keepBackup = false) }
                return list
            }
        }
        return emptyList()
    }

    /** Returns false and leaves the previous primary file intact if writing fails. */
    @Synchronized
    fun save(list: List<LocalPlaylist>): Boolean =
        runCatching {
            write(list, keepBackup = true)
            true
        }.getOrElse { error ->
            Log.w(TAG, "save local playlists failed: ${error.javaClass.simpleName}")
            false
        }

    private fun readFile(target: File): List<LocalPlaylist>? {
        if (!target.isFile) return null
        val raw = runCatching { target.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return parse(raw)
    }

    private fun write(
        list: List<LocalPlaylist>,
        keepBackup: Boolean,
    ) {
        ensureDir()
        val bytes = localPlaylistsToJson(list).toString().toByteArray(Charsets.UTF_8)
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

    companion object {
        private const val TAG = "LocalPlaylistStore"
        const val FILE_NAME = "local_playlists.json"

        private fun parse(raw: String): List<LocalPlaylist>? {
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            val arr = json.optJSONArray("v") ?: return null
            val out = ArrayList<LocalPlaylist>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                out +=
                    LocalPlaylist(
                        id = id,
                        name = o.optString("name").ifBlank { "未命名歌单" },
                        coverUrl = o.optString("cover").takeIf { it.isNotBlank() },
                        createdAt = o.optLong("createdAt", 0L),
                        order = o.optInt("order", 0),
                        songs = songsFromJson(o.optJSONObject("songs")),
                        // 旧版本 JSON 没有 origin / meta 字段：按手动歌单 + 空元数据兼容加载。
                        originId = o.optString("origin").ifBlank { LocalPlaylistOrigin.MANUAL },
                        metadata = metadataFromJson(o.optJSONObject("meta")),
                    )
            }
            return out.sortedBy { it.order }
        }

        private fun metadataFromJson(json: JSONObject?): Map<String, String> {
            if (json == null) return emptyMap()
            val out = LinkedHashMap<String, String>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = json.optString(key)
                if (key.isNotBlank() && value.isNotBlank()) out[key] = value
            }
            return out
        }

        private fun localPlaylistsToJson(list: List<LocalPlaylist>): JSONObject =
            JSONObject().put(
                "v",
                JSONArray().apply {
                    list.forEach { p ->
                        val item =
                            JSONObject()
                                .put("id", p.id)
                                .put("name", p.name)
                                .put("cover", p.coverUrl ?: "")
                                .put("createdAt", p.createdAt)
                                .put("order", p.order)
                                .put("songs", songsToJson(p.songs))
                                .put("origin", p.originId)
                        if (p.metadata.isNotEmpty()) {
                            item.put("meta", JSONObject().apply { p.metadata.forEach { (k, v) -> put(k, v) } })
                        }
                        put(item)
                    }
                },
            )
    }
}
