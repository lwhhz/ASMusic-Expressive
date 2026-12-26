package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.port.PlayModeUi
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.TrackSourceUi
import com.kyant.backdrop.catalog.appstore.music.AlbumBrief
import com.kyant.backdrop.catalog.appstore.music.ArtistBrief
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.LyricWord
import com.kyant.backdrop.catalog.appstore.music.MusicLoadError
import com.kyant.backdrop.catalog.appstore.music.MusicLoadErrorKind
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.PlayMode
import com.kyant.backdrop.catalog.appstore.music.Playlist
import com.kyant.backdrop.catalog.appstore.music.PlaylistKind
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyMusicMappingTest {
    @Test
    fun sameIdOnDifferentPlatformsKeepsDistinctStableKeys() {
        val netease = Song(id = 42L, name = "N", artist = "A", platform = MusicPlatform.Netease)
        val qq = Song(id = 42L, name = "Q", artist = "A", platform = MusicPlatform.QQMusic, sourceId = "qqMid")
        val kugou = Song(id = 42L, name = "K", artist = "A", platform = MusicPlatform.Kugou, sourceId = "kgHash")
        val local = Song(id = 42L, name = "L", artist = "A", platform = MusicPlatform.Local, sourceId = "/sdcard/l.mp3")

        val tracks = listOf(netease, qq, kugou, local).map { it.toExpressiveTrack() }
        assertEquals(listOf("wy:42", "tx:qqMid", "kg:kgHash", "local:/sdcard/l.mp3"), tracks.map { it.key })
        assertEquals(4, tracks.map { it.key }.toSet().size)

        val backQq = tracks[1].toLegacySong()!!
        assertEquals(MusicPlatform.QQMusic, backQq.platform)
        assertEquals("qqMid", backQq.sourceId)
        assertEquals(syntheticSongId(MusicPlatform.QQMusic, "qqMid"), backQq.id)
        assertEquals("tx:qqMid", backQq.toExpressiveTrack().key)
    }

    @Test
    fun downloadAndLocalFlagsComeFromAllSources() {
        val downloaded = Song(id = 1L, name = "A", artist = "B", platform = MusicPlatform.Netease, downloaded = true)
        val inKeys = Song(id = 2L, name = "A", artist = "B", platform = MusicPlatform.Kugou, sourceId = "abc")
        val plain = Song(id = 3L, name = "A", artist = "B", platform = MusicPlatform.Netease)
        val local = Song(id = 4L, name = "A", artist = "B", platform = MusicPlatform.Local, sourceId = "p")

        val downloadedTracks =
            listOf(downloaded, inKeys, plain).map { it.toExpressiveTrack(downloadedKeys = setOf("kg:abc")) }
        assertTrue(downloadedTracks[0].downloaded)
        assertTrue(downloadedTracks[1].downloaded)
        assertFalse(downloadedTracks[2].downloaded)
        assertTrue(plain.toExpressiveTrack(downloadedOverride = true).downloaded)

        val localTrack = local.toExpressiveTrack()
        assertTrue(localTrack.isLocal)
        assertFalse(plain.toExpressiveTrack().isLocal)
    }

    @Test
    fun platformDetailMetadataAndSourcesRoundTripThroughTrackUi() {
        val qq =
            Song(
                id = 0L,
                name = "Q",
                artist = "A",
                album = "Al",
                platform = MusicPlatform.QQMusic,
                sourceId = "qqMid",
                tags = listOf(MusicPlatform.QQMusic),
                platformExtra = "qqSongId",
                albumSourceId = "qqAlbumMid",
                artistSourceId = "qqSingerMid",
            )
        val qqTrack = qq.toExpressiveTrack()
        assertEquals("QQ 音乐", qqTrack.sourceLabel)
        assertEquals(listOf(TrackSourceUi("tx", "QQ 音乐")), qqTrack.sources)
        assertEquals("qqAlbumMid", qqTrack.albumSourceId)
        assertEquals("qqSingerMid", qqTrack.artistSourceId)
        assertEquals("qqSongId", qqTrack.platformExtra)
        val qqBack = qqTrack.toLegacySong()!!
        assertEquals("qqAlbumMid", qqBack.albumSourceId)
        assertEquals("qqSingerMid", qqBack.artistSourceId)
        assertEquals("qqSongId", qqBack.platformExtra)
        assertEquals(listOf(MusicPlatform.QQMusic), qqBack.tags)

        val netease =
            Song(
                id = 11L,
                name = "N",
                artist = "B",
                albumId = 55L,
                artistId = 66L,
                platform = MusicPlatform.Netease,
            )
        val neteaseTrack = netease.toExpressiveTrack()
        assertEquals("", neteaseTrack.sourceLabel)
        assertTrue(neteaseTrack.sources.isEmpty())
        assertEquals("55", neteaseTrack.albumSourceId)
        assertEquals("66", neteaseTrack.artistSourceId)
        val neteaseBack = neteaseTrack.toLegacySong()!!
        assertEquals("", neteaseBack.albumSourceId)
        assertEquals("", neteaseBack.artistSourceId)
        assertTrue(neteaseBack.tags.isEmpty())

        val merged =
            Song(
                id = 12L,
                name = "M",
                artist = "C",
                platform = MusicPlatform.Netease,
                tags = listOf(MusicPlatform.Netease, MusicPlatform.QQMusic, MusicPlatform.Kugou),
            )
        val mergedTrack = merged.toExpressiveTrack()
        assertEquals("", mergedTrack.sourceLabel)
        assertEquals(listOf("QQ 音乐", "酷狗音乐"), mergedTrack.sources.map { it.label })
        val mergedBack = mergedTrack.toLegacySong()!!
        assertEquals(
            listOf(MusicPlatform.Netease, MusicPlatform.QQMusic, MusicPlatform.Kugou),
            mergedBack.tags,
        )

        val kugouTrack =
            Song(
                id = 0L,
                name = "K",
                artist = "D",
                platform = MusicPlatform.Kugou,
                sourceId = "kgHash",
                platformExtra = "mixId",
                albumSourceId = "kgAlbum",
                artistSourceId = "kgSinger",
            ).toExpressiveTrack()
        assertEquals("酷狗音乐", kugouTrack.sourceLabel)
        assertEquals(listOf("酷狗音乐"), kugouTrack.sources.map { it.label })
        assertEquals("酷狗音乐", kugouTrack.sources.single().label)
        assertEquals("kgAlbum", kugouTrack.albumSourceId)
        assertEquals("kgSinger", kugouTrack.artistSourceId)
        assertEquals("mixId", kugouTrack.platformExtra)

        assertEquals(
            listOf("QQ 音乐"),
            AlbumBrief(id = 1L, name = "专辑", artist = "A", platform = MusicPlatform.QQMusic, sourceId = "mid")
                .toExpressivePlaylist()
                .sourceLabels,
        )
        assertEquals(
            emptyList<String>(),
            AlbumBrief(id = 2L, name = "专辑", artist = "A", platform = MusicPlatform.Netease, sourceId = "2")
                .toExpressivePlaylist()
                .sourceLabels,
        )
    }

    @Test
    fun playlistMappingKeepsKindStableKeyAndLocalCoverFallback() {
        val legacy = Playlist(id = 9L, name = "歌单", subtitle = "sub", songCount = 3, kind = PlaylistKind.Custom)
        assertEquals(PlaylistKindUi.Playlist, legacy.toExpressivePlaylist().kind)
        assertEquals("playlist:wy:9", legacy.toExpressivePlaylist().stableKey)
        assertEquals("album:wy:9", legacy.toExpressivePlaylist(PlaylistKindUi.Album).stableKey)
        assertEquals("chart:wy:9", legacy.toExpressivePlaylist(PlaylistKindUi.Chart).stableKey)
        assertEquals(PlaylistKindUi.Liked, legacy.copy(kind = PlaylistKind.Liked).toExpressivePlaylist().kind)

        val local =
            LocalPlaylist(
                id = "local-1",
                name = "我的本地",
                songs = listOf(Song(id = 1L, name = "A", artist = "B", coverUrl = "cover://first", platform = MusicPlatform.Local)),
            )
        val localUi = local.toExpressivePlaylist()
        assertEquals("local:local-1", localUi.stableKey)
        assertEquals("1 首歌曲", localUi.subtitle)
        assertEquals("cover://first", localUi.coverUrl)
        assertEquals(PlaylistKindUi.Local, localUi.kind)
        assertEquals("manual", localUi.originId)
        assertTrue(localUi.metadata.isEmpty())
        assertEquals("online", legacy.toExpressivePlaylist().originId)

        val folder =
            LocalPlaylist(
                id = "local-folder",
                name = "文件夹歌单",
                originId = "folder",
                metadata = mapOf("folderUri" to "content://tree/primary%3AMusic"),
            ).toExpressivePlaylist()
        assertEquals("folder", folder.originId)
        assertEquals("content://tree/primary%3AMusic", folder.metadata["folderUri"])

        val album = AlbumBrief(id = 5L, name = "专辑", artist = "", platform = MusicPlatform.QQMusic, sourceId = "mid")
        val albumUi = album.toExpressivePlaylist()
        assertEquals("album:tx:mid", albumUi.stableKey)
        assertEquals("专辑", albumUi.subtitle)
        val artist = ArtistBrief(id = 6L, name = "歌手", platform = MusicPlatform.Kugou, sourceId = "")
        assertEquals("artist:kg:6", artist.toExpressiveArtist().stableKey)
    }

    @Test
    fun syntheticDailyAndHeartPlaylistsAreClickableStableCollections() {
        val songs =
            listOf(
                Song(id = 1L, name = "A", artist = "X", coverUrl = "cover://a", platform = MusicPlatform.Netease),
                Song(id = 2L, name = "B", artist = "Y", coverUrl = "cover://b", platform = MusicPlatform.Netease),
            )
        val daily = songs.toDailyPlaylist()!!
        assertEquals(PlaylistKindUi.Daily, daily.kind)
        assertEquals("daily:wy", daily.stableKey)
        assertEquals("每日精选", daily.title)
        assertEquals("2 首歌曲 · 每日更新", daily.subtitle)
        assertEquals("cover://a", daily.coverUrl)
        assertEquals(2, daily.songCount)

        val heart = songs.toHeartPlaylist()!!
        assertEquals(PlaylistKindUi.Heart, heart.kind)
        assertEquals("heart:wy", heart.stableKey)
        assertEquals("心动模式", heart.title)
        assertEquals("红心老歌 + 新歌推荐 · 2 首", heart.subtitle)
        assertEquals(2, heart.songCount)

        assertNull(emptyList<Song>().toDailyPlaylist())
        assertNull(emptyList<Song>().toHeartPlaylist())
    }

    @Test
    fun playModesRoundTrip() {
        PlayMode.entries.forEach { legacy ->
            assertEquals(legacy, legacy.toPortPlayMode().toLegacyPlayMode())
        }
        PlayModeUi.entries.forEach { ui ->
            assertEquals(ui, ui.toLegacyPlayMode().toPortPlayMode())
        }
    }

    @Test
    fun queueIndexClampsStaleLegacyValues() {
        assertEquals(0, clampQueueIndex(0, 4))
        assertEquals(0, clampQueueIndex(5, -2))
        assertEquals(4, clampQueueIndex(5, 99))
        assertEquals(2, clampQueueIndex(5, 2))
    }

    @Test
    fun partialFailureKeepsUpstreamMessageOrFallback() {
        assertEquals(
            "部分歌曲失败",
            MusicLoadResult(emptyList<Song>(), MusicLoadError(MusicLoadErrorKind.Network, "部分歌曲失败")).warningOr("兜底"),
        )
        assertEquals(
            "兜底",
            MusicLoadResult(emptyList<Song>(), MusicLoadError(MusicLoadErrorKind.Unknown, " ")).warningOr("兜底"),
        )
        assertNull(MusicLoadResult(emptyList<Song>()).warningOr("兜底"))
    }

    @Test
    fun lyricWordsSurvivePortMapping() {
        val line =
            LyricLine(
                timeMs = 1_000L,
                text = "Hello world",
                translation = "你好世界",
                words =
                    listOf(
                        LyricWord(1_000L, 400L, "Hello "),
                        LyricWord(1_400L, 600L, "world"),
                    ),
            )
        val port = line.toPortLine()
        assertEquals("你好世界", port.translation)
        assertEquals(2, port.words.size)
        assertEquals(1_400L, port.words[1].timeMs)
        assertEquals(600L, port.words[1].durationMs)
        assertEquals("world", port.words[1].text)
    }

    @Test
    fun localTagEditCapabilityOnlyForWritableLocalScans() {
        val mediaUri = "content://media/external/audio/media/42"
        val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
        val safUri = "$treeUri/document/primary%3AMusic%2Fsong.flac"

        fun song(
            platform: MusicPlatform,
            sourceId: String,
            downloaded: Boolean = false,
        ) = Song(
            id = 1L,
            name = "Song",
            artist = "Artist",
            platform = platform,
            sourceId = sourceId,
            downloaded = downloaded,
        )

        assertTrue(song(MusicPlatform.Local, mediaUri).toExpressiveTrack().canEditLocalTags)
        // 软件内下载（含历史本地化下载）即使平台为本地也不可编辑。
        assertFalse(song(MusicPlatform.Local, mediaUri, downloaded = true).toExpressiveTrack().canEditLocalTags)
        assertFalse(
            song(MusicPlatform.Local, mediaUri).toExpressiveTrack(downloadedKeys = setOf("local:$mediaUri")).canEditLocalTags,
        )
        // 在线歌曲永远不可编辑。
        assertFalse(song(MusicPlatform.Netease, "12345").toExpressiveTrack().canEditLocalTags)
        assertFalse(song(MusicPlatform.QQMusic, "0039MnYb0qxYhV").toExpressiveTrack().canEditLocalTags)
        // SAF 文档需要属于当前持久授权的文档树；未授权树不可编辑。
        assertFalse(song(MusicPlatform.Local, safUri).toExpressiveTrack().canEditLocalTags)
        assertFalse(
            song(MusicPlatform.Local, safUri)
                .toExpressiveTrack(safDocumentAccessible = { false })
                .canEditLocalTags,
        )
        assertTrue(
            song(MusicPlatform.Local, safUri)
                .toExpressiveTrack(safDocumentAccessible = { it == safUri })
                .canEditLocalTags,
        )
    }
}
