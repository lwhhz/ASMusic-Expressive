package com.asmusic.expressive.ui

import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.fakePorts
import com.asmusic.expressive.ui.registry.PlaylistCapabilityIds
import com.asmusic.expressive.ui.screens.toPlaylistActionTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlinePlaylistActionsTest {
    @Test
    fun nonOwnedPlaylistExposesSubscribeThenUnsubscribeAndSyncsState() {
        val seed = FakeMusicState()
        val controller = AppController(fakePorts(seed), CoroutineScope(Dispatchers.Unconfined))
        val registries = buildExpressiveRegistries(controller)
        val playlist = seed.addOnlinePlaylist("推荐歌单", owned = false, subscribed = false)
        val target = playlist.toUi().toPlaylistActionTarget()

        assertEquals(listOf("playlist-subscribe"), registries.playlistActions.actionsFor(target).map { it.id })
        assertTrue(registries.playlistActions.perform("playlist-subscribe", target))
        assertTrue(seed.onlinePlaylists.single().subscribed)
        assertEquals("已收藏歌单《推荐歌单》", controller.state.value.message)

        val subscribedTarget = target.copy(subscribed = true)
        val subscribedActions = registries.playlistActions.actionsFor(subscribedTarget)
        assertEquals(
            listOf("playlist-cover-shape", "playlist-unsubscribe"),
            subscribedActions.map { it.id },
        )
        assertEquals("取消收藏歌单", subscribedActions.first { it.id == "playlist-unsubscribe" }.label)
        assertTrue(registries.playlistActions.perform("playlist-unsubscribe", subscribedTarget))
        assertFalse(seed.onlinePlaylists.single().subscribed)
        assertEquals("已取消收藏歌单《推荐歌单》", controller.state.value.message)
    }

    @Test
    fun ownedOnlinePlaylistAndAlbumDoNotExposeSubscribeAction() {
        val seed = FakeMusicState()
        val controller = AppController(fakePorts(seed), CoroutineScope(Dispatchers.Unconfined))
        val registries = buildExpressiveRegistries(controller)
        val owned = seed.addOnlinePlaylist("我的云端歌单", owned = true)
        val ownedTarget = owned.toUi().toPlaylistActionTarget()

        assertTrue(PlaylistCapabilityIds.EDIT_TRACKS in owned.toUi().capabilities)
        val ownedActions = registries.playlistActions.actionsFor(ownedTarget)
        assertEquals(listOf("playlist-cover-shape"), ownedActions.map { it.id })
        assertEquals("自定义封面形状", ownedActions.single().label)
        assertTrue(registries.playlistActions.perform("playlist-cover-shape", ownedTarget))
        assertEquals(
            owned.toUi().stableKey,
            controller.state.value.playlistCoverShapeTarget
                ?.stableKey,
        )
        assertEquals(
            "我的云端歌单",
            controller.state.value.playlistCoverShapeTarget
                ?.title,
        )

        val album =
            PlaylistUi(
                id = 88L,
                title = "某张专辑",
                kind = PlaylistKindUi.Album,
                sourceId = "88",
                stableKey = "album:wy:88",
                capabilities = emptySet(),
            )
        assertTrue(registries.playlistActions.actionsFor(album.toPlaylistActionTarget()).isEmpty())
    }
}
