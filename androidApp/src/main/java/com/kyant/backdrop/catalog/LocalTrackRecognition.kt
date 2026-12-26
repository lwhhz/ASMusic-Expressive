package com.kyant.backdrop.catalog

import com.asmusic.expressive.ui.folder.TrackFileNameParser
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import com.kyant.backdrop.catalog.tags.LocalTagData
import java.util.Locale

/**
 * 从 MediaStore 游标读出的一行本地音频。
 *
 * [uri] 是最终用于播放与标识歌曲的 content URI；[relativePath] / [dataPath] 只用于判断
 * 非音乐标记的音频是否值得纳入本地曲库以及是否属于系统提示音目录。
 */
internal data class LocalMediaRow(
    val uri: String,
    val displayName: String,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumId: Long = 0L,
    val durationMs: Long = 0L,
    val trackNo: Int? = null,
    val genre: String? = null,
    val bitrateKbps: Int = 0,
    val sizeBytes: Long = 0L,
    val isMusic: Boolean = true,
    val mimeType: String? = null,
    val relativePath: String? = null,
    val dataPath: String? = null,
    val downloaded: Boolean = false,
    /** 所在存储卷与相对目录（只到文件夹，不含文件名）；旧调用方不用填写。 */
    val volumeId: String = "",
    val volumeLabel: String = "",
    val folder: String = "",
    /** MediaStore `date_modified`（毫秒）或 SAF 文档修改时间，用于标签/封面指纹。 */
    val modifiedMs: Long = 0L,
)

/**
 * 把一行 MediaStore 音频解析成可用的本地歌曲。以下情况返回 null：
 * - 文件已不存在或当前无法打开（例如外部删除后 MediaStore 仍残留旧行）；
 * - 非音乐标记且不符合兜底收录规则（系统提示音 / 录音等）；
 * - 无法读出时长（损坏文件，或补探时长仍失败）。
 *
 * 元数据优先使用 MediaStore 标签；标签缺失，或标题只是由文件名回退而来时，
 * 复用文件夹歌单的 [TrackFileNameParser]，从「歌手 - 歌名」等文件名中补全歌名、
 * 歌手与曲目号，避免本地歌曲一律显示「未知艺人」。
 */
internal fun resolveLocalTrack(
    row: LocalMediaRow,
    tags: LocalTagData? = null,
    isReadable: (String) -> Boolean,
    probeDurationMs: (String) -> Long?,
): Song? {
    val normalizedPath = normalizeLocalPath(row.relativePath ?: row.dataPath.orEmpty())
    if (!row.isMusic && !isFallbackPathCandidate(row, normalizedPath)) return null
    if (!isReadable(row.uri)) return null
    val durationMs =
        row.durationMs.takeIf { it > 0L }
            ?: tags?.durationMs?.takeIf { it > 0L }
            ?: probeDurationMs(row.uri)?.takeIf { it > 0L }
            ?: return null
    if (!row.isMusic && !isFallbackCandidate(row, normalizedPath, durationMs)) return null

    val parsed = TrackFileNameParser.parse(row.displayName)
    val fileStem = row.displayName.substringBeforeLast('.', row.displayName).trim()
    val rawTitle = row.title?.trim()?.takeIf { it.isNotEmpty() }
    val rawArtist = row.artist?.trim()?.takeIf { it.isNotEmpty() }
    val titleFromFileName =
        rawTitle == null ||
            rawTitle.equals(fileStem, ignoreCase = true) ||
            rawTitle.equals(row.displayName.trim(), ignoreCase = true)
    val embeddedTitle = tags?.title?.trim()?.takeIf { it.isNotEmpty() }
    val name =
        (embeddedTitle ?: if (titleFromFileName) parsed.title else rawTitle)
            .trim()
            .ifBlank { parsed.title }
            .ifBlank { "未知曲目" }
    val source =
        when {
            embeddedTitle != null || !tags?.artist.isNullOrBlank() -> LOCAL_TAG_SOURCE_EMBEDDED
            rawArtist != null || (rawTitle != null && !titleFromFileName) -> LOCAL_TAG_SOURCE_MEDIASTORE
            else -> LOCAL_TAG_SOURCE_FILENAME
        }
    val artist =
        tags?.artist?.trim()?.takeIf { it.isNotEmpty() }
            ?: rawArtist
            ?: parsed.artist?.trim()?.takeIf { it.isNotEmpty() }
            ?: "未知艺人"
    val trackNo =
        tags?.trackNumber?.takeIf { it > 0 }
            ?: row.trackNo?.takeIf { it > 0 }
            ?: parsed.trackNumber
            ?: 1
    val modifiedMs = row.modifiedMs.coerceAtLeast(0L)

    return Song(
        id = syntheticSongId(MusicPlatform.Local, row.uri),
        name = name,
        artist = artist,
        album = tags?.album?.trim()?.takeIf { it.isNotEmpty() } ?: row.album?.trim().orEmpty(),
        albumId = row.albumId.coerceAtLeast(0L),
        durationMs = durationMs,
        trackNo = trackNo,
        genre = tags?.genre?.trim()?.takeIf { it.isNotEmpty() } ?: row.genre?.trim().orEmpty(),
        bitrateKbps = tags?.bitrateKbps?.takeIf { it > 0 } ?: row.bitrateKbps.coerceAtLeast(0),
        sizeBytes = row.sizeBytes.coerceAtLeast(0L),
        platform = MusicPlatform.Local,
        sourceId = row.uri,
        downloaded = row.downloaded,
        localVolumeId = row.volumeId,
        localVolumeLabel = row.volumeLabel,
        localFolder = row.folder,
        albumArtist = tags?.albumArtist?.trim().orEmpty(),
        trackTotal = tags?.trackTotal?.coerceAtLeast(0) ?: 0,
        discNo = tags?.discNumber?.coerceAtLeast(0) ?: 0,
        discTotal = tags?.discTotal?.coerceAtLeast(0) ?: 0,
        year = tags?.year?.coerceAtLeast(0) ?: 0,
        composer = tags?.composer?.trim().orEmpty(),
        lyricist = tags?.lyricist?.trim().orEmpty(),
        localComment = tags?.comment?.trim().orEmpty(),
        isrc = tags?.isrc?.trim().orEmpty(),
        bpm = tags?.bpm?.coerceAtLeast(0) ?: 0,
        localFileModifiedMs = modifiedMs,
        localTagSource = source,
        hasEmbeddedArtwork = tags?.hasArtwork == true,
        hasEmbeddedLyrics = tags?.hasLyrics == true,
    )
}

internal const val LOCAL_TAG_SOURCE_EMBEDDED = "embedded"
internal const val LOCAL_TAG_SOURCE_MEDIASTORE = "mediastore"
internal const val LOCAL_TAG_SOURCE_FILENAME = "filename"

private val systemSoundDirs =
    listOf("ringtones/", "notifications/", "alarms/", "podcasts/", "audiobooks/", "recordings/", "android/")

private val fallbackMusicDirs = listOf("music/", "download/")

private val supportedAudioExtensions =
    setOf(
        "mp3",
        "flac",
        "m4a",
        "mp4",
        "aac",
        "ogg",
        "oga",
        "opus",
        "wav",
        "wave",
        "amr",
        "awb",
        "wma",
        "aif",
        "aiff",
        "webm",
        "mka",
    )

private fun normalizeLocalPath(raw: String): String {
    val path = raw.replace('\\', '/').trim().lowercase(Locale.ROOT)
    if (path.isEmpty()) return ""
    // 旧版 _data 路径形如 /storage/emulated/0/Music/...，归一化成相对存储根目录的路径。
    val primary = path.indexOf("/0/")
    return if (primary >= 0) path.substring(primary + 3).trimStart('/') else path.trimStart('/')
}

/** 目录展示路径保留原始大小写与 Unicode，只统一分隔符并去掉空段/`.` 段。 */
internal fun normalizeLocalFolder(raw: String?): String =
    raw
        .orEmpty()
        .replace('\\', '/')
        .split('/')
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && it != "." }
        .joinToString("/")

/** 旧系统没有 RELATIVE_PATH，从绝对文件路径推导相对存储根的目录（不含文件名）。 */
internal fun localFolderFromDataPath(dataPath: String?): String {
    val normalized = dataPath.orEmpty().replace('\\', '/').trim()
    if (normalized.isEmpty()) return ""
    val directory = normalized.substringBeforeLast('/', "")
    if (directory.isEmpty()) return ""
    val withoutRoot =
        when {
            directory.startsWith("/storage/emulated/") -> {
                val parts = directory.split('/').filter { it.isNotEmpty() }
                if (parts.size > 3) parts.drop(3).joinToString("/") else ""
            }

            directory.startsWith("/storage/") -> {
                val parts = directory.split('/').filter { it.isNotEmpty() }
                if (parts.size > 2) parts.drop(2).joinToString("/") else ""
            }

            directory.startsWith("/sdcard/") -> {
                directory.removePrefix("/sdcard/")
            }

            directory.startsWith("/mnt/sdcard/") -> {
                directory.removePrefix("/mnt/sdcard/")
            }

            else -> {
                directory
            }
        }
    return normalizeLocalFolder(withoutRoot)
}

private fun hasDirectory(
    path: String,
    dir: String,
): Boolean = path == dir.removeSuffix("/") || path.startsWith(dir) || path.contains("/$dir")

private fun isSystemSoundPath(path: String): Boolean = systemSoundDirs.any { hasDirectory(path, it) }

private fun isInFallbackMusicDir(path: String): Boolean = fallbackMusicDirs.any { hasDirectory(path, it) }

private fun isSupportedAudio(row: LocalMediaRow): Boolean {
    val extension = row.displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    if (extension in supportedAudioExtensions) return true
    return row.mimeType
        ?.trim()
        ?.lowercase(Locale.ROOT)
        ?.startsWith("audio/") == true
}

private fun isFallbackPathCandidate(
    row: LocalMediaRow,
    normalizedPath: String,
): Boolean {
    if (isSystemSoundPath(normalizedPath) || !isSupportedAudio(row)) return false
    return isInFallbackMusicDir(normalizedPath) || row.durationMs >= NON_MUSIC_MIN_DURATION_MS
}

private fun isFallbackCandidate(
    row: LocalMediaRow,
    normalizedPath: String,
    durationMs: Long,
): Boolean {
    if (isSystemSoundPath(normalizedPath) || !isSupportedAudio(row)) return false
    return if (isInFallbackMusicDir(normalizedPath)) durationMs > 0L else durationMs >= NON_MUSIC_MIN_DURATION_MS
}

private const val NON_MUSIC_MIN_DURATION_MS = 30_000L
