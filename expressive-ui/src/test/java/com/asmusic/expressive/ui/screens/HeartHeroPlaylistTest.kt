package com.asmusic.expressive.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.registry.PlaylistOriginIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
class HeartHeroPlaylistTest {
    @Test
    fun playlistHeroUsesAlbumIconAndStableId() {
        val folder =
            PlaylistUi(
                id = 1L,
                title = "跑步 BPM",
                songCount = 5,
                kind = PlaylistKindUi.Local,
                stableKey = "local:9002",
                platformId = "local",
                sourceId = "9002",
                originId = PlaylistOriginIds.FOLDER,
            )
        val hero = playlistQuickHero(folder)

        assertEquals("playlist-hero:local:9002", hero.id)
        assertEquals("跑步 BPM", hero.title)
        assertEquals("5 首歌曲 · 文件夹歌单", hero.supporting)
        assertEquals(Icons.Rounded.Album, hero.icon)
        assertSame(folder, hero.playlist)
    }

    @Test
    fun playlistSupportingLabelsCoverLocalOnlineAndImportedSources() {
        fun playlist(
            kind: PlaylistKindUi,
            platformId: String,
            platformLabel: String = "",
            originId: String = "",
        ) = PlaylistUi(
            id = 7L,
            title = "示例歌单",
            songCount = 3,
            kind = kind,
            stableKey = "k:$platformId:$originId",
            platformId = platformId,
            platformLabel = platformLabel,
            originId = originId,
        )

        assertEquals(
            "3 首歌曲 · 本地歌单",
            quickHeroPlaylistSupporting(playlist(PlaylistKindUi.Local, "local", originId = PlaylistOriginIds.MANUAL)),
        )
        assertEquals(
            "3 首歌曲 · 导入歌单",
            quickHeroPlaylistSupporting(playlist(PlaylistKindUi.Local, "local", originId = PlaylistOriginIds.IMPORTED)),
        )
        assertEquals(
            "3 首歌曲 · 网易云歌单",
            quickHeroPlaylistSupporting(
                playlist(PlaylistKindUi.Playlist, "wy", platformLabel = "网易云", originId = PlaylistOriginIds.ONLINE),
            ),
        )
    }

    @Test
    fun playlistSupportingOmitsSongCountWhenUnknown() {
        val empty =
            PlaylistUi(
                id = 9L,
                title = "空歌单",
                songCount = 0,
                kind = PlaylistKindUi.Local,
                stableKey = "local:9",
                platformId = "local",
                sourceId = "9",
                originId = PlaylistOriginIds.MANUAL,
            )
        assertEquals("本地歌单", quickHeroPlaylistSupporting(empty))
        assertTrue(quickHeroPlaylistSourceLabel(empty) == "本地歌单")
    }

    @Test
    fun playlistQuickHeroFollowsCoverShapeForLocalFolderAndOnlinePlaylists() {
        val playlists =
            listOf(
                PlaylistUi(
                    id = 3L,
                    title = "夜跑",
                    songCount = 1,
                    kind = PlaylistKindUi.Local,
                    stableKey = "local:9003",
                    platformId = "local",
                    sourceId = "9003",
                    originId = PlaylistOriginIds.MANUAL,
                ),
                PlaylistUi(
                    id = 4L,
                    title = "跑步 BPM",
                    songCount = 5,
                    kind = PlaylistKindUi.Local,
                    stableKey = "local:folder:9004",
                    platformId = "local",
                    sourceId = "9004",
                    originId = PlaylistOriginIds.FOLDER,
                ),
                PlaylistUi(
                    id = 5L,
                    title = "通勤在线歌单",
                    songCount = 8,
                    kind = PlaylistKindUi.Playlist,
                    stableKey = "playlist:wy:5001",
                    platformId = "wy",
                    platformLabel = "网易云",
                    originId = PlaylistOriginIds.ONLINE,
                ),
            )
        val heart = heartQuickHero("")
        assertEquals(MaterialShapes.Cookie9Sided, heart.badgeShape)
        playlists.forEach { playlist ->
            val hero = playlistQuickHero(playlist)
            assertEquals(
                "playlist hero badge should follow the playlist cover shape",
                ExpressiveShapes.playlistCover(playlist.stableKey),
                hero.badgeShape,
            )
            assertEquals(
                "playlist hero badge should follow a custom cover shape",
                MaterialShapes.Sunny,
                playlistQuickHero(playlist, coverShapeId = "sunny").badgeShape,
            )
            assertEquals(
                "unknown cover shape ids fall back to the playlist default shape",
                ExpressiveShapes.playlistCover(playlist.stableKey),
                playlistQuickHero(playlist, coverShapeId = "unknown-shape").badgeShape,
            )
        }
        assertTrue(
            playlists.any { playlistQuickHero(it).badgeShape != heart.badgeShape },
        )
    }
}
