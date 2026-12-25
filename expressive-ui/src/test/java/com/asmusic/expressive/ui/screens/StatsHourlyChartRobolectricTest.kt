package com.asmusic.expressive.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.design.ExpressiveTheme
import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.UiPreferences
import com.asmusic.expressive.ui.port.fakePorts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
class StatsHourlyChartRobolectricTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun hourlyBarTargetRatioHidesZeroAndKeepsSmallPositiveBarsVisible() {
        assertEquals(0f, hourlyBarTargetRatio(0, 10), 0f)
        assertEquals(0f, hourlyBarTargetRatio(-1, 10), 0f)
        assertEquals(0f, hourlyBarTargetRatio(5, 0), 0f)
        assertEquals(1f, hourlyBarTargetRatio(10, 10), 0f)
        assertEquals(0.06f, hourlyBarTargetRatio(1, 100), 0f)
        assertEquals(0.5f, hourlyBarTargetRatio(5, 10), 0f)
    }

    @Test
    fun statsScreenRendersHourlyBarChartWithSummaryAndAxisLabels() {
        val controller =
            AppController(fakePorts(FakeMusicState()), CoroutineScope(Dispatchers.Unconfined))
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ExpressiveTheme(preferences = UiPreferences(), systemMotionReduced = true) {
                StatsScreen(controller, controller.state.value)
            }
        }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText("收听时段").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("收听时段柱状图，峰值出现在 08:00").assertIsDisplayed()
        rule.onNodeWithText("0 点").assertIsDisplayed()
        rule.onNodeWithText("24 点").assertIsDisplayed()
    }
}
