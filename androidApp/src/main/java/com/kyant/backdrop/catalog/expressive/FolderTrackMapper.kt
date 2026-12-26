package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.FolderAudioEntry
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import com.kyant.backdrop.catalog.tags.LocalTagData
import com.kyant.backdrop.catalog.tags.localFileFingerprint

/** 从音频文件读到的标签；读取失败时返回 null，由 [FolderTrackMapper] 回退文件名推断。 */
internal data class FolderTrackTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0L,
    val bitrateKbps: Int = 0,
    val trackNumber: Int? = null,
    val albumArtist: String? = null,
    val trackTotal: Int = 0,
    val discNumber: Int = 0,
    val discTotal: Int = 0,
    val year: Int = 0,
    val genre: String? = null,
    val composer: String? = null,
    val lyricist: String? = null,
    val comment: String? = null,
    val isrc: String? = null,
    val bpm: Int = 0,
    val hasEmbeddedArtwork: Boolean = false,
    val hasEmbeddedLyrics: Boolean = false,
    val fromEmbeddedTag: Boolean = false,
) {
    companion object {
        fun fromLocalTag(data: LocalTagData): FolderTrackTags =
            FolderTrackTags(
                title = data.title,
                artist = data.artist,
                album = data.album,
                durationMs = data.durationMs,
                bitrateKbps = data.bitrateKbps,
                trackNumber = data.trackNumber.takeIf { it > 0 },
                albumArtist = data.albumArtist,
                trackTotal = data.trackTotal,
                discNumber = data.discNumber,
                discTotal = data.discTotal,
                year = data.year,
                genre = data.genre,
                composer = data.composer,
                lyricist = data.lyricist,
                comment = data.comment,
                isrc = data.isrc,
                bpm = data.bpm,
                hasEmbeddedArtwork = data.hasArtwork,
                hasEmbeddedLyrics = data.hasLyrics,
                fromEmbeddedTag = true,
            )
    }
}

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
            genre = clean(tags?.genre).orEmpty(),
            bitrateKbps = tags?.bitrateKbps?.coerceAtLeast(0) ?: 0,
            sizeBytes = entry.sizeBytes.coerceAtLeast(0L),
            platform = MusicPlatform.Local,
            sourceId = entry.documentUri,
            albumArtist = clean(tags?.albumArtist).orEmpty(),
            trackTotal = tags?.trackTotal?.coerceAtLeast(0) ?: 0,
            discNo = tags?.discNumber?.coerceAtLeast(0) ?: 0,
            discTotal = tags?.discTotal?.coerceAtLeast(0) ?: 0,
            year = tags?.year?.coerceAtLeast(0) ?: 0,
            composer = clean(tags?.composer).orEmpty(),
            lyricist = clean(tags?.lyricist).orEmpty(),
            localComment = clean(tags?.comment).orEmpty(),
            isrc = clean(tags?.isrc).orEmpty(),
            bpm = tags?.bpm?.coerceAtLeast(0) ?: 0,
            localFileModifiedMs = entry.lastModified.coerceAtLeast(0L),
            localTagSource =
                when {
                    tags?.fromEmbeddedTag == true -> "embedded"
                    entry.parsedArtist != null || entry.trackNumber != null -> "filename"
                    else -> "filename"
                },
            hasEmbeddedArtwork = tags?.hasEmbeddedArtwork == true,
            hasEmbeddedLyrics = tags?.hasEmbeddedLyrics == true,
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

internal fun Song.localTagFingerprint(): String = localFileFingerprint(sizeBytes, localFileModifiedMs)
