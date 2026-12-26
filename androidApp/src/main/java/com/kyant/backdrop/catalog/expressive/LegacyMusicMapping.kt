package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.FolderPlaylistCapabilities
import com.asmusic.expressive.ui.local.LocalTagEditPolicy
import com.asmusic.expressive.ui.port.ArtistUi
import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.asmusic.expressive.ui.port.ImportedPlaylistCapabilities
import com.asmusic.expressive.ui.port.LyricLineUi
import com.asmusic.expressive.ui.port.LyricWordUi
import com.asmusic.expressive.ui.port.PlayModeUi
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackSourceUi
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.registry.PlaylistCapabilityIds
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
import com.kyant.backdrop.catalog.appstore.music.displayTags
import com.kyant.backdrop.catalog.appstore.music.platformKey
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId

/**
 * Pure legacy -> Expressive model mapping. Kept out of [LegacyMusicAdapter] so the rules for
 * stable keys, download/local flags, queue indexing and partial failures can be unit tested
 * on the JVM without constructing the Android bridge or a Context.
 */
private fun MusicPlatform.isThirdPartySource(): Boolean = this != MusicPlatform.Netease && this != MusicPlatform.Local

private fun MusicPlatform.sourceLabels(): List<String> = if (isThirdPartySource()) listOf(label) else emptyList()

internal fun Song.toExpressiveTrack(
    downloadedKeys: Set<String> = emptySet(),
    downloadedOverride: Boolean = false,
    safDocumentAccessible: (String) -> Boolean = { false },
): TrackUi {
    val key = platformKey
    val resolvedDownloaded = downloaded || downloadedOverride || downloadedKeys.contains(key)
    val canEditLocalTags =
        LocalTagEditPolicy.canEdit(
            platformId = platform.id,
            isLocal = platform == MusicPlatform.Local,
            downloaded = resolvedDownloaded,
            sourceId = sourceId,
            safAccessible = safDocumentAccessible(sourceId),
        )
    // 平台详情字段只在网易云回退到数字 ID；QQ / 酷狗必须使用平台字符串 ID。
    val resolvedAlbumSourceId =
        albumSourceId.ifBlank {
            if (platform == MusicPlatform.Netease) albumId.takeIf { it > 0L }?.toString().orEmpty() else ""
        }
    val resolvedArtistSourceId =
        artistSourceId.ifBlank {
            if (platform == MusicPlatform.Netease) artistId.takeIf { it > 0L }?.toString().orEmpty() else ""
        }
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
        downloaded = resolvedDownloaded,
        sourceLabel = if (platform.isThirdPartySource()) platform.label else "",
        sources =
            displayTags
                .filter { it.isThirdPartySource() }
                .distinctBy { it.id }
                .map { TrackSourceUi(platformId = it.id, label = it.label) },
        albumSourceId = resolvedAlbumSourceId,
        artistSourceId = resolvedArtistSourceId,
        platformExtra = platformExtra,
        trackNo = trackNo,
        trackTotal = trackTotal,
        discNo = discNo,
        discTotal = discTotal,
        albumArtist = albumArtist,
        year = year,
        composer = composer,
        lyricist = lyricist,
        hasEmbeddedArtwork = hasEmbeddedArtwork,
        hasEmbeddedLyrics = hasEmbeddedLyrics,
        canEditLocalTags = canEditLocalTags,
    )
}

/** Rebuilds a legacy song from a UI track; same-platform IDs and platform metadata round-trip. */
internal fun TrackUi.toLegacySong(): Song? {
    val platform = MusicPlatform.fromId(platformId) ?: return null
    val prefix = platform.id + ":"
    val sourceId = key.removePrefix(prefix).takeIf { key.startsWith(prefix) && it.isNotBlank() } ?: key
    val id = sourceId.toLongOrNull() ?: syntheticSongId(platform, sourceId)
    val sourcePlatforms =
        sources
            .mapNotNull { MusicPlatform.fromId(it.platformId) }
            .distinct()
            .filter { it.isThirdPartySource() }
    val tags = if (sourcePlatforms.isEmpty()) emptyList() else (listOf(platform) + sourcePlatforms).distinct()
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
        tags = tags,
        downloaded = downloaded,
        platformExtra = platformExtra,
        albumSourceId = albumSourceId.takeIf { platform != MusicPlatform.Netease }.orEmpty(),
        artistSourceId = artistSourceId.takeIf { platform != MusicPlatform.Netease }.orEmpty(),
        artistId = artistId,
        albumArtist = albumArtist,
        trackTotal = trackTotal,
        discNo = discNo,
        discTotal = discTotal,
        year = year,
        composer = composer,
        lyricist = lyricist,
        hasEmbeddedArtwork = hasEmbeddedArtwork,
        hasEmbeddedLyrics = hasEmbeddedLyrics,
    )
}

internal fun Playlist.toExpressivePlaylist(kindOverride: PlaylistKindUi? = null): PlaylistUi {
    val resolvedKind =
        kindOverride ?: when (kind) {
            PlaylistKind.Liked -> PlaylistKindUi.Liked
            PlaylistKind.NewRelease -> PlaylistKindUi.NewRelease
            else -> PlaylistKindUi.Playlist
        }
    return PlaylistUi(
        id = id,
        title = name,
        subtitle = subtitle,
        coverUrl = coverUrl,
        songCount = songCount,
        kind = resolvedKind,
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
        capabilities =
            buildSet {
                if (id <= 0L) return@buildSet
                when {
                    resolvedKind == PlaylistKindUi.Playlist && kind == PlaylistKind.Custom -> {
                        add(if (owned) PlaylistCapabilityIds.EDIT_TRACKS else PlaylistCapabilityIds.SUBSCRIBE)
                    }

                    // 「我喜欢的音乐」同样支持排序和添加到歌单，但保持 Liked 类型与专属卡片展示。
                    resolvedKind == PlaylistKindUi.Liked && kind == PlaylistKind.Liked -> {
                        add(PlaylistCapabilityIds.EDIT_TRACKS)
                    }
                }
            },
        platformLabel = MusicPlatform.Netease.label,
        subscribed = subscribed,
    )
}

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
        platformLabel = MusicPlatform.Netease.label,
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
        platformLabel = MusicPlatform.Netease.label,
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
        platformLabel = MusicPlatform.Local.label,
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
        sourceLabels = platform.sourceLabels(),
        platformLabel = platform.label,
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
