package com.kyant.backdrop.catalog.tags

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Collections

/**
 * 本地标签快照与懒加载缓存：
 * - 轻量标签（标题/歌手/专辑等）按 URI + size + mtime 持久化，未变化的文件扫描时不再打开；
 * - 内嵌歌词与封面单独按指纹落盘并按需读取，文件被修改后旧指纹缓存自然失效；
 * - 单曲解析失败只返回 null，不写坏快照，也不影响其他歌曲。
 */
internal class LocalTagStore private constructor(
    private val reader: LocalTagReader,
    private val prefs: SharedPreferences,
    private val cacheRoot: File,
) {
    private val memory =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, LocalTagData>(64, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LocalTagData>?): Boolean = size > 256
            },
        )
    private val lyricsMemory =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, String>(16, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 16
            },
        )
    private val artworkMemory =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, ByteArray>(8, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean = size > 8
            },
        )

    fun cached(
        uri: String,
        sizeBytes: Long,
        modifiedMs: Long,
    ): LocalTagData? {
        val fingerprint = localFileFingerprint(sizeBytes, modifiedMs)
        val key = memoryKey(uri, fingerprint)
        memory[key]?.let { return it }
        val raw = runCatching { prefs.getString(prefKey(uri), null) }.getOrNull() ?: return null
        val parsed =
            runCatching {
                val json = JSONObject(raw)
                if (json.optInt("v", 0) != LOCAL_TAG_SNAPSHOT_VERSION) return@runCatching null
                if (json.optString("fp") != fingerprint) return@runCatching null
                LocalTagData.fromJson(json.getJSONObject("data"))
            }.getOrNull() ?: return null
        memory[key] = parsed
        return parsed
    }

    fun getOrRead(
        uri: String,
        sizeBytes: Long,
        modifiedMs: Long,
        force: Boolean = false,
    ): LocalTagData? {
        if (!force) cached(uri, sizeBytes, modifiedMs)?.let { return it }
        val fresh = reader.read(uri, includeLyrics = false) ?: return null
        storeSnapshot(uri, sizeBytes, modifiedMs, fresh)
        return fresh
    }

    fun readLyrics(
        uri: String,
        sizeBytes: Long,
        modifiedMs: Long,
    ): String? {
        val fingerprint = localFileFingerprint(sizeBytes, modifiedMs)
        val snapshot = cached(uri, sizeBytes, modifiedMs)
        if (snapshot != null && !snapshot.hasLyrics) return null
        val key = memoryKey(uri, fingerprint)
        lyricsMemory[key]?.let { return it }
        val file = File(File(cacheRoot, "lyrics"), fileKey(uri, fingerprint, "lrc"))
        if (file.isFile) {
            val cachedText = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
            if (!cachedText.isNullOrBlank()) {
                lyricsMemory[key] = cachedText
                return cachedText
            }
        }
        val full = reader.read(uri, includeLyrics = true) ?: return null
        val lyrics = full.lyrics?.trim()?.takeIf { it.isNotEmpty() }
        if (snapshot == null || snapshot.hasLyrics != full.hasLyrics) {
            storeSnapshot(uri, sizeBytes, modifiedMs, full.copy(lyrics = null), keepLyricsInMemory = false)
        }
        if (lyrics != null) {
            lyricsMemory[key] = lyrics
            writeAtomic(file, lyrics.toByteArray(Charsets.UTF_8))
        }
        return lyrics
    }

    fun readArtwork(
        uri: String,
        sizeBytes: Long,
        modifiedMs: Long,
        maxBytes: Int = MAX_ARTWORK_BYTES,
    ): ByteArray? {
        val fingerprint = localFileFingerprint(sizeBytes, modifiedMs)
        val snapshot = cached(uri, sizeBytes, modifiedMs)
        if (snapshot != null && !snapshot.hasArtwork) return null
        val key = memoryKey(uri, fingerprint)
        artworkMemory[key]?.let { return it }
        val file = File(File(cacheRoot, "artwork"), fileKey(uri, fingerprint, "img"))
        if (file.isFile && file.length() in 1..maxBytes.toLong()) {
            val cachedBytes = runCatching { file.readBytes() }.getOrNull()
            if (cachedBytes != null && cachedBytes.isNotEmpty()) {
                artworkMemory[key] = cachedBytes
                return cachedBytes
            }
        }
        val bytes = reader.readArtwork(uri, maxBytes)?.takeIf { it.isNotEmpty() } ?: return null
        artworkMemory[key] = bytes
        writeAtomic(file, bytes)
        return bytes
    }

    /** 只带 URI 的场景（如封面懒加载）从最近快照取指纹，使缓存随文件修改失效。 */
    fun readArtworkForUri(
        uri: String,
        maxBytes: Int = MAX_ARTWORK_BYTES,
    ): ByteArray? {
        val raw = runCatching { prefs.getString(prefKey(uri), null) }.getOrNull()
        if (raw == null) return reader.readArtwork(uri, maxBytes)?.takeIf { it.isNotEmpty() }
        val record =
            runCatching {
                val json = JSONObject(raw)
                if (json.optInt("v", 0) != LOCAL_TAG_SNAPSHOT_VERSION) return@runCatching null
                val parts = json.optString("fp").split(':')
                val size = parts.getOrNull(0)?.toLongOrNull() ?: return@runCatching null
                val modified = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                Triple(size, modified, LocalTagData.fromJson(json.getJSONObject("data")))
            }.getOrNull() ?: return reader.readArtwork(uri, maxBytes)?.takeIf { it.isNotEmpty() }
        if (!record.third.hasArtwork) return null
        return readArtwork(uri, record.first, record.second, maxBytes)
    }

    fun hasLyrics(
        uri: String,
        sizeBytes: Long,
        modifiedMs: Long,
    ): Boolean =
        cached(uri, sizeBytes, modifiedMs)?.hasLyrics == true ||
            readLyrics(uri, sizeBytes, modifiedMs).isNullOrBlank().not()

    /** 标签被外部编辑器改写后：丢弃该 URI 的内存与磁盘缓存，强制下次重新读取。 */
    fun invalidate(uri: String) {
        synchronized(memory) {
            memory.keys.removeAll { it.startsWith("$uri|") }
        }
        synchronized(lyricsMemory) {
            lyricsMemory.keys.removeAll { it.startsWith("$uri|") }
        }
        synchronized(artworkMemory) {
            artworkMemory.keys.removeAll { it.startsWith("$uri|") }
        }
        runCatching { prefs.edit().remove(prefKey(uri)).apply() }
        val prefix = uriDigest(uri)
        listOf("lyrics", "artwork").forEach { kind ->
            val dir = File(cacheRoot, kind)
            dir.listFiles { file -> file.isFile && file.name.startsWith(prefix) }?.forEach { runCatching { it.delete() } }
        }
    }

    private fun storeSnapshot(
        uri: String,
        sizeBytes: Long,
        modifiedMs: Long,
        data: LocalTagData,
        keepLyricsInMemory: Boolean = true,
    ) {
        val fingerprint = localFileFingerprint(sizeBytes, modifiedMs)
        val snapshot = data.copy(lyrics = null)
        memory[memoryKey(uri, fingerprint)] = snapshot
        val json =
            JSONObject()
                .put("v", LOCAL_TAG_SNAPSHOT_VERSION)
                .put("fp", fingerprint)
                .put("data", snapshot.toJson(includeLyrics = false))
        runCatching { prefs.edit().putString(prefKey(uri), json.toString()).apply() }
        if (!keepLyricsInMemory) return
    }

    private fun writeAtomic(
        file: File,
        bytes: ByteArray,
    ) {
        runCatching {
            val parent = file.parentFile ?: return
            if (!parent.isDirectory && !parent.mkdirs()) return
            val temp = File(parent, "${file.name}.tmp")
            temp.outputStream().use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            if (file.exists()) file.delete()
            if (!temp.renameTo(file)) temp.delete()
        }
    }

    private fun memoryKey(
        uri: String,
        fingerprint: String,
    ): String = "$uri|$fingerprint"

    private fun prefKey(uri: String): String = "tag_" + uriDigest(uri)

    private fun fileKey(
        uri: String,
        fingerprint: String,
        extension: String,
    ): String = "${uriDigest(uri)}_${digest(fingerprint)}.$extension"

    private fun uriDigest(uri: String): String = digest(uri)

    companion object {
        const val MAX_ARTWORK_BYTES: Int = 12 * 1024 * 1024

        @Volatile private var instance: LocalTagStore? = null

        fun get(context: Context): LocalTagStore =
            instance ?: synchronized(this) {
                instance ?: LocalTagStore(
                    reader = AndroidLocalTagReader(context.applicationContext),
                    prefs = context.applicationContext.getSharedPreferences("local_tag_snapshots_v2", Context.MODE_PRIVATE),
                    cacheRoot = File(context.applicationContext.filesDir, "local_tag_cache"),
                ).also { instance = it }
            }

        private fun digest(value: String): String =
            MessageDigest
                .getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
                .take(12)
                .joinToString("") { "%02x".format(it) }
    }
}
