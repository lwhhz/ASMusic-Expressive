package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.registry.PlaylistCapabilityIds
import com.kyant.backdrop.catalog.appstore.music.Playlist
import com.kyant.backdrop.catalog.appstore.music.PlaylistKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlinePlaylistMappingTest {
    private fun playlist(
        id: Long = 500L,
        kind: PlaylistKind = PlaylistKind.Custom,
        owned: Boolean = false,
        subscribed: Boolean = false,
    ): Playlist =
        Playlist(
            id = id,
            name = "测试歌单",
            subtitle = "网易云音乐",
            songCount = 3,
            kind = kind,
            owned = owned,
            subscribed = subscribed,
        )

    @Test
    fun ownedOnlinePlaylistCarriesEditTracksCapabilityOnly() {
        val ui = playlist(owned = true).toExpressivePlaylist()

        assertEquals(PlaylistKindUi.Playlist, ui.kind)
        assertEquals(setOf(PlaylistCapabilityIds.EDIT_TRACKS), ui.capabilities)
        assertFalse(PlaylistCapabilityIds.SUBSCRIBE in ui.capabilities)
        assertFalse(ui.subscribed)
    }

    @Test
    fun ownedOnlinePlaylistKeepsEditTracksCapabilityThroughUiCopy() {
        val ui =
            playlist(owned = true).toExpressivePlaylist().copy(
                title = "刷新后的标题",
                songCount = 9,
                coverUrl = "https://example.com/cover.jpg",
            )

        assertTrue(PlaylistCapabilityIds.EDIT_TRACKS in ui.capabilities)
        assertEquals("playlist:wy:500", ui.stableKey)
    }

    @Test
    fun nonOwnedOnlinePlaylistCarriesSubscribeCapabilityAndCloudState() {
        val subscribed = playlist(owned = false, subscribed = true).toExpressivePlaylist()

        assertEquals(setOf(PlaylistCapabilityIds.SUBSCRIBE), subscribed.capabilities)
        assertTrue(subscribed.subscribed)
        assertFalse(PlaylistCapabilityIds.EDIT_TRACKS in subscribed.capabilities)

        val plain = playlist(owned = false, subscribed = false).toExpressivePlaylist()
        assertTrue(PlaylistCapabilityIds.SUBSCRIBE in plain.capabilities)
        assertFalse(plain.subscribed)
    }

    @Test
    fun albumOverrideDoesNotGetOnlinePlaylistCapabilities() {
        val album = playlist(owned = false).toExpressivePlaylist(PlaylistKindUi.Album)

        assertEquals(PlaylistKindUi.Album, album.kind)
        assertTrue(album.capabilities.isEmpty())
        assertEquals("album:wy:500", album.stableKey)
    }

    @Test
    fun likedPlaylistCarriesEditTracksCapability() {
        val liked = playlist(id = 777L, kind = PlaylistKind.Liked, owned = true).toExpressivePlaylist()

        assertEquals(PlaylistKindUi.Liked, liked.kind)
        assertEquals(setOf(PlaylistCapabilityIds.EDIT_TRACKS), liked.capabilities)
        assertEquals("playlist:wy:777", liked.stableKey)
    }

    @Test
    fun nonEditableKindsAndNonPositiveIdsDoNotGetCapabilities() {
        assertTrue(playlist(kind = PlaylistKind.NewRelease, owned = true).toExpressivePlaylist().capabilities.isEmpty())
        assertTrue(playlist(id = 0L, owned = true).toExpressivePlaylist().capabilities.isEmpty())
        assertTrue(playlist(id = -1L, owned = false).toExpressivePlaylist().capabilities.isEmpty())
    }
}
