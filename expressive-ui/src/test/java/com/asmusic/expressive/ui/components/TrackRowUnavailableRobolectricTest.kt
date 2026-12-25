package com.asmusic.expressive.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.asmusic.expressive.ui.design.ExpressiveTheme
import com.asmusic.expressive.ui.design.LocalArtwork
import com.asmusic.expressive.ui.port.ArtworkPort
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.port.UiPreferences
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-560dpi")
class TrackRowUnavailableRobolectricTest {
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

    private val localTrack =
        TrackUi(
            key = "local:content://doc/1",
            title = "缺失的歌",
            artist = "歌手",
            album = "专辑",
            platformId = "local",
            platformLabel = "本地",
            isLocal = true,
        )

    @Test
    fun unavailableTrackShowsFileMissingTextFirst() {
        setTrackRow(localTrack.copy(unavailable = true))
        rule.onNodeWithText("文件不可用 · 歌手 · 专辑", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun availableTrackDoesNotShowFileMissingText() {
        setTrackRow(localTrack)
        rule.onNodeWithText("歌手 · 专辑", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("文件不可用", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    private fun setTrackRow(track: TrackUi) {
        rule.setContent {
            CompositionLocalProvider(LocalArtwork provides artwork) {
                ExpressiveTheme(preferences = UiPreferences(), systemMotionReduced = true) {
                    TrackRow(track = track)
                }
            }
        }
    }
}
