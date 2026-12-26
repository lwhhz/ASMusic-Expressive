package com.asmusic.expressive.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import com.asmusic.expressive.ui.port.AppUpdateCheckResultUi
import com.asmusic.expressive.ui.port.AppUpdateInfoUi
import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.MusicPorts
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
class AboutUpdateRobolectricTest {
    @get:Rule
    val rule = createComposeRule()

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

    private fun scrollAndClick(text: String) {
        rule.mainClock.autoAdvance = true
        val node = rule.onNodeWithText(text)
        node.performScrollTo()
        node.performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.autoAdvance = false
    }

    private fun openProfile(seed: FakeMusicState) {
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("我的").performClick()
        waitForText("账号与登录")
    }

    private fun openAbout(seed: FakeMusicState) {
        openProfile(seed)
        scrollAndClick("设置")
        waitForText("外观")
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("关于 Explayer"))
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("关于 Explayer").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("软件简介")
    }

    private fun scrollProfileTo(text: String) {
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text))
        rule.mainClock.autoAdvance = false
        waitForText(text)
    }

    private fun clickUpdateButton(label: String) {
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText(label).performScrollTo()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText(label).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun dismissChangelog() {
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText("关闭").performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("关闭").fetchSemanticsNodes().isEmpty()
        }
        rule.mainClock.autoAdvance = false
    }

    @Test
    fun settingsAboutEntryOpensAboutScreenWithAppInfoWithoutUpdateButton() {
        openAbout(FakeMusicState())

        assertTrue(rule.onAllNodesWithText("Explayer").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("Material 3 Expressive 音乐播放器").fetchSemanticsNodes().isNotEmpty())
        waitForText("技术栈")
        waitForText("设计规范")
        waitForText("参考项目")
        assertTrue(rule.onAllNodesWithText("点击检查更新").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun profileShowsStandaloneUpdateControlBelowSettingsEntry() {
        openProfile(FakeMusicState())

        scrollProfileTo("点击检查更新")
        assertTrue(rule.onAllNodesWithText("点击检查更新").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("当前版本").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("preview").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun checkUpdateWhenUpToDateShowsCurrentVersionChangelog() {
        val seed = FakeMusicState()
        seed.updateCheckResult =
            AppUpdateCheckResultUi.UpToDate(
                versionName = "1.4.5",
                releaseNotes = "当前版本更新日志：修复本地歌曲内嵌封面与播放稳定性。",
            )
        openProfile(seed)
        scrollProfileTo("点击检查更新")

        clickUpdateButton("点击检查更新")
        waitForText("更新日志")
        waitForText("当前版本 1.4.5")
        waitForText("当前版本更新日志：修复本地歌曲内嵌封面与播放稳定性。")
        assertEquals(1, seed.updateCheckCalls)

        dismissChangelog()
        waitForText("已是最新 · 重新检查")
    }

    @Test
    fun availableUpdateShowsNewVersionChangelogThenDownloads() {
        val seed = FakeMusicState()
        val info =
            AppUpdateInfoUi(
                versionName = "1.4.2",
                tagName = "v1.4.2",
                releaseNotes = "新版本更新日志：新增更新日志弹窗与下载进度优化。",
                assetName = "Explayer-1.4.2-arm64.apk",
                downloadUrl = "https://example.com/Explayer-1.4.2-arm64.apk",
                sizeBytes = 1000L,
            )
        seed.updateCheckResult = AppUpdateCheckResultUi.Available(info)
        openProfile(seed)
        scrollProfileTo("点击检查更新")

        clickUpdateButton("点击检查更新")
        waitForText("更新日志")
        waitForText("新版本 1.4.2")
        waitForText("新版本更新日志：新增更新日志弹窗与下载进度优化。")
        assertTrue(seed.updateDownloadRequests.isEmpty())
        dismissChangelog()

        waitForText("发现 1.4.2 · 点击下载")
        clickUpdateButton("发现 1.4.2 · 点击下载")
        waitForText("正在下载 0%")
        assertEquals(listOf(info), seed.updateDownloadRequests)

        seed.updateState.value =
            seed.updateState.value.copy(
                downloading = true,
                downloadedBytes = 500L,
                totalBytes = 1000L,
            )
        waitForText("正在下载 50%")
        repeat(90) { rule.mainClock.advanceTimeBy(32) }
        val progressNode = rule.onNodeWithText("正在下载 50%").fetchSemanticsNode()
        val range = progressNode.config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0.5f, range.current, 0.03f)

        seed.updateState.value =
            seed.updateState.value.copy(
                downloading = false,
                downloadedBytes = 1000L,
                totalBytes = 1000L,
                installRequested = true,
            )
        waitForText("下载完成 · 点击安装")
        rule.onNodeWithText("下载完成 · 点击安装").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, seed.updateInstallRequests)
    }
}
