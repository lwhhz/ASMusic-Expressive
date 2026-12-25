package com.asmusic.expressive.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import com.asmusic.expressive.ui.ExpressiveApp
import com.asmusic.expressive.ui.design.ExpressiveTheme
import com.asmusic.expressive.ui.design.LocalArtwork
import com.asmusic.expressive.ui.port.ArtworkPort
import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.port.UiPreferences
import com.asmusic.expressive.ui.port.fakePorts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-560dpi")
class PlatformCoverDotRobolectricTest {
    @get:Rule
    val rule = createComposeRule()

    private val artwork =
        object : ArtworkPort {
            override suspend fun image(
                url: String,
                maxEdge: Int,
            ): ImageBitmap? = null

            override suspend fun palette(url: String): List<Int>? = null
        }

    @Test
    fun platformDotStyleOnlyMapsQqGreenAndKugouBlue() {
        assertEquals(PlatformCoverDotStyle(Color(0xFF0E9F5B), "QQ 音乐"), platformCoverDotStyle("tx"))
        assertEquals(PlatformCoverDotStyle(Color(0xFF0E9F5B), "QQ 音乐"), platformCoverDotStyle("qq"))
        assertEquals(PlatformCoverDotStyle(Color(0xFF1479E8), "酷狗音乐"), platformCoverDotStyle("kg"))
        assertEquals(PlatformCoverDotStyle(Color(0xFF1479E8), "酷狗音乐"), platformCoverDotStyle("kugou"))
        assertNull(platformCoverDotStyle("wy"))
        assertNull(platformCoverDotStyle("local"))
        assertNull(platformCoverDotStyle(""))
    }

    @Test
    fun trackRowShowsPlatformDotOnlyForQqAndKugou() {
        var currentTrack by mutableStateOf(track(platformId = "tx", platformLabel = "QQ 音乐"))
        rule.setContent {
            CompositionLocalProvider(LocalArtwork provides artwork) {
                ExpressiveTheme(preferences = UiPreferences(), systemMotionReduced = true) {
                    TrackRow(track = currentTrack)
                }
            }
        }
        rule.onNodeWithContentDescription("QQ 音乐", useUnmergedTree = true).assertIsDisplayed()
        rule.onAllNodesWithContentDescription("酷狗音乐", useUnmergedTree = true).assertCountEquals(0)

        rule.runOnIdle { currentTrack = track(platformId = "kg", platformLabel = "酷狗音乐") }
        rule.onNodeWithContentDescription("酷狗音乐", useUnmergedTree = true).assertIsDisplayed()
        rule.onAllNodesWithContentDescription("QQ 音乐", useUnmergedTree = true).assertCountEquals(0)

        rule.runOnIdle { currentTrack = track(platformId = "wy", platformLabel = "网易云音乐") }
        rule.onAllNodesWithContentDescription("QQ 音乐", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithContentDescription("酷狗音乐", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun miniPlayerCoverShowsPlatformDotForCurrentTrack() {
        val seed = FakeMusicState()
        val qqTrack = seed.tracks.first().copy(key = "tx:1", platformId = "tx", platformLabel = "QQ 音乐")
        val kugouTrack = seed.tracks[1].copy(key = "kg:2", platformId = "kg", platformLabel = "酷狗音乐")
        val neteaseTrack = seed.tracks[2].copy(key = "wy:3", platformId = "wy", platformLabel = "网易云音乐")
        seed.play(listOf(qqTrack), qqTrack.key)
        rule.mainClock.autoAdvance = false
        rule.setContent { ExpressiveApp(ports = fakePorts(seed), systemMotionReduced = true) }
        waitForText("每日精选")
        rule.onNodeWithContentDescription("QQ 音乐", useUnmergedTree = true).assertIsDisplayed()

        rule.runOnIdle { seed.play(listOf(kugouTrack), kugouTrack.key) }
        waitForDescription("酷狗音乐")
        rule.onNodeWithContentDescription("酷狗音乐", useUnmergedTree = true).assertIsDisplayed()
        rule.onAllNodesWithContentDescription("QQ 音乐", useUnmergedTree = true).assertCountEquals(0)

        rule.runOnIdle { seed.play(listOf(neteaseTrack), neteaseTrack.key) }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithContentDescription("QQ 音乐", useUnmergedTree = true).fetchSemanticsNodes().isEmpty() &&
                rule.onAllNodesWithContentDescription("酷狗音乐", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        }
        rule.onAllNodesWithText("雨停之前").fetchSemanticsNodes().isNotEmpty()
        rule.onAllNodesWithContentDescription("QQ 音乐", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithContentDescription("酷狗音乐", useUnmergedTree = true).assertCountEquals(0)
    }

    private fun waitForText(text: String) {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForDescription(description: String) {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithContentDescription(description, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun track(
        platformId: String,
        platformLabel: String,
    ) = TrackUi(
        key = "$platformId:1",
        title = "测试歌曲",
        artist = "歌手",
        album = "专辑",
        platformId = platformId,
        platformLabel = platformLabel,
    )
}
