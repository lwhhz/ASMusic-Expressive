package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.design.ExpressiveTheme
import com.asmusic.expressive.ui.port.UiPreferences
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-560dpi")
class QuickHeroStripRobolectricTest {
    @get:Rule
    val rule = createComposeRule()

    private val heartHero =
        QuickHeroItem(
            id = HEART_QUICK_HERO_ID,
            title = "心动模式",
            supporting = "红心老歌 + 新歌推荐 · 3 首",
            icon = Icons.Rounded.Favorite,
        )
    private val playlistHero =
        QuickHeroItem(
            id = "playlist:42",
            title = "周杰伦的床边故事",
            supporting = "10 首歌曲",
            icon = Icons.Rounded.Album,
        )

    @Test
    fun singleHeartHeroExpandsToLargeCardAndCapsuleShowsHeartContent() {
        rule.setContent {
            ExpressiveTheme(preferences = UiPreferences(), systemMotionReduced = true) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    HeartPageTopChrome(
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        hero = heartHero,
                        onClose = {},
                    )
                    QuickHeroStrip(
                        heroes = listOf(heartHero),
                        selectedId = HEART_QUICK_HERO_ID,
                        onSelect = {},
                    )
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(HEART_PAGE_CAPSULE_TEST_TAG).assertIsDisplayed()
        rule.onNodeWithTag(HEART_PAGE_CAPSULE_TEST_TAG).assertTextContains("心动模式")
        val card = rule.onNodeWithContentDescription("心动模式，第 1 项，共 1 项")
        card.assertIsDisplayed()
        card.assertIsSelected()
        // Single hero fills the available width up to the 360dp cap.
        card.assertWidthIsEqualTo(360.dp)
    }

    @Test
    fun selectingAnotherHeroSwitchesCapsuleAndHeroWidths() {
        val selectedId = mutableStateOf(HEART_QUICK_HERO_ID)
        val heroes = listOf(heartHero, playlistHero)
        rule.setContent {
            ExpressiveTheme(preferences = UiPreferences(), systemMotionReduced = true) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    HeartPageTopChrome(
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        hero = heroes.first { it.id == selectedId.value },
                        onClose = {},
                    )
                    QuickHeroStrip(
                        heroes = heroes,
                        selectedId = selectedId.value,
                        onSelect = { selectedId.value = it.id },
                    )
                }
            }
        }
        rule.waitForIdle()

        val heartCard = rule.onNodeWithContentDescription("心动模式，第 1 项，共 2 项")
        val playlistCard = rule.onNodeWithContentDescription("周杰伦的床边故事，第 2 项，共 2 项")
        heartCard.assertIsSelected()
        playlistCard.assertIsDisplayed()
        heartCard.assertWidthIsEqualTo(299.dp)
        playlistCard.assertWidthIsEqualTo(56.dp)
        rule.onNodeWithTag(HEART_PAGE_CAPSULE_TEST_TAG).assertTextContains("心动模式")

        playlistCard.performClick()
        rule.waitForIdle()

        playlistCard.assertIsSelected()
        playlistCard.assertWidthIsEqualTo(299.dp)
        heartCard.assertWidthIsEqualTo(56.dp)
        rule.onNodeWithTag(HEART_PAGE_CAPSULE_TEST_TAG).assertTextContains("周杰伦的床边故事")
    }

    @Test
    fun addCardFollowsSingleHeartHeroAndInvokesAdd() {
        var addClicks = 0
        rule.setContent {
            ExpressiveTheme(preferences = UiPreferences(), systemMotionReduced = true) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    QuickHeroStrip(
                        heroes = listOf(heartHero),
                        selectedId = HEART_QUICK_HERO_ID,
                        onSelect = {},
                        onAdd = { addClicks++ },
                    )
                }
            }
        }
        rule.waitForIdle()

        val heartCard = rule.onNodeWithContentDescription("心动模式，第 1 项，共 1 项")
        heartCard.assertIsSelected()
        // The add tile takes the trailing small slot, so the selected hero shrinks to 299dp.
        heartCard.assertWidthIsEqualTo(299.dp)
        val addCard = rule.onNodeWithContentDescription("添加自定义模块")
        addCard.assertIsDisplayed()
        addCard.assertWidthIsEqualTo(56.dp)

        addCard.performClick()
        rule.waitForIdle()
        assertEquals(1, addClicks)
    }
}
