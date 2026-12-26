package com.kyant.backdrop.catalog.expressive

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import java.io.File

/** 本地文件的大小与修改时间；用于判断外部编辑器返回后文件是否真的变化。 */
internal data class LocalFileFingerprint(
    val sizeBytes: Long,
    val modifiedMs: Long,
)

/** 读取 MediaStore、SAF 文档或 `file://` 文件的当前指纹；读取失败返回 null。 */
internal fun queryLocalFileFingerprint(
    context: Context,
    uriString: String,
): LocalFileFingerprint? {
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
    return when (uri.scheme?.lowercase()) {
        "file" -> {
            val file = runCatching { File(uri.path.orEmpty()) }.getOrNull() ?: return null
            if (!file.exists()) null else LocalFileFingerprint(file.length().coerceAtLeast(0L), file.lastModified().coerceAtLeast(0L))
        }

        "content" -> {
            val isMedia = uriString.startsWith("content://media/")
            val projection =
                if (isMedia) {
                    arrayOf(MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED)
                } else {
                    arrayOf(OpenableColumns.SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                }
            runCatching {
                context.applicationContext.contentResolver
                    .query(uri, projection, null, null, null)
                    ?.use { cursor ->
                        if (!cursor.moveToFirst()) return@use null
                        val sizeIndex = cursor.getColumnIndex(projection[0])
                        val modifiedIndex = cursor.getColumnIndex(projection[1])
                        val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else 0L
                        val rawModified =
                            if (modifiedIndex >= 0 && !cursor.isNull(modifiedIndex)) cursor.getLong(modifiedIndex) else 0L
                        // MediaStore.DATE_MODIFIED 单位为秒；SAF / OpenableColumns 为毫秒。
                        val modifiedMs = if (isMedia) rawModified * 1000L else rawModified
                        LocalFileFingerprint(size.coerceAtLeast(0L), modifiedMs.coerceAtLeast(0L))
                    }
            }.getOrNull()
        }

        else -> {
            null
        }
    }
}

/**
 * 把重新读到的标签应用到文件夹歌单里的旧歌曲：只更新标签字段、文件指纹与封面回退，
 * 保留歌单内身份（id、platform、sourceId、downloaded、本地目录信息）。
 */
internal fun applyRefreshedFolderTags(
    old: Song,
    tags: FolderTrackTags?,
    fingerprint: LocalFileFingerprint,
): Song {
    if (tags == null) {
        return old.copy(
            sizeBytes = fingerprint.sizeBytes,
            localFileModifiedMs = fingerprint.modifiedMs,
        )
    }
    return old.copy(
        name = cleanTag(tags.title) ?: old.name,
        artist = cleanTag(tags.artist) ?: old.artist,
        album = cleanTag(tags.album).orEmpty(),
        durationMs = tags.durationMs.takeIf { it > 0L } ?: old.durationMs,
        bitrateKbps = tags.bitrateKbps.takeIf { it > 0 } ?: old.bitrateKbps,
        trackNo = tags.trackNumber ?: old.trackNo,
        genre = cleanTag(tags.genre).orEmpty(),
        sizeBytes = fingerprint.sizeBytes,
        localFileModifiedMs = fingerprint.modifiedMs,
        albumArtist = cleanTag(tags.albumArtist).orEmpty(),
        trackTotal = tags.trackTotal.coerceAtLeast(0),
        discNo = tags.discNumber.coerceAtLeast(0),
        discTotal = tags.discTotal.coerceAtLeast(0),
        year = tags.year.coerceAtLeast(0),
        composer = cleanTag(tags.composer).orEmpty(),
        lyricist = cleanTag(tags.lyricist).orEmpty(),
        localComment = cleanTag(tags.comment).orEmpty(),
        isrc = cleanTag(tags.isrc).orEmpty(),
        bpm = tags.bpm.coerceAtLeast(0),
        localTagSource = if (tags.fromEmbeddedTag) "embedded" else old.localTagSource.ifBlank { "filename" },
        hasEmbeddedArtwork = tags.hasEmbeddedArtwork,
        hasEmbeddedLyrics = tags.hasEmbeddedLyrics,
        // 新标签带内嵌封面时清掉旧的在线封面回退；没有内嵌封面则保留旧值。
        coverUrl = if (tags.hasEmbeddedArtwork) null else old.coverUrl,
    )
}

/** 在歌单里找到 [uri] 对应歌曲并替换为刷新后的条目；不在歌单或参数无效时返回 null。 */
internal fun refreshFolderSongInPlaylist(
    songs: List<Song>,
    uri: String,
    tags: FolderTrackTags?,
    fingerprint: LocalFileFingerprint,
): List<Song>? {
    val index = songs.indexOfFirst { it.platform == MusicPlatform.Local && it.sourceId == uri }
    if (index < 0) return null
    val updated = applyRefreshedFolderTags(songs[index], tags, fingerprint)
    return songs.toMutableList().apply { set(index, updated) }
}

private fun cleanTag(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() }
