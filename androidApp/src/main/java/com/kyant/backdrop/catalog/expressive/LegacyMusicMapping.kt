package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.FolderPlaylistCapabilities
import com.asmusic.expressive.ui.port.ArtistUi
import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.asmusic.expressive.ui.port.ImportedPlaylistCapabilities
import com.asmusic.expressive.ui.port.LyricLineUi
import com.asmusic.expressive.ui.port.LyricWordUi
import com.asmusic.expressive.ui.port.PlayModeUi
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.registry.PlaylistOriginIds
import com.kyant.backdrop.catalog.appstore.music.AlbumBrief
import com.kyant.backdrop.catalog.appstore.music.ArtistBrief
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.PlayMode
import com.kyant.backdrop.catalog.appstore.music.Playlist
import com.kyant.backdrop.catalog.appstore.music.PlaylistKind
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId

/**
 * Pure legacy -> Expressive model mapping. Kept out of [LegacyMusicAdapter] so the rules for
 * stable keys, download/local flags, queue indexing and partial failures can be unit tested
 * on the JVM without constructing the Android bridge or a Context.
 */
internal fun Song.toExpressiveTrack(
    downloadedKeys: Set<String> = emptySet(),
    downloadedOverride: Boolean = false,
): TrackUi {
    val key = platformKey
    return TrackUi(
        key = key,
        title = name,
        artist = artist,
        album = album,
        coverUrl = coverUrl,
        durationMs = durationMs,
        platformId = platform.id,
        platformLabel = platform.label,
        albumId = albumId,
        artistId = artistId,
        isLocal = platform == MusicPlatform.Local,
        downloaded = downloaded || downloadedOverride || downloadedKeys.contains(key),
    )
}

/** Rebuilds a legacy song from a UI track; same-platform IDs round-trip to the same key. */
internal fun TrackUi.toLegacySong(): Song? {
    val platform = MusicPlatform.fromId(platformId) ?: return null
    val prefix = platform.id + ":"
    val sourceId = key.removePrefix(prefix).takeIf { key.startsWith(prefix) && it.isNotBlank() } ?: key
    val id = sourceId.toLongOrNull() ?: syntheticSongId(platform, sourceId)
    return Song(
        id = id,
        name = title,
        artist = artist,
        album = album,
        albumId = albumId,
        durationMs = durationMs,
        coverUrl = coverUrl,
        platform = platform,
        sourceId = sourceId,
        artistId = artistId,
        downloaded = downloaded,
    )
}

internal fun Playlist.toExpressivePlaylist(kindOverride: PlaylistKindUi? = null): PlaylistUi =
    PlaylistUi(
        id = id,
        title = name,
        subtitle = subtitle,
        coverUrl = coverUrl,
        songCount = songCount,
        kind =
            kindOverride ?: when (kind) {
                PlaylistKind.Liked -> PlaylistKindUi.Liked
                PlaylistKind.NewRelease -> PlaylistKindUi.NewRelease
                else -> PlaylistKindUi.Playlist
            },
        stableKey =
            when (kindOverride) {
                PlaylistKindUi.Album, PlaylistKindUi.NewRelease -> "album:wy:$id"
                PlaylistKindUi.Chart -> "chart:wy:$id"
                PlaylistKindUi.Daily -> "daily:wy"
                PlaylistKindUi.Heart -> "heart:wy"
                else -> "playlist:wy:$id"
            },
        platformId = MusicPlatform.Netease.id,
        sourceId = id.toString(),
        originId = PlaylistOriginIds.ONLINE,
    )

internal const val DAILY_PLAYLIST_ID: Long = -1001L
internal const val HEART_PLAYLIST_ID: Long = -1002L

internal fun List<Song>.toDailyPlaylist(): PlaylistUi? {
    val head = firstOrNull() ?: return null
    return PlaylistUi(
        id = DAILY_PLAYLIST_ID,
        title = "每日精选",
        subtitle = "$size 首歌曲 · 每日更新",
        coverUrl = head.coverUrl,
        songCount = size,
        kind = PlaylistKindUi.Daily,
        stableKey = "daily:wy",
        platformId = MusicPlatform.Netease.id,
        sourceId = "daily",
    )
}

internal fun List<Song>.toHeartPlaylist(): PlaylistUi? {
    val head = firstOrNull() ?: return null
    return PlaylistUi(
        id = HEART_PLAYLIST_ID,
        title = "心动模式",
        subtitle = "红心老歌 + 新歌推荐 · $size 首",
        coverUrl = head.coverUrl,
        songCount = size,
        kind = PlaylistKindUi.Heart,
        stableKey = "heart:wy",
        platformId = MusicPlatform.Netease.id,
        sourceId = "heart",
    )
}

internal fun LocalPlaylist.toExpressivePlaylist(): PlaylistUi {
    val cover = coverUrl ?: songs.firstOrNull()?.coverUrl
    return PlaylistUi(
        id = syntheticSongId(MusicPlatform.Local, id),
        title = name,
        subtitle =
            FolderPlaylistMeta.withAdaptStatus(
                if (songs.isEmpty()) "本地歌单" else "${songs.size} 首歌曲",
                metadata,
            ),
        coverUrl = cover,
        songCount = songs.size,
        kind = PlaylistKindUi.Local,
        stableKey = "local:$id",
        platformId = MusicPlatform.Local.id,
        sourceId = id,
        originId = originId,
        metadata = metadata,
        capabilities = FolderPlaylistCapabilities.fromMetadata(metadata) + ImportedPlaylistCapabilities.fromMetadata(metadata),
    )
}

internal fun AlbumBrief.toExpressivePlaylist(): PlaylistUi {
    val resolvedSource = sourceId.ifBlank { id.toString() }
    return PlaylistUi(
        id = id,
        title = name,
        subtitle = artist.ifBlank { "专辑" },
        coverUrl = coverUrl,
        kind = PlaylistKindUi.Album,
        stableKey = "album:${platform.id}:$resolvedSource",
        platformId = platform.id,
        sourceId = resolvedSource,
    )
}

internal fun ArtistBrief.toExpressiveArtist(): ArtistUi {
    val resolvedSource = sourceId.ifBlank { id.toString() }
    return ArtistUi(
        id = id,
        name = name,
        subtitle = platform.label,
        avatarUrl = coverUrl,
        platformLabel = platform.label,
        stableKey = "artist:${platform.id}:$resolvedSource",
        platformId = platform.id,
        sourceId = resolvedSource,
    )
}

internal fun PlayMode.toPortPlayMode(): PlayModeUi =
    when (this) {
        PlayMode.Sequential -> PlayModeUi.Sequential
        PlayMode.LoopAll -> PlayModeUi.LoopAll
        PlayMode.RepeatOne -> PlayModeUi.RepeatOne
        PlayMode.Shuffle -> PlayModeUi.Shuffle
    }

internal fun PlayModeUi.toLegacyPlayMode(): PlayMode =
    when (this) {
        PlayModeUi.Sequential -> PlayMode.Sequential
        PlayModeUi.LoopAll -> PlayMode.LoopAll
        PlayModeUi.RepeatOne -> PlayMode.RepeatOne
        PlayModeUi.Shuffle -> PlayMode.Shuffle
    }

/** An empty queue always reports index 0; otherwise stale legacy indices clamp into the queue. */
internal fun clampQueueIndex(
    queueSize: Int,
    rawIndex: Int,
): Int = if (queueSize <= 0) 0 else rawIndex.coerceIn(0, queueSize - 1)

/** Keeps the upstream error text, filling a blank message with the caller's fallback. */
internal fun <T> MusicLoadResult<T>.warningOr(fallback: String): String? {
    val error = error ?: return null
    return error.message.ifBlank { fallback }
}

internal fun LyricLine.toPortLine(): LyricLineUi =
    LyricLineUi(
        timeMs = timeMs,
        text = text,
        translation = translation,
        words =
            words.map { word ->
                LyricWordUi(
                    timeMs = word.timeMs,
                    durationMs = word.durationMs,
                    text = word.text,
                )
            },
    )
