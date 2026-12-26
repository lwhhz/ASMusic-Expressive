package com.kyant.backdrop.catalog.expressive

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.asmusic.expressive.ui.folder.FolderAudioEntry
import com.asmusic.expressive.ui.folder.TrackFileNameParser
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song

/**
 * 1.4.7 及更早版本的文件夹歌单曾被在线匹配覆盖歌名/歌手/专辑。升级后首次打开歌单时，
 * 对尚未标记 `localTagSource` 的本地歌曲按文件重新读取标签或文件名，恢复本地元数据；
 * 已恢复的歌曲带 `embedded`/`filename` 标记，不会重复处理。读不到文件时原样保留。
 */
internal fun migrateStoredFolderTags(
    context: Context,
    songs: List<Song>,
    treeUri: String?,
): List<Song> {
    if (songs.none { needsLocalTagMigration(it, treeUri) }) return songs
    val reader = AndroidFolderTagReader(context)
    return songs.map { song ->
        if (!needsLocalTagMigration(song, treeUri)) return@map song
        val displayName = documentDisplayName(song.sourceId).ifBlank { song.name }
        val parsed = TrackFileNameParser.parse(displayName)
        val entry =
            FolderAudioEntry(
                documentUri = song.sourceId,
                displayName = displayName,
                relativePath = "",
                relativeDirectory = "",
                sizeBytes = song.sizeBytes,
                lastModified = song.localFileModifiedMs,
                trackNumber = parsed.trackNumber,
                parsedTitle = parsed.title,
                parsedArtist = parsed.artist,
            )
        val tags = runCatching { reader.read(song.sourceId) }.getOrNull() ?: return@map song
        val rebuilt = FolderTrackMapper.toSong(entry, tags)
        rebuilt.copy(
            id = song.id,
            durationMs = rebuilt.durationMs.takeIf { it > 0L } ?: song.durationMs,
            bitrateKbps = rebuilt.bitrateKbps.takeIf { it > 0 } ?: song.bitrateKbps,
            downloaded = song.downloaded,
            localVolumeId = song.localVolumeId,
            localVolumeLabel = song.localVolumeLabel,
            localFolder = song.localFolder,
            coverUrl = if (rebuilt.hasEmbeddedArtwork) "" else song.coverUrl,
        )
    }
}

private fun needsLocalTagMigration(
    song: Song,
    treeUri: String?,
): Boolean {
    if (song.platform != MusicPlatform.Local) return false
    if (song.localTagSource.isNotBlank()) return false
    if (!song.sourceId.startsWith("content://")) return false
    if (treeUri != null) {
        return com.asmusic.expressive.ui.folder.SafTreeUris
            .isDocumentUnderTree(treeUri, song.sourceId)
    }
    return true
}

private fun documentDisplayName(documentUri: String): String =
    runCatching {
        if (com.asmusic.expressive.ui.folder.SafTreeUris
                .isDocumentUri(documentUri)
        ) {
            Uri.decode(DocumentsContract.getDocumentId(Uri.parse(documentUri)).substringAfterLast('/'))
        } else {
            ""
        }
    }.getOrDefault("")
