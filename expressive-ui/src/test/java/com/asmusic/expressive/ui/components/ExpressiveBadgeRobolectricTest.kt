package com.asmusic.expressive.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.asmusic.expressive.ui.design.ExpressiveTheme
import com.asmusic.expressive.ui.port.UiPreferences
import com.asmusic.expressive.ui.registry.BadgeSpec
import com.asmusic.expressive.ui.registry.BadgeTone
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-560dpi")
class ExpressiveBadgeRobolectricTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun badgeRendersTextAndContentDescriptionFromSpec() {
        rule.setContent {
            ExpressiveTheme(preferences = UiPreferences(), systemMotionReduced = true) {
                ExpressiveBadge(
                    BadgeSpec(
                        id = "local",
                        text = "本地",
                        tone = BadgeTone.Accent,
                        contentDescription = "本地歌单，仅保存在本机",
                    ),
                )
            }
        }
        rule.onNodeWithText("本地", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("本地歌单，仅保存在本机").assertIsDisplayed()
    }

    @Test
    fun badgeRowRendersEverySpec() {
        val specs =
            listOf(
                BadgeSpec(
                    id = "source",
                    text = "QQ 音乐 · 酷狗",
                    tone = BadgeTone.Source,
                    contentDescription = "来源：QQ 音乐、酷狗音乐",
                ),
                BadgeSpec(id = "local", text = "本地", tone = BadgeTone.Accent),
            )
        rule.setContent {
            ExpressiveTheme(preferences = UiPreferences(), systemMotionReduced = true) {
                ExpressiveBadgeRow(specs = specs)
            }
        }
        rule.onNodeWithContentDescription("来源：QQ 音乐、酷狗音乐").assertIsDisplayed()
        rule.onNodeWithContentDescription("本地").assertIsDisplayed()
    }
}
