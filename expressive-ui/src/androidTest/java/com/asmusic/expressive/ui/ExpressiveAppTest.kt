package com.asmusic.expressive.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.asmusic.expressive.ui.port.CatalogPort
import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.MotionModeUi
import com.asmusic.expressive.ui.port.MusicPorts
import com.asmusic.expressive.ui.port.ThemeModeUi
import com.asmusic.expressive.ui.port.TodayUi
import com.asmusic.expressive.ui.port.fakePorts
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ExpressiveAppTest {
    @get:Rule
    val rule = createComposeRule()

    /**
     * Loading indicators are legitimate indeterminate animations. Drive the frame clock
     * explicitly so Compose idling does not wait for an animation that is meant to loop.
     */
    private fun mount(ports: MusicPorts) {
        rule.mainClock.autoAdvance = false
        rule.setContent { ExpressiveApp(ports = ports, systemMotionReduced = true) }
    }

    private fun waitForText(text: String) {
        rule.waitUntil(timeoutMillis = 8_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun scrollAndClick(text: String) {
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText(text).performScrollTo().performClick()
        rule.mainClock.autoAdvance = false
    }

    private fun waitForDescription(description: String) {
        rule.waitUntil(timeoutMillis = 8_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun tabsSwitchBetweenCoreScreens() {
        mount(fakePorts())
        waitForText("每日精选")

        rule.onNodeWithText("发现").performClick()
        waitForText("新碟、专辑与榜单，一次逛完")

        rule.onNodeWithText("音乐库").performClick()
        waitForText("收藏、最近与这台设备上的声音")

        rule.onNodeWithText("我的").performClick()
        waitForText("账号与登录")
    }

    @Test
    fun playPauseLyricsAndQueueReorder() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")

        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        assertEquals(
            "demo:1",
            seed.session.value.current
                ?.key,
        )

        rule.onAllNodesWithText("夜航信号").onLast().performSemanticsAction(SemanticsActions.OnClick)
        waitForText("正在播放")
        rule.onNodeWithContentDescription("暂停").performClick()
        waitForDescription("播放")
        rule.onNodeWithContentDescription("播放").performClick()
        waitForDescription("暂停")

        rule.onAllNodesWithContentDescription("播放队列").onFirst().performClick()
        waitForText("切换播放模式")
        rule.onNodeWithContentDescription("下移《夜航信号》").performClick()
        rule.runOnIdle {
            assertEquals(
                "demo:1",
                seed.session.value.queue[1]
                    .key,
            )
            assertEquals(1, seed.session.value.queueIndex)
        }
        val beforeMode = seed.session.value.playMode
        rule.onNodeWithText("切换播放模式").performClick()
        rule.runOnIdle {
            assertEquals(beforeMode.next(), seed.session.value.playMode)
            assertEquals(
                "demo:1",
                seed.session.value.current
                    ?.key,
            )
        }
    }

    @Test
    fun searchSubmitsAndShowsResults() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")

        rule.onAllNodesWithContentDescription("搜索").onFirst().performClick()
        rule.waitUntil(timeoutMillis = 8_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNode(hasSetTextAction()).performTextInput("夜航")
        waitForDescription("搜索")
        rule.onNodeWithContentDescription("搜索").performClick()
        waitForText("林间电台 · 夜航")
        assertEquals(
            "夜航",
            seed.preferences.value.searchHistory
                .first(),
        )
    }

    @Test
    fun settingsPersistAppearanceAndReducedMotion() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")

        rule.onNodeWithText("我的").performClick()
        waitForText("账号与登录")
        scrollAndClick("设置")
        waitForText("浅色")

        rule.onNodeWithText("浅色").performClick()
        rule.runOnIdle { assertEquals(ThemeModeUi.Light, seed.preferences.value.themeMode) }

        scrollAndClick("减少动态")
        rule.runOnIdle { assertEquals(MotionModeUi.Reduced, seed.preferences.value.motionMode) }
    }

    @Test
    fun homeShowsReadableErrorWithRetry() {
        val base = fakePorts()
        val broken =
            base.copy(
                catalog =
                    object : CatalogPort by base.catalog {
                        override suspend fun today(): TodayUi = throw IllegalStateException("网络不可用，请稍后再试")
                    },
            )
        mount(broken)
        waitForText("网络不可用，请稍后再试")
        rule.onNodeWithText("重试").assertIsDisplayed()
    }
}
