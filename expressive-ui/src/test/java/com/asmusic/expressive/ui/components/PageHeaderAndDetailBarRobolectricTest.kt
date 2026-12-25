package com.asmusic.expressive.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.ExpressiveApp
import com.asmusic.expressive.ui.design.ExpressiveSafeDrawingInsets
import com.asmusic.expressive.ui.design.ExpressiveTheme
import com.asmusic.expressive.ui.design.LocalExpressiveSafeDrawingInsets
import com.asmusic.expressive.ui.design.expressiveSafeDrawingPadding
import com.asmusic.expressive.ui.port.UiPreferences
import com.asmusic.expressive.ui.port.fakePorts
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
class PageHeaderAndDetailBarRobolectricTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun pageHeaderActionKeepsMaterialShapeFortyDpContainer() {
        var clicked = false
        rule.setContent {
            ExpressiveTheme(preferences = UiPreferences(), systemMotionReduced = true) {
                PageHeaderAction(
                    icon = Icons.Rounded.Search,
                    contentDescription = "搜索",
                    onClick = { clicked = true },
                )
            }
        }
        val bounds = rule.onNodeWithContentDescription("搜索").fetchSemanticsNode().boundsInRoot
        val expected = with(rule.density) { 40.dp.toPx() }
        assertEquals("header action should stay square", expected, bounds.width)
        assertEquals("header action should keep its 40dp container", expected, bounds.height)
        rule.onNodeWithContentDescription("搜索").performClick()
        rule.runOnIdle { assertTrue(clicked) }
    }

    @Test
    fun detailTopBarStartsImmediatelyBelowHostSafeArea() {
        rule.setContent {
            ExpressiveTheme(preferences = UiPreferences(), systemMotionReduced = true) {
                CompositionLocalProvider(
                    // Host insets are forwarded in physical pixels.
                    LocalExpressiveSafeDrawingInsets provides ExpressiveSafeDrawingInsets(0, 80, 0, 0),
                ) {
                    Box(Modifier.fillMaxSize().expressiveSafeDrawingPadding()) {
                        DetailTopBar(title = "音源脚本", onBack = {})
                    }
                }
            }
        }
        val density = rule.density
        val hostTop = 80f
        val back = rule.onNodeWithContentDescription("返回").fetchSemanticsNode().boundsInRoot
        val topSlack = back.top - hostTop
        val minSlack = with(density) { 4.dp.toPx() }
        val maxSlack = with(density) { 24.dp.toPx() }
        assertTrue(
            "detail top bar should not add another status-bar inset, slack=$topSlack",
            topSlack in minSlack..maxSlack,
        )
    }

    @Test
    fun allTopLevelTabsSharePageHeaderAction() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ExpressiveApp(ports = fakePorts(), systemMotionReduced = true)
        }
        waitForText("每日精选")
        assertHeaderActions(hasSearch = true)

        rule.onNodeWithText("发现").performClick()
        waitForText("分类歌单广场 · 按风格和心情慢慢逛")
        assertHeaderActions(hasSearch = true)

        rule.onNodeWithText("音乐库").performClick()
        waitForText("收藏、最近与这台设备上的声音")
        assertHeaderActions(hasSearch = true)

        rule.onNodeWithText("我的").performClick()
        waitForText("账号、收听记录与偏好")
        assertHeaderActions(hasSearch = false)
    }

    private fun assertHeaderActions(hasSearch: Boolean) {
        val density = rule.density
        val expected = with(density) { 40.dp.toPx() }
        val refresh =
            rule
                .onNodeWithContentDescription("刷新")
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
        assertEquals("刷新 action keeps the 40dp container", expected, refresh.width)
        assertEquals("刷新 action keeps the 40dp container", expected, refresh.height)
        if (hasSearch) {
            val search =
                rule
                    .onNodeWithContentDescription("搜索")
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .boundsInRoot
            assertEquals("搜索 action keeps the 40dp container", expected, search.width)
            assertEquals("搜索 action keeps the 40dp container", expected, search.height)
            assertTrue("search should sit left of refresh", search.left < refresh.left)
            val expectedGap = with(density) { 2.dp.toPx() }
            assertEquals(
                "header actions should use the same 2dp gap as the player's top-right controls",
                expectedGap,
                refresh.left - search.right,
                0.5f,
            )
        }
    }

    private fun waitForText(text: String) {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
