package com.asmusic.expressive.ui

import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.PlayModeUi
import com.asmusic.expressive.ui.port.fakePorts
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
}
