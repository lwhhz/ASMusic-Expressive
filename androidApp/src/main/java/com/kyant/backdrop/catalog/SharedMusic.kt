package com.kyant.backdrop.catalog

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import com.kyant.backdrop.catalog.tags.LocalTagStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Shared Android music library and the persistent index of ASMusic audio downloads. */
internal class SharedMusic(
    context: Context,
    /** 由图片仓库提供封面 JPEG；拿不到时下载仍照常进行，只是不写封面标签。 */
    private val coverBytes: suspend (Song) -> ByteArray? = { null },
) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private val index = app.getSharedPreferences("shared_music_downloads_v1", Context.MODE_PRIVATE)
    private val artworkBackfillPrefs = app.getSharedPreferences("shared_music_artwork_backfill_v1", Context.MODE_PRIVATE)

    /**
     * Metadata of completed downloads keyed by platformKey. Keeping the original platform,
     * source id and online cover here lets a downloaded track keep its online cover, lyrics
     * and platform label while still playing from the local file through [index].
     */
    private val metaIndex = app.getSharedPreferences("shared_music_downloads_meta_v1", Context.MODE_PRIVATE)

    fun readPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    fun canScan(): Boolean = app.checkSelfPermission(readPermission()) == PackageManager.PERMISSION_GRANTED

    suspend fun scan(): List<Song> =
        withContext(Dispatchers.IO) {
            if (!canScan()) return@withContext emptyList()
            val modern = Build.VERSION.SDK_INT >= 29
            val columns =
                arrayListOf(
                    "_id",
                    "title",
                    "_display_name",
                    "artist",
                    "album",
                    "album_id",
                    "duration",
                    "_size",
                    "track",
                    "genre",
                    "bitrate",
                    "mime_type",
                    "is_music",
                    "date_modified",
                )
            columns += if (modern) "relative_path" else "_data"
            val selection =
                when {
                    Build.VERSION.SDK_INT >= 30 -> "_size > 0 AND is_pending = 0 AND is_trashed = 0"
                    modern -> "_size > 0 AND is_pending = 0"
                    else -> "_size > 0"
                }
            val downloads =
                index.all.values
                    .filterIsInstance<String>()
                    .toHashSet()
            val candidates = mutableListOf<LocalMediaRow>()
            try {
                for (collection in audioCollections()) {
                    currentCoroutineContext().ensureActive()
                    try {
                        resolver
                            .query(
                                collection.uri,
                                columns.toTypedArray(),
                                selection,
                                null,
                                null,
                            )?.use { cursor ->
                                while (cursor.moveToNext()) {
                                    currentCoroutineContext().ensureActive()
                                    val uri = ContentUris.withAppendedId(collection.uri, cursor.number("_id")).toString()
                                    val displayName =
                                        cursor.text("_display_name") ?: cursor.text("title") ?: "未知曲目"
                                    val dataPath = if (modern) null else cursor.text("_data")
                                    val legacyFile =
                                        if (modern) {
                                            null
                                        } else {
                                            dataPath?.let { Uri.fromFile(File(it)).toString() }
                                        }
                                    val relativePath = if (modern) cursor.text("relative_path") else null
                                    val folder =
                                        if (modern) {
                                            normalizeLocalFolder(relativePath)
                                        } else {
                                            localFolderFromDataPath(dataPath)
                                        }
                                    val rawTrack = cursor.number("track")
                                    candidates +=
                                        LocalMediaRow(
                                            uri = uri,
                                            displayName = displayName,
                                            title = cursor.text("title"),
                                            artist = cursor.text("artist"),
                                            album = cursor.text("album"),
                                            albumId = cursor.number("album_id"),
                                            durationMs = cursor.number("duration"),
                                            trackNo = (rawTrack % 1000L).toInt().takeIf { it > 0 },
                                            genre = cursor.text("genre"),
                                            bitrateKbps = (cursor.number("bitrate") / 1000L).toInt(),
                                            sizeBytes = cursor.number("_size"),
                                            isMusic = cursor.number("is_music") != 0L,
                                            mimeType = cursor.text("mime_type"),
                                            relativePath = relativePath,
                                            dataPath = dataPath,
                                            downloaded = uri in downloads || (legacyFile != null && legacyFile in downloads),
                                            volumeId = collection.volumeId,
                                            volumeLabel = collection.volumeLabel,
                                            folder = folder,
                                            modifiedMs = cursor.number("date_modified") * 1000L,
                                        )
                                }
                            }
                    } catch (_: IllegalArgumentException) {
                        // 存储卷可能在枚举与查询之间被移除。
                    }
                }
            } catch (_: SecurityException) {
                // Permission can be revoked while the scan is starting.
                return@withContext emptyList()
            }
            val tagStore = LocalTagStore.get(app)
            // 内嵌标签按 URI + 大小 + 修改时间复用快照；并发上限 2，单曲失败只回退该曲。
            val permits = Semaphore(2)
            val songs =
                coroutineScope {
                    candidates
                        .map { row ->
                            async {
                                currentCoroutineContext().ensureActive()
                                val tags =
                                    permits.withPermit {
                                        runCatching {
                                            tagStore.getOrRead(row.uri, row.sizeBytes, row.modifiedMs)
                                        }.getOrNull()
                                    }
                                resolveLocalTrack(
                                    row = row,
                                    tags = tags,
                                    isReadable = { value -> isReadable(Uri.parse(value)) },
                                    probeDurationMs = { value -> probeDuration(Uri.parse(value)) },
                                )
                            }
                        }.awaitAll()
                        .filterNotNull()
                }
            songs.sortedWith(compareBy<Song> { it.name.lowercase(Locale.ROOT) }.thenBy { it.id })
        }

    private data class LocalAudioCollection(
        val volumeId: String,
        val volumeLabel: String,
        val uri: Uri,
    )

    private fun audioCollections(): List<LocalAudioCollection> {
        if (Build.VERSION.SDK_INT < 29) {
            return listOf(
                LocalAudioCollection(
                    volumeId = "primary",
                    volumeLabel = "内部存储",
                    uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                ),
            )
        }
        val primary = MediaStore.VOLUME_EXTERNAL_PRIMARY
        val volumes =
            runCatching { MediaStore.getExternalVolumeNames(app) }
                .getOrDefault(emptySet())
                .sortedWith(compareBy<String> { if (it == primary) 0 else 1 }.thenBy { it })
                .ifEmpty { setOf(primary) }
        val extraVolumes = volumes.filter { it != primary }
        return volumes.map { volume ->
            val label =
                when {
                    volume == primary -> "内部存储"
                    extraVolumes.size <= 1 -> "外置存储"
                    else -> "外置存储 ${extraVolumes.indexOf(volume) + 1}"
                }
            LocalAudioCollection(
                volumeId = volume,
                volumeLabel = label,
                uri = MediaStore.Audio.Media.getContentUri(volume),
            )
        }
    }

    data class DownloadedLibrary(
        val sourceKeys: Set<String>,
        val songs: List<Song>,
    )

    suspend fun scanDownloads(): DownloadedLibrary =
        withContext(Dispatchers.IO) {
            val sourceKeys = mutableSetOf<String>()
            val songsByUri = linkedMapOf<String, Song>()
            for ((key, entry) in index.all) {
                currentCoroutineContext().ensureActive()
                val value = entry as? String ?: continue
                val uri = Uri.parse(value)
                if (!isReadable(uri)) continue
                sourceKeys += key
                songsByUri.getOrPut(value) { downloadedSong(key, uri) }
            }
            DownloadedLibrary(sourceKeys, songsByUri.values.sortedBy { it.name.lowercase(Locale.ROOT) })
        }

    /** Persist the source metadata of a completed download so scans can restore online details. */
    fun rememberDownloadMeta(song: Song) {
        if (song.platform == MusicPlatform.Local) return
        val sourceId = song.sourceId.ifBlank { song.id.toString() }
        val json =
            JSONObject()
                .put("platform", song.platform.id)
                .put("sourceId", sourceId)
                .put("name", song.name)
                .put("artist", song.artist)
                .put("album", song.album)
                .put("albumId", song.albumId)
                .put("artistId", song.artistId)
                .put("durationMs", song.durationMs)
                .put("coverUrl", song.coverUrl.orEmpty())
                .put("platformExtra", song.platformExtra)
                .put("albumSourceId", song.albumSourceId)
                .put("artistSourceId", song.artistSourceId)
                .put("bitrateKbps", song.bitrateKbps)
        metaIndex.edit().putString(song.platformKey, json.toString()).apply()
    }

    /**
     * Deletes the audio file and index records of a completed download. Returns the removed
     * index key, or null when nothing was deleted (missing entry or file could not be removed).
     */
    suspend fun deleteDownload(song: Song): String? =
        withContext(Dispatchers.IO) {
            val key = resolveDownloadKey(song) ?: return@withContext null
            val value = index.getString(key, null) ?: return@withContext null
            if (!deleteMedia(Uri.parse(value))) return@withContext null
            if (!index.edit().remove(key).commit()) return@withContext null
            metaIndex.edit().remove(key).apply()
            key
        }

    private fun resolveDownloadKey(song: Song): String? {
        if (song.platform != MusicPlatform.Local) {
            val key = song.platformKey
            if (index.contains(key)) return key
        }
        val sourceUri = song.sourceId
        if (sourceUri.isNotBlank()) {
            return index.all.entries
                .firstOrNull { (_, value) -> value == sourceUri }
                ?.key
        }
        return null
    }

    private fun deleteMedia(uri: Uri): Boolean =
        try {
            when (uri.scheme) {
                ContentResolver.SCHEME_CONTENT -> {
                    resolver.delete(uri, null, null) > 0 || !isReadable(uri)
                }

                ContentResolver.SCHEME_FILE -> {
                    val file = uri.path?.let(::File)
                    file == null || !file.exists() || file.delete()
                }

                else -> {
                    false
                }
            }
        } catch (_: SecurityException) {
            !isReadable(uri)
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: IOException) {
            false
        }

    private fun parseDownloadKey(key: String): Pair<MusicPlatform, String>? {
        val platform = MusicPlatform.fromId(key.substringBefore(':', missingDelimiterValue = "")) ?: return null
        if (platform == MusicPlatform.Local) return null
        val sourceId = key.substringAfter(':', missingDelimiterValue = "").trim()
        return if (sourceId.isBlank()) null else platform to sourceId
    }

    private fun readDownloadMeta(key: String): Song? {
        val raw = metaIndex.getString(key, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val platform =
                MusicPlatform
                    .fromId(json.optString("platform"))
                    ?.takeIf { it != MusicPlatform.Local }
                    ?: return@runCatching null
            val sourceId =
                json
                    .optString("sourceId")
                    .ifBlank { parseDownloadKey(key)?.second.orEmpty() }
                    .trim()
            if (sourceId.isBlank()) return@runCatching null
            Song(
                id = sourceId.toLongOrNull() ?: syntheticSongId(platform, sourceId),
                name = json.optString("name"),
                artist = json.optString("artist"),
                album = json.optString("album"),
                albumId = json.optLong("albumId", 0L),
                durationMs = json.optLong("durationMs", 0L),
                coverUrl = json.optString("coverUrl").takeIf { it.isNotBlank() },
                bitrateKbps = json.optInt("bitrateKbps", 320),
                platform = platform,
                sourceId = sourceId,
                downloaded = true,
                platformExtra = json.optString("platformExtra"),
                albumSourceId = json.optString("albumSourceId"),
                artistSourceId = json.optString("artistSourceId"),
                artistId = json.optLong("artistId", 0L),
            )
        }.getOrNull()
    }

    /**
     * Builds a downloaded song that keeps its original remote platform when the index key or
     * metadata allows it, so the UI can show the online cover and fetch online lyrics. Older
     * entries without metadata still resolve platform/sourceId from the index key.
     */
    private fun downloadedSong(
        key: String,
        uri: Uri,
    ): Song {
        val local = downloadedSong(uri)
        val meta = readDownloadMeta(key)
        if (meta != null) {
            return meta.copy(
                name = meta.name.ifBlank { local.name },
                artist = meta.artist.ifBlank { local.artist },
                durationMs = if (meta.durationMs > 0L) meta.durationMs else local.durationMs,
                sizeBytes = local.sizeBytes,
                downloaded = true,
            )
        }
        val parsed = parseDownloadKey(key) ?: return local
        return local.copy(
            id = parsed.second.toLongOrNull() ?: syntheticSongId(parsed.first, parsed.second),
            platform = parsed.first,
            sourceId = parsed.second,
            downloaded = true,
        )
    }

    private fun downloadedSong(uri: Uri): Song {
        val value = uri.toString()
        val file = uri.path?.takeIf { uri.scheme == ContentResolver.SCHEME_FILE }?.let(::File)
        val size = file?.length() ?: 0L
        val displayName = uri.lastPathSegment.orEmpty().let { if (file != null) file.name else it }
        val fallback =
            Song(
                id = syntheticSongId(MusicPlatform.Local, value),
                name = downloadTitle(displayName),
                artist = "未知艺人",
                durationMs = 0L,
                genre = "",
                bitrateKbps = 0,
                sizeBytes = size,
                platform = MusicPlatform.Local,
                sourceId = value,
                downloaded = true,
            )
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            val info =
                try {
                    resolver
                        .query(
                            uri,
                            arrayOf("title", "_display_name", "artist", "album", "duration", "_size"),
                            null,
                            null,
                            null,
                        )?.use { cursor ->
                            if (!cursor.moveToFirst()) {
                                null
                            } else {
                                fallback.copy(
                                    name =
                                        cursor.text("title")?.let(::withoutDownloadSuffix)
                                            ?: downloadTitle(cursor.text("_display_name") ?: displayName),
                                    artist = cursor.text("artist") ?: fallback.artist,
                                    album = cursor.text("album").orEmpty(),
                                    durationMs = cursor.number("duration").coerceAtLeast(0L),
                                    sizeBytes = cursor.number("_size").coerceAtLeast(0L),
                                )
                            }
                        }
                } catch (_: RuntimeException) {
                    null
                }
            if (info != null) return info
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(app, uri)

            fun field(key: Int) = retriever.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
            fallback.copy(
                name = field(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: fallback.name,
                artist = field(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: fallback.artist,
                album = field(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty(),
                durationMs = field(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
            )
        } catch (_: Exception) {
            fallback
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun downloadTitle(displayName: String): String = withoutDownloadSuffix(displayName.substringBeforeLast('.'))

    private fun withoutDownloadSuffix(name: String): String = downloadSuffix.replace(name, "").trim().ifBlank { "未知曲目" }

    /** 当前应用持有的只读持久授权树 URI；每次实时读取系统状态，不做缓存。 */
    private fun persistedReadTreeUris(): List<String> =
        runCatching {
            resolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
        }.getOrDefault(emptyList())

    /**
     * 本地可播放 URI 判定：`content://` 只接受 MediaStore 与当前持久授权文档树下的 SAF 文档，
     * 任意其它 `content://` 一律拒绝；旧版下载记录的 `file://` 仍按索引放行。
     */
    fun canPlayLocal(value: String): Boolean =
        LocalPlaybackPolicy.canPlay(
            value = value,
            mediaStoreAuthority = MediaStore.AUTHORITY,
            persistedReadTrees = persistedReadTreeUris(),
            isIndexedDownload = { index.all.containsValue(it) },
        )

    /**
     * Checks stored audio before returning it. Call on a background dispatcher.
     *
     * 本地歌曲除 URI 归属校验外，还会确认当前仍可打开读取（授权撤销、SD 卡拔出或文件被移除时返回 null）。
     */
    fun uriFor(song: Song): String? =
        when {
            song.platform == MusicPlatform.Local -> {
                song.sourceId.takeIf { it.isNotBlank() && canPlayLocal(it) && isReadable(Uri.parse(it)) }
            }

            else -> {
                indexedUri(song.platformKey)
            }
        }

    /** Checks stored audio before marking it as downloaded. Call on a background dispatcher. */
    fun downloadedKeys(): Set<String> = index.all.keys.filterTo(mutableSetOf()) { indexedUri(it) != null }

    suspend fun download(
        song: Song,
        url: String,
    ): String =
        withContext(Dispatchers.IO) {
            downloadLock.withLock {
                uriFor(song)?.let { return@withLock it }
                if (song.platform == MusicPlatform.Local) throw IOException("本地歌曲不可下载")
                if (Build.VERSION.SDK_INT < 29 && app.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    throw SecurityException("下载需要存储写入权限")
                }

                val connection = openAudioConnection(url)
                // 封面读取失败或超时不能阻塞音频下载；只有 MP3 / FLAC 支持写内嵌封面。
                val cover =
                    runCatching {
                        withTimeoutOrNull(8_000L) { coverBytes(song) }
                    }.getOrNull()?.takeIf { it.isNotEmpty() }
                try {
                    val declaredLength = connection.getHeaderField("Content-Length")?.trim()?.toLongOrNull() ?: -1L
                    if (declaredLength == 0L) throw IOException("音源返回空文件")
                    connection.inputStream.buffered().use { input ->
                        val format = audioFormat(input, connection)
                        val suffix = syntheticSongId(song.platform, song.sourceId.ifBlank { song.id.toString() }).toString(16)
                        val label = listOf(song.name, song.artist).filter(String::isNotBlank).joinToString(" - ")
                        val stem =
                            label
                                .replace(unsafeFileChars, "_")
                                .trim(' ', '.')
                                .take(56)
                                .ifBlank { "Explayer" }
                        val name = "$stem [$suffix].${format.extension}"
                        val result =
                            if (cover != null && ArtworkTagWriter.supports(format.extension)) {
                                // 先下载到私有暂存文件并写入封面标签，再流式发布到 MediaStore / 公共目录；
                                // 标签重写失败也不会把半成品暴露给系统媒体库。
                                val stage = File.createTempFile(".explayer-art-", ".part", app.cacheDir)
                                try {
                                    FileOutputStream(stage).use { output ->
                                        copyComplete(input, output, declaredLength)
                                    }
                                    if (!ArtworkTagWriter.embed(stage, format.extension, cover)) {
                                        throw IOException("写入歌曲封面失败")
                                    }
                                    validateAudio(Uri.fromFile(stage))
                                    stage.inputStream().use { stagedInput ->
                                        if (Build.VERSION.SDK_INT >= 29) {
                                            writeMediaStore(song.platformKey, name, format.mime, stagedInput, stage.length())
                                        } else {
                                            writeLegacy(song.platformKey, name, format.mime, stagedInput, stage.length())
                                        }
                                    }
                                } finally {
                                    stage.delete()
                                }
                            } else if (Build.VERSION.SDK_INT >= 29) {
                                writeMediaStore(song.platformKey, name, format.mime, input, declaredLength)
                            } else {
                                writeLegacy(song.platformKey, name, format.mime, input, declaredLength)
                            }
                        rememberDownloadMeta(song)
                        result
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }

    /**
     * 为 Explayer 目录里早先下载、文件内没有封面标签的歌曲补齐封面：
     * 每轮最多处理 [MAX_ARTWORK_BACKFILL_PER_RUN] 首，成功后触发 MediaScanner 刷新媒体库。
     */
    suspend fun backfillEmbeddedArtwork(knownSongs: List<Song> = emptyList()) =
        withContext(Dispatchers.IO) {
            val targetVersion = 1
            if (artworkBackfillPrefs.getInt("version", 0) >= targetVersion) return@withContext
            val knownByKey = knownSongs.filter { it.platform != MusicPlatform.Local }.associateBy { it.platformKey }
            var budget = MAX_ARTWORK_BACKFILL_PER_RUN
            for ((key, entry) in index.all) {
                if (budget <= 0) break
                currentCoroutineContext().ensureActive()
                val value = entry as? String ?: continue
                val uri = runCatching { Uri.parse(value) }.getOrNull() ?: continue
                if (!isReadable(uri)) continue
                val song = readDownloadMeta(key) ?: knownByKey[key] ?: continue
                if (song.coverUrl.isNullOrBlank()) continue
                val extension = downloadExtension(uri) ?: continue
                if (!ArtworkTagWriter.supports(extension)) continue
                if (runCatching { hasEmbeddedPicture(uri) }.getOrDefault(true)) continue
                budget--
                val cover =
                    runCatching { withTimeoutOrNull(8_000L) { coverBytes(song) } }
                        .getOrNull()
                        ?.takeIf { it.isNotEmpty() }
                        ?: continue
                runCatching { rewriteEmbeddedArtwork(uri, extension, cover) }
            }
            artworkBackfillPrefs.edit().putInt("version", targetVersion).apply()
        }

    private fun hasEmbeddedPicture(uri: Uri): Boolean {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(app, uri)
            retriever.embeddedPicture != null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun downloadExtension(uri: Uri): String? {
        val name =
            if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
                runCatching {
                    resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
                }.getOrNull()
            } else {
                uri.lastPathSegment
            } ?: return null
        return name.substringAfterLast('.', "").lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }
    }

    private fun rewriteEmbeddedArtwork(
        uri: Uri,
        extension: String,
        cover: ByteArray,
    ): Boolean {
        val directPath = downloadFilePath(uri)
        val directFile = directPath?.let(::File)?.takeIf { it.isFile && it.canWrite() }
        if (directFile != null && ArtworkTagWriter.embed(directFile, extension, cover)) {
            MediaScannerConnection.scanFile(app, arrayOf(directFile.absolutePath), null, null)
            return true
        }
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
        // 公共目录不支持直接文件写入时退回到 MediaStore 读写流（仅处理 App 自己创建的下载文件）。
        val temp = File.createTempFile(".explayer-artfix-", ".part", app.cacheDir)
        try {
            val input = resolver.openInputStream(uri) ?: return false
            input.use { source -> temp.outputStream().use { source.copyTo(it, 64 * 1024) } }
            if (!ArtworkTagWriter.embed(temp, extension, cover)) return false
            val output = resolver.openOutputStream(uri, "w") ?: return false
            output.use { target -> temp.inputStream().use { it.copyTo(target, 64 * 1024) } }
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.DATE_MODIFIED, System.currentTimeMillis() / 1000L) },
                null,
                null,
            )
            if (directPath != null) MediaScannerConnection.scanFile(app, arrayOf(directPath), null, null)
            return true
        } finally {
            temp.delete()
        }
    }

    private fun downloadFilePath(uri: Uri): String? {
        if (uri.scheme == ContentResolver.SCHEME_FILE) return uri.path
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
        return runCatching {
            resolver.query(uri, arrayOf("_data"), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun indexedUri(key: String): String? = index.getString(key, null)?.takeIf { isReadable(Uri.parse(it)) }

    /** 仅在 MediaStore 缺少时长时补探；读取失败代表损坏文件，返回 null 由扫描过滤。 */
    private fun probeDuration(uri: Uri): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(app, uri)
            retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.trim()
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun isReadable(uri: Uri): Boolean =
        try {
            when (uri.scheme) {
                ContentResolver.SCHEME_CONTENT -> resolver.openAssetFileDescriptor(uri, "r")?.use { it.length != 0L } == true
                ContentResolver.SCHEME_FILE -> uri.path?.let { File(it).run { isFile && canRead() && length() > 0L } } == true
                else -> false
            }
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        }

    @android.annotation.TargetApi(29)
    private suspend fun writeMediaStore(
        key: String,
        name: String,
        mime: String,
        input: InputStream,
        declaredLength: Long,
    ): String {
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Explayer/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val uri =
            resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IOException("无法创建音乐文件")
        var saved = false
        try {
            val output = resolver.openOutputStream(uri, "w") ?: throw IOException("无法写入音乐文件")
            output.buffered().use { copyComplete(input, it, declaredLength) }
            validateAudio(uri)
            currentCoroutineContext().ensureActive()
            val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            if (resolver.update(uri, ready, null, null) != 1) throw IOException("无法发布音乐文件")
            val result = persist(key, uri)
            saved = true
            return result
        } finally {
            if (!saved) runCatching { resolver.delete(uri, null, null) }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun writeLegacy(
        key: String,
        name: String,
        mime: String,
        input: InputStream,
        declaredLength: Long,
    ): String {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Explayer")
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw IOException("无法创建音乐目录")
        // Hidden staging file on the same volume keeps a partial transfer out of MediaStore.
        val stage = File.createTempFile(".asmusic-", ".part", dir)
        var published: File? = null
        var saved = false
        try {
            FileOutputStream(stage).use { output ->
                copyComplete(input, output, declaredLength)
                output.fd.sync()
            }
            validateAudio(Uri.fromFile(stage))
            currentCoroutineContext().ensureActive()
            val stem = name.substringBeforeLast('.')
            val extension = name.substringAfterLast('.')
            val target =
                generateSequence(0) { it + 1 }
                    .map { n ->
                        File(dir, if (n == 0) name else "$stem ($n).$extension")
                    }.first { !it.exists() }
            if (!stage.renameTo(target)) throw IOException("无法发布音乐文件")
            published = target
            val result = persist(key, Uri.fromFile(target))
            saved = true
            // Playback can use the file URI immediately while MediaStore indexes it.
            runCatching { MediaScannerConnection.scanFile(app, arrayOf(target.absolutePath), arrayOf(mime), null) }
            return result
        } finally {
            stage.delete()
            if (!saved) published?.delete()
        }
    }

    private fun persist(
        key: String,
        uri: Uri,
    ): String =
        uri.toString().also { value ->
            if (!index.edit().putString(key, value).commit()) {
                index.edit().remove(key).apply()
                throw IOException("无法保存下载记录")
            }
        }

    private suspend fun copyComplete(
        input: InputStream,
        output: OutputStream,
        declaredLength: Long,
    ) {
        val buffer = ByteArray(64 * 1024)
        var received = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            received += count
            if (declaredLength >= 0 && received > declaredLength) throw IOException("下载大小与音源声明不符")
            output.write(buffer, 0, count)
        }
        if (received == 0L || (declaredLength >= 0 && received != declaredLength)) {
            throw IOException("下载文件为空或传输不完整")
        }
        output.flush()
    }

    private fun validateAudio(uri: Uri) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(app, uri, null)
            val audioTracks =
                (0 until extractor.trackCount).filter { track ->
                    extractor.getTrackFormat(track).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                }
            if (audioTracks.isEmpty()) throw IOException("音源未包含可播放的音频")
            extractor.selectTrack(audioTracks.first())
            if (extractor.sampleTime < 0L) throw IOException("音源未包含可播放的音频数据")
        } finally {
            extractor.release()
        }
    }

    private fun openAudioConnection(rawUrl: String): HttpURLConnection {
        var url = URL(rawUrl)
        repeat(6) {
            if (url.protocol != "http" && url.protocol != "https") throw IOException("仅支持 HTTP 音频下载")
            val connection = url.openConnection() as HttpURLConnection
            var keep = false
            try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 25_000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept-Encoding", "identity")
                when (val status = connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        val encoding = connection.getHeaderField("Content-Encoding")
                        if (connection.getHeaderField("Content-Range") != null ||
                            (!encoding.isNullOrBlank() && !encoding.equals("identity", ignoreCase = true))
                        ) {
                            throw IOException("音源返回了不完整或不支持编码的文件")
                        }
                        keep = true
                        return connection
                    }

                    301, 302, 303, 307, 308 -> {
                        val location = connection.getHeaderField("Location") ?: throw IOException("音源重定向地址无效")
                        url = URL(url, location)
                    }

                    else -> {
                        throw IOException("音源下载失败（HTTP $status）")
                    }
                }
            } finally {
                if (!keep) connection.disconnect()
            }
        }
        throw IOException("音源重定向次数过多")
    }

    private data class AudioFormat(
        val extension: String,
        val mime: String,
    )

    private fun audioFormat(
        input: InputStream,
        connection: HttpURLConnection,
    ): AudioFormat {
        val contentType =
            connection.contentType
                .orEmpty()
                .substringBefore(';')
                .trim()
                .lowercase(Locale.ROOT)
        if (contentType.startsWith("text/") || "mpegurl" in contentType || contentType == "application/json") {
            throw IOException("音源未返回音频文件")
        }
        val header = ByteArray(12)
        input.mark(header.size + 1)
        var length = 0
        while (length < header.size) {
            val count = input.read(header, length, header.size - length)
            if (count <= 0) break
            length += count
        }
        input.reset()

        fun has(
            offset: Int,
            marker: String,
        ): Boolean =
            length >= offset + marker.length &&
                marker.indices.all { i -> header[offset + i].toInt() == marker[i].code }
        val extension =
            when {
                has(0, "fLaC") -> "flac"
                has(0, "OggS") -> "ogg"
                has(0, "RIFF") && has(8, "WAVE") -> "wav"
                has(4, "ftyp") -> "m4a"
                has(0, "ID3") && contentType !in setOf("audio/aac", "audio/aacp") -> "mp3"
                else -> null
            }
        val pathExtension =
            connection.url.path
                .substringAfterLast('.', "")
                .lowercase(Locale.ROOT)
        return extension?.let(formats::get)
            ?: formats[contentType.substringAfter('/')]
            ?: formats[pathExtension]
            ?: AudioFormat("mp3", "audio/mpeg") // MediaExtractor validates the actual audio before publication.
    }

    private fun Cursor.text(column: String): String? =
        getString(getColumnIndexOrThrow(column))
            ?.trim()
            ?.takeUnless { it.isBlank() || it == MediaStore.UNKNOWN_STRING }

    private fun Cursor.number(column: String): Long = getLong(getColumnIndexOrThrow(column))

    companion object {
        private const val MAX_ARTWORK_BACKFILL_PER_RUN = 24
        private val downloadLock = Mutex()
        private val downloadSuffix = Regex(""" \[-?[a-f0-9]+\](?: \(\d+\))?$""")
        private val unsafeFileChars = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
        private val formats =
            mapOf(
                "mp3" to AudioFormat("mp3", "audio/mpeg"),
                "mpeg" to AudioFormat("mp3", "audio/mpeg"),
                "flac" to AudioFormat("flac", "audio/flac"),
                "x-flac" to AudioFormat("flac", "audio/flac"),
                "ogg" to AudioFormat("ogg", "audio/ogg"),
                "opus" to AudioFormat("opus", "audio/ogg"),
                "wav" to AudioFormat("wav", "audio/wav"),
                "x-wav" to AudioFormat("wav", "audio/wav"),
                "aac" to AudioFormat("aac", "audio/aac"),
                "mp4" to AudioFormat("m4a", "audio/mp4"),
                "m4a" to AudioFormat("m4a", "audio/mp4"),
                "x-m4a" to AudioFormat("m4a", "audio/mp4"),
                "amr" to AudioFormat("amr", "audio/amr"),
                "webm" to AudioFormat("webm", "audio/webm"),
            )
    }
}
