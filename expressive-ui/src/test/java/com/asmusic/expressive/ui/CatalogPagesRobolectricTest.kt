package com.asmusic.expressive.ui

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.asmusic.expressive.ui.port.CatalogPort
import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.MusicPorts
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TodayUi
import com.asmusic.expressive.ui.port.fakePorts
import com.asmusic.expressive.ui.screens.homeAlbumPreview
import com.asmusic.expressive.ui.screens.homeChartPreview
import com.asmusic.expressive.ui.screens.homeHotPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-560dpi")
class CatalogPagesRobolectricTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun homePreviewHelpersCapHotAlbumsAndChartsAtFour() {
        val hot = (1..6).map { hotPlaylist(it) }
        val albums = (1..6).map { album(it) }
        val charts = (1..6).map { chart(it) }
        val today = TodayUi(hotPlaylists = hot, newAlbums = albums, charts = charts)

        assertEquals(4, today.homeHotPreview().size)
        assertEquals(listOf("hot:1", "hot:2", "hot:3", "hot:4"), today.homeHotPreview().map { it.stableKey })
        assertEquals(4, today.homeAlbumPreview().size)
        assertEquals(listOf("album:1", "album:2", "album:3", "album:4"), today.homeAlbumPreview().map { it.stableKey })
        assertEquals(4, today.homeChartPreview().size)
        assertEquals(listOf("chart:1", "chart:2", "chart:3", "chart:4"), today.homeChartPreview().map { it.stableKey })
    }

    @Test
    fun hotRecommendationsViewAllLoadsMorePagesAndOpensPlaylistDetail() {
        val hot = (1..30).map { hotPlaylist(it) }
        val requests = mutableListOf<Pair<Int, Int>>()
        mount(catalogPorts(albums = emptyList(), charts = emptyList(), hotPlaylists = hot, hotRequests = requests))
        waitForText("每日精选")
        scrollToText("热门推荐")

        rule.onAllNodesWithText("查看全部").onFirst().performClick()
        waitForText("热门歌单 · 滑动查看全部")
        waitForText("推荐 1")
        assertTrue(requests.contains(0 to 24))

        scrollToText("推荐 24")
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }
        rule.mainClock.autoAdvance = false
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            requests.any { it == (24 to 24) }
        }
        rule.mainClock.advanceTimeBy(128)
        scrollToText("推荐 30")
        rule.onNodeWithText("推荐 30").performClick()
        waitForText("播放全部")
    }

    @Test
    fun newAlbumsViewAllLoadsMorePagesAndOpensAlbumDetail() {
        val albums = (1..30).map { album(it) }
        val charts = (1..4).map { chart(it) }
        val requests = mutableListOf<Pair<Int, Int>>()
        mount(catalogPorts(albums = albums, charts = charts, albumRequests = requests))
        waitForText("每日精选")
        scrollToText("新碟上架")

        rule.onAllNodesWithText("查看全部").onFirst().performClick()
        waitForText("最新上架专辑 · 滑动查看全部")
        waitForText("新碟 1")
        assertTrue(requests.contains(0 to 24))

        scrollToText("新碟 24")
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }
        rule.mainClock.autoAdvance = false
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            requests.any { it == (24 to 24) }
        }
        rule.mainClock.advanceTimeBy(128)
        scrollToText("新碟 30")
        rule.onNodeWithText("新碟 30").performClick()
        waitForText("播放全部")
        waitForText("专辑")
    }

    @Test
    fun chartsViewAllShowsEveryChartAndOpensPlaylistDetail() {
        val albums = (1..4).map { album(it) }
        val charts = (1..8).map { chart(it) }
        mount(catalogPorts(albums = albums, charts = charts))
        waitForText("每日精选")
        scrollToText("排行榜")

        rule.onAllNodesWithText("查看全部").onLast().performClick()
        waitForText("热门榜单 · 查看完整排行")
        waitForText("榜单 1")
        scrollToText("榜单 8")
        rule.onNodeWithText("榜单 8").performClick()
        waitForText("播放全部")
    }

    private fun catalogPorts(
        albums: List<PlaylistUi>,
        charts: List<PlaylistUi>,
        hotPlaylists: List<PlaylistUi> = emptyList(),
        albumRequests: MutableList<Pair<Int, Int>> = mutableListOf(),
        hotRequests: MutableList<Pair<Int, Int>> = mutableListOf(),
    ): MusicPorts {
        val base = fakePorts(FakeMusicState())
        val catalog =
            object : CatalogPort by base.catalog {
                override suspend fun today(): TodayUi =
                    base.catalog.today().copy(
                        hotPlaylists = hotPlaylists,
                        newAlbums = albums,
                        charts = charts,
                    )

                override suspend fun newAlbums(
                    offset: Int,
                    limit: Int,
                ): List<PlaylistUi> {
                    albumRequests += offset to limit
                    return albums.drop(offset).take(limit)
                }

                override suspend fun hotPlaylists(
                    offset: Int,
                    limit: Int,
                ): List<PlaylistUi> {
                    hotRequests += offset to limit
                    return hotPlaylists.drop(offset).take(limit)
                }

                override suspend fun charts(): List<PlaylistUi> = charts
            }
        return base.copy(catalog = catalog)
    }

    private fun hotPlaylist(index: Int): PlaylistUi =
        PlaylistUi(
            id = 2000L + index,
            title = "推荐 $index",
            subtitle = "热门歌单",
            songCount = 50,
            kind = PlaylistKindUi.Playlist,
            stableKey = "hot:$index",
        )

    private fun album(index: Int): PlaylistUi =
        PlaylistUi(
            id = index.toLong(),
            title = "新碟 $index",
            subtitle = "歌手 $index",
            songCount = 10,
            kind = PlaylistKindUi.Album,
            stableKey = "album:$index",
        )

    private fun chart(index: Int): PlaylistUi =
        PlaylistUi(
            id = 1000L + index,
            title = "榜单 $index",
            subtitle = "每周更新",
            songCount = 100,
            kind = PlaylistKindUi.Chart,
            stableKey = "chart:$index",
        )

    private fun mount(ports: MusicPorts) {
        rule.mainClock.autoAdvance = false
        rule.setContent { ExpressiveApp(ports = ports, systemMotionReduced = true) }
    }

    private fun waitForText(text: String) {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun scrollToText(text: String) {
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text))
        rule.mainClock.autoAdvance = false
    }
}
