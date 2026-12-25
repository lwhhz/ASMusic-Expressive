package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.FolderAudioEntry
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId

/** 从音频文件读到的标签；读取失败时返回 null，由 [FolderTrackMapper] 回退文件名推断。 */
internal data class FolderTrackTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0L,
    val bitrateKbps: Int = 0,
    val trackNumber: Int? = null,
)

internal fun interface FolderTagReader {
    /** 读取文档 URI 对应音频的标签；失败返回 null 或抛异常，由调用方计入失败并继续。 */
    fun read(documentUri: String): FolderTrackTags?
}

/** 把扫描条目与可选标签合成为本地歌曲：身份固定 `platform = Local`、`sourceId = 文档 URI`。 */
internal object FolderTrackMapper {
    const val UNKNOWN_ARTIST = "未知艺人"
    private const val UNKNOWN_TITLE = "未知曲目"
    private const val DEFAULT_TRACK_NO = 1

    fun toSong(
        entry: FolderAudioEntry,
        tags: FolderTrackTags?,
    ): Song {
        val title = clean(tags?.title) ?: entry.parsedTitle.trim().ifBlank { UNKNOWN_TITLE }
        val artist = clean(tags?.artist) ?: clean(entry.parsedArtist) ?: UNKNOWN_ARTIST
        val album = clean(tags?.album).orEmpty()
        return Song(
            id = syntheticSongId(MusicPlatform.Local, entry.documentUri),
            name = title,
            artist = artist,
            album = album,
            durationMs = tags?.durationMs?.coerceAtLeast(0L) ?: 0L,
            trackNo = tags?.trackNumber ?: entry.trackNumber ?: DEFAULT_TRACK_NO,
            genre = "",
            bitrateKbps = tags?.bitrateKbps?.coerceAtLeast(0) ?: 0,
            sizeBytes = entry.sizeBytes.coerceAtLeast(0L),
            platform = MusicPlatform.Local,
            sourceId = entry.documentUri,
        )
    }

    /** 解析标签里的曲目号文本，如 `3/12`、`03`；无效或非正数返回 null。 */
    fun parseTrackNumber(raw: String?): Int? {
        val trimmed = raw?.trim()
        val beforeSlash = trimmed?.substringBefore('/')
        val head = beforeSlash?.trim().orEmpty()
        if (head.isEmpty() || head.any { !it.isDigit() }) return null
        return head.toIntOrNull()?.takeIf { it > 0 }
    }

    private fun clean(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() }
}
