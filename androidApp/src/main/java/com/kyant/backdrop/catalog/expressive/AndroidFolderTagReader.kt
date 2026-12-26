package com.kyant.backdrop.catalog.expressive

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.kyant.backdrop.catalog.tags.LocalTagStore

/**
 * SAF 文档的标签读取：优先使用与本地扫描共用的 TagLib 标签快照，失败或缺少音频属性时
 * 回退 [MediaMetadataRetriever]，最后由 [FolderTrackMapper] 用文件名推断。
 */
internal class AndroidFolderTagReader(
    context: Context,
) : FolderTagReader {
    private val app = context.applicationContext
    private val tagStore = LocalTagStore.get(app)

    override fun read(documentUri: String): FolderTrackTags? {
        val (sizeBytes, modifiedMs) = documentStat(documentUri)
        val embedded = runCatching { tagStore.getOrRead(documentUri, sizeBytes, modifiedMs) }.getOrNull()
        if (embedded != null) {
            val tags = FolderTrackTags.fromLocalTag(embedded)
            if (tags.durationMs > 0L && tags.bitrateKbps > 0) return tags
            val system = readSystem(documentUri)
            return if (system == null) {
                tags
            } else {
                tags.copy(
                    durationMs = tags.durationMs.takeIf { it > 0L } ?: system.durationMs,
                    bitrateKbps = tags.bitrateKbps.takeIf { it > 0 } ?: system.bitrateKbps,
                    trackNumber = tags.trackNumber ?: system.trackNumber,
                )
            }
        }
        return readSystem(documentUri)?.copy(fromEmbeddedTag = false)
    }

    private fun documentStat(documentUri: String): Pair<Long, Long> {
        val uri = Uri.parse(documentUri)
        return try {
            app.contentResolver
                .query(
                    uri,
                    arrayOf(OpenableColumns.SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        val modifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                        val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else 0L
                        val modified = if (modifiedIndex >= 0 && !cursor.isNull(modifiedIndex)) cursor.getLong(modifiedIndex) else 0L
                        size to modified
                    } else {
                        0L to 0L
                    }
                } ?: (0L to 0L)
        } catch (_: Exception) {
            0L to 0L
        }
    }

    private fun readSystem(documentUri: String): FolderTrackTags? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(app, Uri.parse(documentUri))
            val durationMs =
                field(retriever, MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.coerceAtLeast(0L) ?: 0L
            val bitrateKbps =
                field(retriever, MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull()
                    ?.let { (it / 1000L).toInt().coerceAtLeast(0) } ?: 0
            FolderTrackTags(
                title = field(retriever, MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist =
                    field(retriever, MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?: field(retriever, MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                album = field(retriever, MediaMetadataRetriever.METADATA_KEY_ALBUM),
                durationMs = durationMs,
                bitrateKbps = bitrateKbps,
                trackNumber =
                    FolderTrackMapper.parseTrackNumber(
                        field(retriever, MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER),
                    ),
                hasEmbeddedArtwork = runCatching { retriever.embeddedPicture != null }.getOrDefault(false),
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun field(
        retriever: MediaMetadataRetriever,
        key: Int,
    ): String? = retriever.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
}
