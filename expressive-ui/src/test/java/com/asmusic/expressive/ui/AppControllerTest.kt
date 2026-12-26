package com.asmusic.expressive.ui

import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.PlayModeUi
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.port.fakePorts
import com.asmusic.expressive.ui.registry.PlaylistCapabilityIds
import com.asmusic.expressive.ui.registry.TrackActionContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppControllerTest {
    private lateinit var seed: FakeMusicState
    private lateinit var controller: AppController

    @Before
    fun setUp() {
        seed = FakeMusicState()
        controller = AppController(fakePorts(seed), CoroutineScope(Dispatchers.Unconfined))
    }

    @Test
    fun navigationStackAndTabReset() {
        controller.selectTab(AppTab.Discover)
        controller.push(AppRoute.Search)
        controller.push(AppRoute.Settings)
        assertEquals(listOf(AppRoute.Search, AppRoute.Settings), controller.state.value.backStack)

        controller.back()
        assertEquals(listOf(AppRoute.Search), controller.state.value.backStack)
        controller.back()
        assertTrue(
            controller.state.value.backStack
                .isEmpty(),
        )

        controller.back()
        assertEquals(AppTab.Discover, controller.state.value.tab)
        controller.selectTab(AppTab.Library)
        assertEquals(AppTab.Library, controller.state.value.tab)
        assertTrue(
            controller.state.value.backStack
                .isEmpty(),
        )
    }

    @Test
    fun playAllUpdatesQueueAndMessage() {
        controller.playAll(seed.tracks)
        val state = controller.state.value
        assertEquals(seed.tracks.first().key, state.player.current?.key)
        assertTrue(state.player.isPlaying)
        assertEquals(seed.tracks.size, state.player.queue.size)
        assertEquals("开始播放《夜航信号》", state.message)

        controller.consumeMessage()
        assertNull(controller.state.value.message)
    }

    @Test
    fun seekToFractionClampsToRange() {
        controller.playAll(seed.tracks)
        controller.seekToFraction(0.5f)
        assertEquals(107_000L, controller.state.value.progress.positionMs)

        controller.seekToFraction(-1f)
        assertEquals(0L, controller.state.value.progress.positionMs)

        controller.seekToFraction(4f)
        assertEquals(214_000L, controller.state.value.progress.positionMs)
    }

    @Test
    fun playModeCyclesThroughAllModes() {
        assertEquals(PlayModeUi.LoopAll, controller.state.value.player.playMode)
        controller.cyclePlayMode()
        assertEquals(PlayModeUi.RepeatOne, controller.state.value.player.playMode)
        assertEquals("单曲循环", controller.state.value.message)
        controller.cyclePlayMode()
        assertEquals(PlayModeUi.Shuffle, controller.state.value.player.playMode)
        controller.cyclePlayMode()
        assertEquals(PlayModeUi.Sequential, controller.state.value.player.playMode)
        controller.cyclePlayMode()
        assertEquals(PlayModeUi.LoopAll, controller.state.value.player.playMode)
    }

    @Test
    fun toggleLikeReflectsFakeLikedSet() {
        controller.playAll(seed.tracks)
        controller.toggleLike()
        assertTrue(controller.state.value.player.isLiked)
        assertTrue(seed.likedKeys.contains(seed.tracks.first().key))
        assertEquals("已加入我喜欢的音乐", controller.state.value.message)

        controller.toggleLike()
        assertFalse(controller.state.value.player.isLiked)
        assertFalse(seed.likedKeys.contains(seed.tracks.first().key))
    }

    @Test
    fun queueReorderAndSelect() {
        controller.playAll(seed.tracks)
        controller.moveQueueItem(0, 2)
        assertEquals(
            seed.tracks[0].key,
            controller.state.value.player.queue[2]
                .key,
        )
        assertEquals(2, controller.state.value.player.queueIndex)

        controller.playQueueIndex(0)
        assertEquals(
            seed.tracks[1].key,
            controller.state.value.player.current
                ?.key,
        )
    }

    @Test
    fun playerVisibilityRequiresCurrentTrack() {
        controller.openPlayer()
        assertFalse(controller.state.value.playerExpanded)
        controller.playAll(seed.tracks)
        controller.openPlayer()
        assertTrue(controller.state.value.playerExpanded)
        controller.setQueueExpanded(true)
        controller.back()
        assertFalse(controller.state.value.queueExpanded)
        assertTrue(controller.state.value.playerExpanded)
        controller.closePlayer()
        assertFalse(controller.state.value.playerExpanded)
    }

    @Test
    fun selectingTabDoesNotCloseExpandedPlayer() {
        controller.playAll(seed.tracks)
        controller.openPlayer()
        controller.selectTab(AppTab.Library)
        assertEquals(AppTab.Library, controller.state.value.tab)
        assertTrue(
            controller.state.value.backStack
                .isEmpty(),
        )
        assertTrue(controller.state.value.playerExpanded)
    }

    @Test
    fun requestDownloadOpensQualitySheetAndConfirmForwardsPickedLevel() {
        val track = seed.tracks.first()
        controller.requestDownload(listOf(track))
        val dialog = controller.state.value.downloadDialog
        assertNotNull(dialog)
        assertFalse(dialog!!.loading)
        assertEquals(listOf("hires", "lossless", "exhigh", "standard"), dialog.options.map { it.level })

        controller.confirmDownload("lossless", "无损")
        assertNull(controller.state.value.downloadDialog)
        assertEquals(listOf(listOf(track.key) to "lossless"), seed.downloadRequests)
        assertEquals("已按无损音质加入下载队列：《${track.title}》", controller.state.value.message)
    }

    @Test
    fun dismissDownloadDialogClosesSheetWithoutDownloading() {
        controller.requestDownload(listOf(seed.tracks.first()))
        assertNotNull(controller.state.value.downloadDialog)

        controller.dismissDownloadDialog()
        assertNull(controller.state.value.downloadDialog)
        assertTrue(seed.downloadRequests.isEmpty())
    }

    @Test
    fun requestDownloadRejectsLocalAndAlreadyDownloadedSongs() {
        val local = seed.tracks.first().copy(isLocal = true)
        controller.requestDownload(listOf(local))
        assertNull(controller.state.value.downloadDialog)
        assertEquals("所选歌曲已在本机", controller.state.value.message)

        val downloaded = seed.tracks[1].copy(downloaded = true)
        controller.requestDownload(listOf(downloaded))
        assertNull(controller.state.value.downloadDialog)
        assertEquals("所选歌曲已下载，可在音乐库的下载页管理", controller.state.value.message)
        assertTrue(seed.downloadRequests.isEmpty())
    }

    @Test
    fun batchDownloadConfirmReportsCount() {
        val tracks = seed.tracks.take(3)
        controller.requestDownload(tracks)
        assertNotNull(controller.state.value.downloadDialog)

        controller.confirmDownload("exhigh", "极高")
        assertEquals(listOf(tracks.map { it.key } to "exhigh"), seed.downloadRequests)
        assertEquals("已按极高音质把 3 首歌曲加入下载队列", controller.state.value.message)
    }

    @Test
    fun deleteDownloadRemovesEntryAndRefreshesLibrary() {
        val track = seed.tracks.first()
        val tokenBefore = controller.state.value.refreshToken

        controller.deleteDownload(track)

        assertTrue(seed.removedDownloadedKeys.contains(track.key))
        assertEquals(tokenBefore + 1, controller.state.value.refreshToken)
        assertEquals("已删除《${track.title}》的下载", controller.state.value.message)
    }

    @Test
    fun trackActionSheetOpensPlaylistPickerAndReportsMessages() {
        val track = seed.tracks.first()
        val context = TrackActionContext(track = track, localPlaylistId = "9001")
        controller.openTrackActions(context)
        val openedSheet = controller.state.value.trackActionSheet
        assertEquals(context, openedSheet?.context)

        controller.openAddToPlaylist(track)
        assertNull(controller.state.value.trackActionSheet)
        val picker = controller.state.value.trackPlaylistPicker
        assertNotNull(picker)
        val pickerPlaylists = picker?.localPlaylists.orEmpty()
        val pickerTitles = pickerPlaylists.map { it.title }
        assertEquals(listOf("本地收藏"), pickerTitles)

        val added = seed.tracks[3]
        controller.addTrackToLocalPlaylist(playlistId = "9001", playlistTitle = "本地收藏", track = added)
        assertNull(controller.state.value.trackPlaylistPicker)
        val tracksAfterAdd = seed.localPlaylists.single().tracks
        assertTrue(tracksAfterAdd.any { it.key == added.key })
        assertEquals("已添加到歌单《本地收藏》", controller.state.value.message)

        controller.openTrackActions(context)
        controller.dismissTrackActions()
        assertNull(controller.state.value.trackActionSheet)

        controller.removeTrackFromLocalPlaylist(playlistId = "9001", track = added)
        val tracksAfterRemove = seed.localPlaylists.single().tracks
        assertFalse(tracksAfterRemove.any { it.key == added.key })
        assertEquals("已从歌单移除《${added.title}》", controller.state.value.message)
    }

    @Test
    fun requestCreatePlaylistForTrackCreatesPlaylistWithTrackAfterNameSubmit() {
        val track = seed.tracks[3]
        controller.openAddToPlaylist(track)
        assertNotNull(controller.state.value.trackPlaylistPicker)

        controller.requestCreatePlaylistForTrack(track)
        assertNull(controller.state.value.trackPlaylistPicker)
        assertNotNull(controller.state.value.textInputDialog)

        controller.submitTextInput("夜跑")
        val created = seed.localPlaylists.first { it.name == "夜跑" }
        assertEquals(listOf(track.key), created.tracks.map { it.key })
        assertEquals("已创建并添加到歌单《夜跑》", controller.state.value.message)
    }

    @Test
    fun moveLocalPlaylistTrackReordersAndReports() {
        val ordered = listOf("demo:1", "demo:2", "demo:3")
        val tokenBefore = controller.state.value.refreshToken

        controller.moveLocalPlaylistTrack("9001", ordered, trackKey = "demo:3", offset = -1)

        val local = seed.localPlaylists.single()
        val movedKeys = local.tracks.map { it.key }
        assertEquals(listOf("demo:1", "demo:3", "demo:2"), movedKeys)
        assertEquals(tokenBefore + 1, controller.state.value.refreshToken)
        assertEquals("已调整歌曲顺序", controller.state.value.message)

        // 越界（已在最前仍上移）直接忽略：列表与提示保持不变。
        controller.moveLocalPlaylistTrack("9001", movedKeys, trackKey = "demo:1", offset = -1)
        val unchangedLocal = seed.localPlaylists.single()
        val unchanged = unchangedLocal.tracks.map { it.key }
        assertEquals(listOf("demo:1", "demo:3", "demo:2"), unchanged)
        assertEquals("已调整歌曲顺序", controller.state.value.message)
    }

    @Test
    fun moveLocalPlaylistReordersOnlyLocalPlaylistsAndReports() {
        seed.addLocalPlaylist("周末歌单")
        assertEquals(listOf("本地收藏", "周末歌单"), seed.localPlaylists.map { it.name })

        controller.moveLocalPlaylist("9002", offset = -1)

        assertEquals(listOf("周末歌单", "本地收藏"), seed.localPlaylists.map { it.name })
        assertEquals("已调整歌单顺序", controller.state.value.message)

        controller.moveLocalPlaylist("9002", offset = -1)
        assertEquals(listOf("周末歌单", "本地收藏"), seed.localPlaylists.map { it.name })
    }

    private fun neteaseTrack(key: String = "wy:101"): TrackUi =
        seed.tracks.first().copy(
            key = key,
            title = "网易云歌曲 $key",
            platformId = "wy",
            platformLabel = "网易云",
        )

    @Test
    fun neteaseAddToPlaylistPickerListsOnlyOwnedEditableOnlinePlaylists() {
        val owned = seed.addOnlinePlaylist("云端日常", tracks = listOf(neteaseTrack("wy:1")))
        seed.addOnlinePlaylist("收藏的公开歌单", owned = false, subscribed = true)
        seed.addOnlinePlaylist("未收藏的公开歌单", owned = false, subscribed = false)

        controller.openAddToPlaylist(neteaseTrack())

        val picker = controller.state.value.trackPlaylistPicker
        assertNotNull(picker)
        assertEquals(listOf(owned.id to "云端日常"), picker?.onlineEditablePlaylists?.map { it.id to it.title })
        assertEquals(listOf("本地收藏"), picker?.localPlaylists?.map { it.title })
    }

    @Test
    fun addTrackToOnlinePlaylistWritesCloudPlaylistAndClosesPicker() {
        val playlist = seed.addOnlinePlaylist("云端日常", tracks = listOf(neteaseTrack("wy:1")))
        val added = neteaseTrack("wy:202")
        controller.openAddToPlaylist(added)

        controller.addTrackToOnlinePlaylist(playlistId = playlist.id, playlistTitle = playlist.name, track = added)

        assertNull(controller.state.value.trackPlaylistPicker)
        assertTrue(
            seed.onlinePlaylists
                .single()
                .tracks
                .any { it.key == "wy:202" },
        )
        assertEquals("已添加到网易云歌单《云端日常》", controller.state.value.message)
    }

    @Test
    fun requestCreateOnlinePlaylistCreatesCloudPlaylistWithTrack() {
        val track = neteaseTrack("wy:303")
        controller.openAddToPlaylist(track)
        assertNotNull(controller.state.value.trackPlaylistPicker)

        controller.requestCreateOnlinePlaylistForTrack(track)
        assertNull(controller.state.value.trackPlaylistPicker)
        assertNotNull(controller.state.value.textInputDialog)
        controller.submitTextInput("云端新歌单")

        val created = seed.onlinePlaylists.single()
        assertEquals("云端新歌单", created.name)
        assertTrue(created.owned)
        assertEquals(listOf("wy:303"), created.tracks.map { it.key })
        assertEquals("已创建网易云歌单《云端新歌单》并添加歌曲", controller.state.value.message)
    }

    @Test
    fun createOnlinePlaylistFailureReportsLoginHint() {
        seed.onlineWriteSucceeds = false
        controller.createOnlinePlaylistWithTrack("云端新歌单", neteaseTrack("wy:404"))

        assertTrue(seed.onlinePlaylists.isEmpty())
        assertEquals("创建网易云歌单失败，请先登录网易云账号或稍后重试", controller.state.value.message)
    }

    @Test
    fun reorderMoveAndRemoveOnlinePlaylistTracksSyncCloudState() {
        val first = neteaseTrack("wy:1")
        val second = neteaseTrack("wy:2")
        val third = neteaseTrack("wy:3")
        val playlist = seed.addOnlinePlaylist("云端日常", tracks = listOf(first, second, third))
        val tokenBefore = controller.state.value.refreshToken
        var callback: Boolean? = null

        controller.reorderOnlinePlaylistTracks(playlist.id, listOf("wy:3", "wy:1", "wy:2")) { callback = it }

        assertEquals(
            listOf("wy:3", "wy:1", "wy:2"),
            seed.onlinePlaylists
                .single()
                .tracks
                .map { it.key },
        )
        assertEquals(true, callback)
        assertEquals(tokenBefore + 1, controller.state.value.refreshToken)
        assertEquals("已调整歌曲顺序", controller.state.value.message)

        controller.moveOnlinePlaylistTrack(playlist.id, listOf("wy:3", "wy:1", "wy:2"), "wy:2", offset = -1)
        assertEquals(
            listOf("wy:3", "wy:2", "wy:1"),
            seed.onlinePlaylists
                .single()
                .tracks
                .map { it.key },
        )

        controller.removeTrackFromOnlinePlaylist(playlist.id, first)
        assertEquals(
            listOf("wy:3", "wy:2"),
            seed.onlinePlaylists
                .single()
                .tracks
                .map { it.key },
        )
        assertEquals("已从网易云歌单移除《网易云歌曲 wy:1》", controller.state.value.message)

        seed.onlineWriteSucceeds = false
        var failed: Boolean? = null
        controller.reorderOnlinePlaylistTracks(playlist.id, listOf("wy:2", "wy:3")) { failed = it }
        assertEquals(false, failed)
        assertEquals("调整歌曲顺序失败，请稍后重试", controller.state.value.message)
    }

    @Test
    fun setPlaylistSubscribedSyncsStateAndReports() {
        val playlist = seed.addOnlinePlaylist("推荐歌单", owned = false, subscribed = false)

        controller.setPlaylistSubscribed(playlist.id, playlist.name, subscribe = true)
        assertTrue(seed.onlinePlaylists.single().subscribed)
        assertTrue(playlist.id in seed.subscribedOnlineIds)
        assertEquals("已收藏歌单《推荐歌单》", controller.state.value.message)

        controller.setPlaylistSubscribed(playlist.id, playlist.name, subscribe = false)
        assertFalse(seed.onlinePlaylists.single().subscribed)
        assertFalse(playlist.id in seed.subscribedOnlineIds)
        assertEquals("已取消收藏歌单《推荐歌单》", controller.state.value.message)
    }

    @Test
    fun addToPlaylistPickerIncludesLikedPlaylistForNeteaseSongs() {
        val likedTracks = listOf(neteaseTrack("wy:1"), neteaseTrack("wy:2"))
        val liked = seed.addOnlinePlaylist("我喜欢的音乐", tracks = likedTracks, owned = true)
        seed.likedPlaylistId = liked.id
        val owned = seed.addOnlinePlaylist("云端日常", tracks = listOf(neteaseTrack("wy:9")))

        controller.openAddToPlaylist(neteaseTrack("wy:303"))

        val picker = controller.state.value.trackPlaylistPicker
        assertNotNull(picker)
        val online = picker?.onlineEditablePlaylists.orEmpty()
        assertEquals(listOf(liked.id to "我喜欢的音乐", owned.id to "云端日常"), online.map { it.id to it.title })
        assertEquals(PlaylistKindUi.Liked, online.first().kind)
        assertTrue(PlaylistCapabilityIds.EDIT_TRACKS in online.first().capabilities)
    }

    @Test
    fun createOnlinePlaylistFromMyPlaylistsCreatesCloudPlaylist() {
        val tokenBefore = controller.state.value.refreshToken

        controller.createOnlinePlaylist("我的云端新歌单")

        val created = seed.onlinePlaylists.single()
        assertEquals("我的云端新歌单", created.name)
        assertTrue(created.owned)
        assertEquals(tokenBefore + 1, controller.state.value.refreshToken)
        assertEquals("已创建网易云歌单《我的云端新歌单》", controller.state.value.message)
    }

    @Test
    fun reorderLikedPlaylistSyncsCloudOrder() {
        val likedTracks = listOf(neteaseTrack("wy:1"), neteaseTrack("wy:2"), neteaseTrack("wy:3"))
        val liked = seed.addOnlinePlaylist("我喜欢的音乐", tracks = likedTracks, owned = true)
        seed.likedPlaylistId = liked.id
        var callback: Boolean? = null

        controller.reorderOnlinePlaylistTracks(liked.id, listOf("wy:3", "wy:1", "wy:2")) { callback = it }

        assertEquals(true, callback)
        assertEquals(
            listOf("wy:3", "wy:1", "wy:2"),
            seed.onlinePlaylists
                .single()
                .tracks
                .map { it.key },
        )
        assertEquals("已调整歌曲顺序", controller.state.value.message)
    }
}
