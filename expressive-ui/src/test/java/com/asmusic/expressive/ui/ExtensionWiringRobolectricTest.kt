package com.asmusic.expressive.ui

import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.asmusic.expressive.ui.port.fakePorts
import com.asmusic.expressive.ui.registry.ExpressiveRegistries
import com.asmusic.expressive.ui.registry.LibrarySectionSpec
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-560dpi")
class ExtensionWiringRobolectricTest {
    @get:Rule
    val rule = createComposeRule()

    private fun waitForText(text: String) {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun mount(registries: ExpressiveRegistries) {
        rule.mainClock.autoAdvance = false
        rule.setContent { ExpressiveApp(ports = fakePorts(), systemMotionReduced = true, registries = registries) }
    }

    private fun scrollAndClick(text: String) {
        rule.mainClock.autoAdvance = true
        val node = rule.onNodeWithText(text)
        node.performScrollTo()
        node.performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.autoAdvance = false
    }

    @Test
    fun injectedDestinationBuilderReplacesCentralRouteBranch() {
        val registries =
            buildExpressiveRegistries().apply {
                destinations.register<AppRoute.Settings> { _, _, _ -> Text("假设置页") }
            }
        mount(registries)
        waitForText("每日精选")
        rule.onNodeWithText("我的").performClick()
        waitForText("音源脚本")
        scrollAndClick("设置")
        waitForText("假设置页")
        rule.onNodeWithText("假设置页").assertIsDisplayed()
    }

    @Test
    fun newlyRegisteredLibrarySectionShowsUpWithoutChangingLibraryScreen() {
        val registries =
            buildExpressiveRegistries().apply {
                librarySections.register(
                    LibrarySectionSpec(id = "fake-section", label = "测试分区", order = 9),
                ) { _ ->
                    item(key = "fake-section-item") { Text("假分区内容") }
                }
            }
        mount(registries)
        waitForText("每日精选")
        rule.onNodeWithText("音乐库").performClick()
        waitForText("测试分区")
        rule.onNodeWithText("测试分区").performClick()
        waitForText("假分区内容")
        rule.onNodeWithText("假分区内容").assertIsDisplayed()
    }
}
