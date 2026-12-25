package com.kyant.backdrop.catalog.expressive

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri

/** 通过 [MediaMetadataRetriever] 读取 SAF 文档 URI 的标题、歌手、专辑、时长、码率与曲目号。 */
internal class AndroidFolderTagReader(
    context: Context,
) : FolderTagReader {
    private val app = context.applicationContext

    override fun read(documentUri: String): FolderTrackTags? {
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
