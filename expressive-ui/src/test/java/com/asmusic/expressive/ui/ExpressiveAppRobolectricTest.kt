package com.asmusic.expressive.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.port.ArtworkPort
import com.asmusic.expressive.ui.port.CatalogPort
import com.asmusic.expressive.ui.port.CoverColorModeUi
import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.MotionModeUi
import com.asmusic.expressive.ui.port.MusicPorts
import com.asmusic.expressive.ui.port.PlayModeUi
import com.asmusic.expressive.ui.port.ThemeModeUi
import com.asmusic.expressive.ui.port.TodayUi
import com.asmusic.expressive.ui.port.UiPreferences
import com.asmusic.expressive.ui.port.fakePorts
import com.asmusic.expressive.ui.registry.PlaylistOriginIds
import com.asmusic.expressive.ui.screens.quickHeroIdForPlaylist
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class ExpressiveAppRobolectricTest {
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
        // Scrolling animations need the clock; these settled screens have no looping indicators.
        rule.mainClock.autoAdvance = true
        val node = rule.onNodeWithText(text)
        node.performScrollTo()
        // Content now renders underneath the floating dock/navigation overlay; performScrollTo
        // only guarantees viewport visibility, so dispatch the row's own click action instead of
        // a raw touch that could land on the floating bar drawn above the list's last row.
        node.performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.autoAdvance = false
    }

    private fun waitForDescription(description: String) {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun assertBubbleKeepsFullSize(host: String) {
        val expected = with(rule.density) { 112.dp.roundToPx() }
        val bubble = rule.onNodeWithTag("scrub-time-bubble", useUnmergedTree = true).fetchSemanticsNode()
        assertEquals("$host bubble width should stay 112dp", expected, bubble.size.width)
        assertEquals("$host bubble height should stay 112dp", expected, bubble.size.height)
    }

    @Test
    fun dailyHeroOpensItsPlaylistWithoutDuplicateTrackList() {
        mount(fakePorts())
        waitForText("每日精选")

        assertTrue(rule.onAllNodesWithText("今日歌曲").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithContentDescription("查看歌单").performClick()
        waitForText("歌曲 · 6")
        waitForText("播放全部")
        rule.onNodeWithText("每日精选").assertExists()
    }

    @Test
    fun tabsSwitchBetweenCoreScreens() {
        mount(fakePorts())
        waitForText("每日精选")

        rule.onNodeWithText("发现").performClick()
        waitForText("分类歌单广场 · 按风格和心情慢慢逛")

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
        rule.onNodeWithContentDescription("拖动《夜航信号》调整顺序").assertExists()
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
    fun miniPlayerShowsLyricsTranslationWithSwitches() {
        val seed =
            FakeMusicState().apply {
                preferences.value = preferences.value.copy(showMiniLyrics = true)
            }
        val ports = fakePorts(seed)
        mount(ports)
        waitForText("每日精选")

        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        waitForText("（示例歌词，仅用于版式预览）")
        waitForText("示例译文：仅用于版式预览")
        val firstKey =
            seed.session.value.current
                ?.key
        rule.onNodeWithContentDescription("下一首").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.session.value.current
                ?.key != firstKey
        }
        rule.onNodeWithContentDescription("上一首").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.session.value.current
                ?.key == firstKey
        }
        waitForText("（示例歌词，仅用于版式预览）")
        waitForText("示例译文：仅用于版式预览")

        ports.player.seekTo(8_000L)
        waitForText("夜航信号，沿着灯光慢慢展开")
        waitForText("沿着灯光慢慢展开，直到下一站")

        rule.runOnIdle { seed.preferences.value = seed.preferences.value.copy(showTranslation = false) }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText("示例译文：仅用于版式预览").fetchSemanticsNodes().isEmpty()
        }

        rule.onNodeWithText("我的").performClick()
        waitForText("账号与登录")
        scrollAndClick("设置")
        waitForText("设置")
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("底部播放栏歌词"))
        rule.onNodeWithContentDescription("底部播放栏歌词").performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.autoAdvance = false
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            !seed.preferences.value.showMiniLyrics
        }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText("（示例歌词，仅用于版式预览）").fetchSemanticsNodes().isEmpty()
        }
        rule.runOnIdle { assertFalse(seed.preferences.value.showMiniLyrics) }
        ports.settings.setShowMiniLyrics(true)
        rule.runOnIdle { assertTrue(seed.preferences.value.showMiniLyrics) }
    }

    @Test
    fun searchSubmitsAndShowsResults() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")

        rule.onAllNodesWithContentDescription("搜索").onFirst().performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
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
    fun scriptsImportEnableAndDelete() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")

        rule.onNodeWithText("我的").performClick()
        waitForText("音源脚本")
        scrollAndClick("音源脚本")
        waitForText("还没有音源脚本。可以从文件、HTTPS 链接或下方内置音源导入。")

        scrollAndClick("选择 .js 文件")
        rule.runOnIdle { assertEquals(1, seed.scriptPickerOpened) }

        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("script-url-input"))
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("script-url-input").performTextInput("https://example.com/test.js")
        rule.onNodeWithText("导入链接").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("Test")
        waitForText("1.0.0 · 已停用")
        rule.runOnIdle {
            val script = seed.scripts.value.single()
            assertEquals(1, seed.scripts.value.size)
            assertFalse(script.enabled)
        }

        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("启用"))
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("启用").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("1.0.0 · 已启用")
        rule.runOnIdle {
            val script = seed.scripts.value.single()
            assertTrue(script.enabled)
        }

        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("删除"))
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("删除").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("删除音源脚本？")
        rule.onAllNodesWithText("删除").onLast().performClick()
        waitForText("还没有音源脚本。可以从文件、HTTPS 链接或下方内置音源导入。")
        rule.runOnIdle { assertTrue(seed.scripts.value.isEmpty()) }
    }

    @Test
    fun scriptsCatalogImportAndUninstall() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")

        rule.onNodeWithText("我的").performClick()
        waitForText("音源脚本")
        scrollAndClick("音源脚本")
        waitForText("还没有音源脚本。可以从文件、HTTPS 链接或下方内置音源导入。")

        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("DemoSource"))
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("导入").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("已安装 v1.0.0 · 已停用")
        rule.runOnIdle {
            val script = seed.scripts.value.single()
            assertEquals("demo-source", script.catalogId)
            assertFalse(script.enabled)
        }

        rule.onNodeWithText("卸载").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("未安装")
        rule.runOnIdle { assertTrue(seed.scripts.value.isEmpty()) }
    }

    @Test
    fun settingsShowsScriptsAndSelfCheckEntries() {
        mount(fakePorts())
        waitForText("每日精选")

        rule.onNodeWithText("我的").performClick()
        waitForText("音源脚本")
        scrollAndClick("设置")
        waitForText("设置")

        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("自检与修复"))
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("自检与修复").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("诊断与修复")
        waitForText("播放内核")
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

        scrollAndClick("仅播放页")
        rule.runOnIdle { assertEquals(CoverColorModeUi.PlayerOnly, seed.preferences.value.coverColorMode) }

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

    @Test
    @Config(qualifiers = "w700dp-h900dp-mdpi")
    fun mediumWindowPutsNavigationOnARail() {
        mount(fakePorts())
        waitForText("每日精选")
        val bounds = rule.onNodeWithText("发现").fetchSemanticsNode().boundsInRoot
        assertTrue("expected rail placement, got $bounds", bounds.right < 160f)
    }

    @Test
    @Config(qualifiers = "w840dp-h900dp-mdpi")
    fun expandedWindowOpensPlayerWithoutCrashing() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        val bounds = rule.onNodeWithText("发现").fetchSemanticsNode().boundsInRoot
        assertTrue("expected expanded rail placement, got $bounds", bounds.right < 160f)

        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        rule.onAllNodesWithText("夜航信号").onLast().performSemanticsAction(SemanticsActions.OnClick)
        waitForText("正在播放")
        rule.onNodeWithContentDescription("收起播放页").assertIsDisplayed()
        rule.onNodeWithText("每日精选").assertIsDisplayed()

        rule.onAllNodesWithContentDescription("播放队列").onFirst().performClick()
        waitForText("切换播放模式")
        rule.onNodeWithContentDescription("关闭播放队列").assertIsDisplayed()
        rule.onNodeWithContentDescription("关闭播放队列").performClick()
        waitForText("正在播放")
    }

    @Test
    @Config(qualifiers = "w700dp-h900dp-mdpi")
    fun mediumDetailShowsHeroBesideTrackList() {
        mount(fakePorts())
        waitForText("每日精选")
        rule.onNodeWithText("发现").performClick()
        waitForText("分类歌单广场 · 按风格和心情慢慢逛")
        waitForText("每日推荐")
        rule.onNodeWithText("每日推荐").performClick()
        waitForText("歌曲 · 6")
        rule.mainClock.advanceTimeBy(600)
        val hero = rule.onNodeWithText("每日推荐").fetchSemanticsNode().boundsInRoot
        val header = rule.onNodeWithText("歌曲 · 6").fetchSemanticsNode().boundsInRoot
        assertTrue("expected hero left of tracks, hero=$hero header=$header", hero.right < header.left)
        rule.onNodeWithText("播放全部").assertIsDisplayed()
    }

    @Test
    fun recentSearchPillsUseExpressiveToggleStyleAndRemove() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onAllNodesWithContentDescription("搜索").onFirst().performClick()
        waitForText("最近搜索")
        waitForText("夜航")
        waitForText("合成器")
        waitForText("雨天")

        val removePill = rule.onNodeWithContentDescription("移除 雨天")
        removePill.assertIsDisplayed()
        // 与选项组同款药丸高度 40dp，删除入口仍保留独立 48dp 触控目标。
        removePill.assertTouchWidthIsEqualTo(48.dp)
        removePill.assertTouchHeightIsEqualTo(48.dp)
        removePill.performClick()
        rule.waitForIdle()
        assertEquals(listOf("夜航", "合成器"), seed.preferences.value.searchHistory)

        // 整个药丸仍可直接发起搜索并刷新最近搜索顺序。
        rule.onNodeWithText("夜航").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("林间电台 · 夜航")
        assertEquals(listOf("夜航", "合成器"), seed.preferences.value.searchHistory)
    }

    @Test
    fun recentSearchPillBurstsBeforeRemovingWhenMotionEnabled() {
        val seed = FakeMusicState()
        rule.mainClock.autoAdvance = false
        rule.setContent { ExpressiveApp(ports = fakePorts(seed), systemMotionReduced = false) }
        waitForText("每日精选")
        rule.onAllNodesWithContentDescription("搜索").onFirst().performClick()
        waitForText("最近搜索")
        waitForText("雨天")

        rule.onNodeWithContentDescription("移除 雨天").performClick()
        rule.mainClock.advanceTimeBy(80)
        // 泡泡还在充气/破裂动画中：条目尚未消失，记录也未提前删除。
        rule.onNodeWithContentDescription("移除 雨天").assertExists()
        assertEquals(listOf("夜航", "合成器", "雨天"), seed.preferences.value.searchHistory)

        rule.mainClock.advanceTimeBy(420)
        rule.waitForIdle()
        rule.onAllNodesWithContentDescription("移除 雨天").assertCountEquals(0)
        assertEquals(listOf("夜航", "合成器"), seed.preferences.value.searchHistory)
    }

    @Test
    fun typingDebouncesSearchWithoutManualSubmit() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onAllNodesWithContentDescription("搜索").onFirst().performClick()
        rule.waitUntil(timeoutMillis = 8_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNode(hasSetTextAction()).performTextInput("慢速")
        waitForText("慢速环线")
        assertEquals(listOf("夜航", "合成器", "雨天"), seed.preferences.value.searchHistory)
    }

    @Test
    @Config(qualifiers = "ar-rXA-ldrtl-w411dp-h891dp-560dpi")
    fun rtlLayoutStillNavigatesCoreScreens() {
        mount(fakePorts())
        waitForText("每日精选")
        rule.onNodeWithText("发现").performClick()
        waitForText("分类歌单广场 · 按风格和心情慢慢逛")
        rule.onNodeWithText("音乐库").performClick()
        waitForText("收藏、最近与这台设备上的声音")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-560dpi", fontScale = 2.0f)
    fun twoHundredPercentFontKeepsHomeAndPlayerUsable() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithContentDescription("随机").assertIsDisplayed()
        rule.onNodeWithText("播放 6 首").assertIsDisplayed()
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        rule.onAllNodesWithText("夜航信号").onLast().performSemanticsAction(SemanticsActions.OnClick)
        waitForText("正在播放")
        rule.onNodeWithContentDescription("收起播放页").assertIsDisplayed()
    }

    @Test
    fun homeShowsDailyCardWithoutHeartModeCard() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("每日精选").assertIsDisplayed()
        rule.onNodeWithText("播放 6 首").assertIsDisplayed()
        assertTrue(
            "heart-mode card should be temporarily hidden from Home",
            rule.onAllNodesWithText("心动模式").fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "heart-mode card action should be absent from Home",
            rule.onAllNodesWithContentDescription("开启心动模式").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun pendantPullOpensHeartModePageAndCloseDismissesIt() {
        mount(fakePorts())
        waitForText("每日精选")
        val pendant = rule.onNodeWithContentDescription("心动模式挂件")
        pendant.assertIsDisplayed()

        pendant.performTouchInput {
            down(center)
            // Pull farther than half the 891dp test screen height to cross the trigger distance.
            repeat(30) {
                advanceEventTime(24)
                moveBy(Offset(0f, 50f))
            }
            up()
        }
        waitForText("开启心动")

        rule.onNodeWithContentDescription("收起心动模式").performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText("开启心动").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithContentDescription("心动模式挂件").assertIsDisplayed()
    }

    @Test
    fun heartModePageSingleButtonTogglesHeartModeWithoutSecondaryExitText() {
        mount(fakePorts())
        waitForText("每日精选")
        rule.onNodeWithContentDescription("心动模式挂件").performTouchInput {
            down(center)
            repeat(30) {
                advanceEventTime(24)
                moveBy(Offset(0f, 50f))
            }
            up()
        }
        waitForText("开启心动")
        assertTrue(
            "inactive heart page should not show a separate exit action",
            rule.onAllNodesWithText("退出心动模式").fetchSemanticsNodes().isEmpty(),
        )

        rule.onNodeWithText("开启心动").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("退出心动模式")
        assertTrue(
            "active heart page should replace the start button instead of adding another one",
            rule.onAllNodesWithText("开启心动").fetchSemanticsNodes().isEmpty(),
        )
        assertEquals(1, rule.onAllNodesWithText("退出心动模式").fetchSemanticsNodes().size)

        rule.onNodeWithText("退出心动模式").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("开启心动")
        assertTrue(
            "after stopping heart mode the page should only offer the start button again",
            rule.onAllNodesWithText("退出心动模式").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun heartPageShowsQuickHeroStripBetweenCapsuleChromeAndCover() {
        mount(fakePorts())
        waitForText("每日精选")
        rule.onNodeWithContentDescription("心动模式挂件").performTouchInput {
            down(center)
            repeat(30) {
                advanceEventTime(24)
                moveBy(Offset(0f, 50f))
            }
            up()
        }
        waitForText("开启心动")

        rule.onNodeWithTag("heart-page-capsule").assertIsDisplayed()
        rule.onNodeWithTag("quick-hero-strip").assertIsDisplayed()
        rule.onNodeWithContentDescription("心动模式，第 1 项，共 1 项").assertIsDisplayed()

        val capsuleBounds = rule.onNodeWithTag("heart-page-capsule").getBoundsInRoot()
        val stripBounds = rule.onNodeWithTag("quick-hero-strip").getBoundsInRoot()
        val artworkBounds = rule.onNodeWithTag("heart-hero-artwork").getBoundsInRoot()
        assertTrue(
            "hero strip should sit below the top capsule, capsule=${capsuleBounds.bottom} strip=${stripBounds.top}",
            capsuleBounds.bottom <= stripBounds.top,
        )
        assertTrue(
            "hero strip should sit above the cover, strip=${stripBounds.bottom} cover=${artworkBounds.top}",
            stripBounds.bottom <= artworkBounds.top,
        )
        val gap = artworkBounds.top - stripBounds.bottom
        assertTrue(
            "hero strip should keep a clear gap above the cover, gap=$gap",
            gap >= 24.dp,
        )
    }

    @Test
    fun heartHeroAddCardOpensPersonalPlaylistPickerAndAddsReadOnlyPlaylistPage() {
        val seed = FakeMusicState()
        seed.addOnlinePlaylist(name = "深夜网易云", tracks = seed.tracks.take(2).toMutableList())
        seed.addLocalPlaylist(
            name = "跑步BPM",
            originId = PlaylistOriginIds.FOLDER,
            tracks = seed.tracks.take(2).toMutableList(),
        )
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithContentDescription("心动模式挂件").performTouchInput {
            down(center)
            repeat(30) {
                advanceEventTime(24)
                moveBy(Offset(0f, 50f))
            }
            up()
        }
        waitForText("开启心动")

        rule.onNodeWithContentDescription("添加自定义模块").assertIsDisplayed().performClick()
        waitForText("添加个人歌单")
        waitForText("本地收藏")
        waitForText("深夜网易云")
        waitForText("跑步BPM")
        waitForText("2 首歌曲 · 文件夹歌单")
        rule.onNodeWithText("本地收藏").performSemanticsAction(SemanticsActions.OnClick)

        waitForText("随机播放")
        rule.onNodeWithTag("heart-page-capsule").assertTextContains("本地收藏")
        rule.onNodeWithContentDescription("本地收藏，第 2 项，共 2 项").assertIsSelected()
        assertEquals(listOf("local:9001"), seed.preferences.value.heartPageHeroPlaylistKeys)
        assertEquals(
            "adding a hero should select it and remember the selection",
            quickHeroIdForPlaylist(seed.localPlaylists.first().toUi()),
            seed.preferences.value.heartPageHeroSelectedId,
        )

        val inPlaylistBody = hasAnyAncestor(hasTestTag("heart-hero-playlist-body"))
        rule.onNode(hasText("播放全部") and inPlaylistBody).assertExists()
        rule.onNode(hasText("随机播放") and inPlaylistBody).assertExists()
        rule.onNode(hasText("夜航信号") and inPlaylistBody).assertExists()
        rule.onNode(hasText("慢速环线") and inPlaylistBody).assertExists()
        rule.onNode(hasText("雨停之前") and inPlaylistBody).assertExists()
        assertTrue(
            "playlist hero must not show a download button",
            rule.onAllNodes(hasText("下载") and inPlaylistBody).fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "playlist hero must not show edit actions",
            rule.onAllNodes(hasText("重命名") and inPlaylistBody).fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "playlist hero must not show delete actions",
            rule.onAllNodes(hasText("删除") and inPlaylistBody).fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "playlist hero track rows must not expose the more-actions menu",
            rule
                .onAllNodes(
                    hasContentDescription("更多操作", substring = true) and inPlaylistBody,
                ).fetchSemanticsNodes()
                .isEmpty(),
        )

        rule.onNode(hasText("播放全部") and inPlaylistBody).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(
            "夜航信号",
            seed.session.value.current
                ?.title,
        )
        assertEquals(3, seed.session.value.queue.size)

        rule.onNode(hasText("随机播放") and inPlaylistBody).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(3, seed.session.value.queue.size)
        assertNotNull(seed.session.value.current)
    }

    @Test
    fun savedOnlinePlaylistHeroRestoresSwitchesCapsuleAndReturnsToHeartHero() {
        val seed = FakeMusicState()
        val online =
            seed.addOnlinePlaylist(
                name = "通勤在线歌单",
                tracks =
                    seed.tracks
                        .drop(1)
                        .take(2)
                        .toMutableList(),
            )
        seed.preferences.value =
            seed.preferences.value.copy(heartPageHeroPlaylistKeys = listOf(online.toUi().stableKey))
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithContentDescription("心动模式挂件").performTouchInput {
            down(center)
            repeat(30) {
                advanceEventTime(24)
                moveBy(Offset(0f, 50f))
            }
            up()
        }
        waitForText("开启心动")

        rule.onNodeWithTag("heart-page-capsule").assertTextContains("心动模式")
        rule.onNodeWithContentDescription("通勤在线歌单，第 2 项，共 2 项").assertIsDisplayed()

        rule.onNodeWithContentDescription("通勤在线歌单，第 2 项，共 2 项").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("随机播放")
        rule.onNodeWithTag("heart-page-capsule").assertTextContains("通勤在线歌单")
        rule.onNodeWithContentDescription("通勤在线歌单，第 2 项，共 2 项").assertIsSelected()
        val inPlaylistBody = hasAnyAncestor(hasTestTag("heart-hero-playlist-body"))
        rule.onNode(hasText("慢速环线") and inPlaylistBody).assertExists()
        rule.onNode(hasText("雨停之前") and inPlaylistBody).assertExists()

        rule.onNode(hasText("随机播放") and inPlaylistBody).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(2, seed.session.value.queue.size)

        rule.onNodeWithContentDescription("心动模式，第 1 项，共 2 项").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("开启心动")
        rule.onNodeWithTag("heart-page-capsule").assertTextContains("心动模式")
    }

    @Test
    fun selectedPlaylistHeroPersistsAfterClosingAndReopeningPage() {
        val seed = FakeMusicState()
        val online =
            seed.addOnlinePlaylist(
                name = "通勤在线歌单",
                tracks =
                    seed.tracks
                        .drop(1)
                        .take(2)
                        .toMutableList(),
            )
        seed.preferences.value =
            seed.preferences.value.copy(heartPageHeroPlaylistKeys = listOf(online.toUi().stableKey))
        val heroId = quickHeroIdForPlaylist(online.toUi())
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithContentDescription("心动模式挂件").performTouchInput {
            down(center)
            repeat(30) {
                advanceEventTime(24)
                moveBy(Offset(0f, 50f))
            }
            up()
        }
        waitForText("开启心动")

        rule.onNodeWithContentDescription("通勤在线歌单，第 2 项，共 2 项").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("随机播放")
        rule.onNodeWithTag("heart-page-capsule").assertTextContains("通勤在线歌单")
        assertEquals(heroId, seed.preferences.value.heartPageHeroSelectedId)

        rule.onNodeWithContentDescription("收起心动模式").performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithContentDescription("收起心动模式").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithContentDescription("心动模式挂件").assertIsDisplayed()

        rule.onNodeWithContentDescription("心动模式挂件").performTouchInput {
            down(center)
            repeat(30) {
                advanceEventTime(24)
                moveBy(Offset(0f, 50f))
            }
            up()
        }
        waitForText("随机播放")
        rule.onNodeWithTag("heart-page-capsule").assertTextContains("通勤在线歌单")
        rule.onNodeWithContentDescription("通勤在线歌单，第 2 项，共 2 项").assertIsSelected()
    }

    @Test
    fun invalidSavedHeroSelectionFallsBackToHeartModeAndPersistsDefault() {
        val seed = FakeMusicState()
        seed.preferences.value =
            seed.preferences.value.copy(heartPageHeroSelectedId = "playlist-hero:local:missing")
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithContentDescription("心动模式挂件").performTouchInput {
            down(center)
            repeat(30) {
                advanceEventTime(24)
                moveBy(Offset(0f, 50f))
            }
            up()
        }
        waitForText("开启心动")
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.preferences.value.heartPageHeroSelectedId == "heart"
        }
        rule.onNodeWithTag("heart-page-capsule").assertTextContains("心动模式")
    }

    @Test
    fun heartHeroLongPressOpensManageDialogReordersAndRemovesCustomHeroes() {
        val seed = FakeMusicState()
        val local = seed.localPlaylists.first().toUi()
        val online =
            seed
                .addOnlinePlaylist(
                    name = "深夜网易云",
                    tracks = seed.tracks.take(2).toMutableList(),
                ).toUi()
        val folder =
            seed
                .addLocalPlaylist(
                    name = "跑步BPM",
                    originId = PlaylistOriginIds.FOLDER,
                    tracks = seed.tracks.take(1).toMutableList(),
                ).toUi()
        seed.preferences.value =
            seed.preferences.value.copy(
                heartPageHeroPlaylistKeys = listOf(local.stableKey, online.stableKey, folder.stableKey),
            )
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithContentDescription("心动模式挂件").performTouchInput {
            down(center)
            repeat(30) {
                advanceEventTime(24)
                moveBy(Offset(0f, 50f))
            }
            up()
        }
        waitForText("开启心动")

        rule.onNodeWithContentDescription("本地收藏，第 2 项，共 4 项").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("随机播放")
        rule.onNodeWithTag("heart-page-capsule").assertTextContains("本地收藏")
        assertEquals(quickHeroIdForPlaylist(local), seed.preferences.value.heartPageHeroSelectedId)

        rule.onNodeWithContentDescription("本地收藏，第 2 项，共 4 项").performSemanticsAction(SemanticsActions.OnLongClick)
        waitForText("管理自定义模块")
        rule.onNodeWithContentDescription("上移「本地收藏」").assertIsNotEnabled()
        rule.onNodeWithContentDescription("下移「本地收藏」").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.preferences.value.heartPageHeroPlaylistKeys == listOf(online.stableKey, local.stableKey, folder.stableKey)
        }
        waitForDescription("本地收藏，第 3 项，共 4 项")
        rule.onNodeWithContentDescription("本地收藏，第 3 项，共 4 项").assertIsSelected()

        rule.onNodeWithContentDescription("移除「本地收藏」").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.preferences.value.heartPageHeroPlaylistKeys == listOf(online.stableKey, folder.stableKey)
        }
        waitForText("开启心动")
        rule.onNodeWithTag("heart-page-capsule").assertTextContains("心动模式")
        assertEquals(
            "removing the selected hero should fall back to heart mode and persist it",
            "heart",
            seed.preferences.value.heartPageHeroSelectedId,
        )

        rule.onNodeWithContentDescription("移除「深夜网易云」").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.preferences.value.heartPageHeroPlaylistKeys == listOf(folder.stableKey)
        }
        waitForDescription("跑步BPM，第 2 项，共 2 项")

        rule.onNodeWithText("完成").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithContentDescription("移除「跑步BPM」").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun discoverShowsCategorySquareAndSwitchesCategory() {
        mount(fakePorts())
        waitForText("每日精选")
        rule.onNodeWithText("发现").performClick()
        waitForText("分类歌单广场 · 按风格和心情慢慢逛")
        waitForText("全部")
        waitForText("每日推荐")

        scrollAndClick("华语")
        waitForText("华语 · 每日推荐")
    }

    @Test
    fun discoverCategoryRowScrollsHorizontallyWithEqualPillWidths() {
        mount(fakePorts())
        waitForText("每日精选")
        rule.onNodeWithText("发现").performClick()
        waitForText("分类歌单广场 · 按风格和心情慢慢逛")
        waitForText("全部")

        val first = rule.onNodeWithText("全部").fetchSemanticsNode()
        val labels = listOf("全部", "华语", "流行", "摇滚", "民谣", "粤语")
        labels.forEach { label ->
            val node = rule.onNodeWithText(label).fetchSemanticsNode()
            assertTrue(
                "$label should share the scrollable pill width, expected=${first.size.width} actual=${node.size.width}",
                kotlin.math.abs(node.size.width - first.size.width) <= 1,
            )
            assertTrue(
                "$label should stay in the single horizontal row",
                kotlin.math.abs(node.positionInRoot.y - first.positionInRoot.y) <= 1f,
            )
        }
        val last = rule.onNodeWithText("粤语").fetchSemanticsNode()
        assertTrue(
            "粤语 should be laid out further right on the scrollable row, x=${last.positionInRoot.x}",
            last.positionInRoot.x > first.positionInRoot.x + first.size.width * 10,
        )

        rule.mainClock.autoAdvance = true
        val yueyu = rule.onNodeWithText("粤语")
        yueyu.performScrollTo()
        yueyu.performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.autoAdvance = false
        waitForText("粤语 · 每日推荐")
    }

    @Test
    fun discoverCategoryPillsSqueezeNeighborsWhilePressed() {
        mount(fakePorts())
        waitForText("每日精选")
        rule.onNodeWithText("发现").performClick()
        waitForText("分类歌单广场 · 按风格和心情慢慢逛")
        waitForText("华语")

        val labels = listOf("全部", "华语", "流行", "摇滚")
        val resting =
            labels.associateWith {
                rule
                    .onNodeWithText(it)
                    .fetchSemanticsNode()
                    .size.width
            }
        val target = rule.onNodeWithText("华语")
        target.performTouchInput { down(center) }
        repeat(24) { rule.mainClock.advanceTimeBy(16) }
        val pressedWidth =
            rule
                .onNodeWithText("华语")
                .fetchSemanticsNode()
                .size.width
        val leftWidth =
            rule
                .onNodeWithText("全部")
                .fetchSemanticsNode()
                .size.width
        val rightWidth =
            rule
                .onNodeWithText("流行")
                .fetchSemanticsNode()
                .size.width
        val farWidth =
            rule
                .onNodeWithText("摇滚")
                .fetchSemanticsNode()
                .size.width
        assertTrue("pressed pill should expand: ${resting.getValue("华语")} -> $pressedWidth", pressedWidth > resting.getValue("华语") + 8)
        assertTrue("left neighbor should compress: ${resting.getValue("全部")} -> $leftWidth", leftWidth < resting.getValue("全部") - 4)
        assertTrue("right neighbor should compress: ${resting.getValue("流行")} -> $rightWidth", rightWidth < resting.getValue("流行") - 4)
        assertTrue("non-adjacent pill should keep its width", kotlin.math.abs(farWidth - resting.getValue("摇滚")) <= 1)

        target.performTouchInput { up() }
        repeat(40) { rule.mainClock.advanceTimeBy(16) }
        labels.forEach { label ->
            val settled =
                rule
                    .onNodeWithText(label)
                    .fetchSemanticsNode()
                    .size.width
            assertTrue(
                "$label should spring back to its resting width, expected=${resting.getValue(label)} actual=$settled",
                kotlin.math.abs(settled - resting.getValue(label)) <= 2,
            )
        }
    }

    @Test
    fun librarySegmentedPillsSqueezeNeighborsWhilePressed() {
        mount(fakePorts())
        waitForText("每日精选")
        rule.onNodeWithText("音乐库").performClick()
        waitForText("收藏、最近与这台设备上的声音")
        waitForText("最近")

        val labels = listOf("歌单", "最近", "本地", "下载")
        val resting =
            labels.associateWith {
                rule
                    .onNodeWithText(it)
                    .fetchSemanticsNode()
                    .size.width
            }
        val target = rule.onNodeWithText("最近")
        target.performTouchInput { down(center) }
        repeat(24) { rule.mainClock.advanceTimeBy(16) }
        val pressedWidth =
            rule
                .onNodeWithText("最近")
                .fetchSemanticsNode()
                .size.width
        val leftWidth =
            rule
                .onNodeWithText("歌单")
                .fetchSemanticsNode()
                .size.width
        val rightWidth =
            rule
                .onNodeWithText("本地")
                .fetchSemanticsNode()
                .size.width
        val farWidth =
            rule
                .onNodeWithText("下载")
                .fetchSemanticsNode()
                .size.width
        assertTrue("pressed pill should expand: ${resting.getValue("最近")} -> $pressedWidth", pressedWidth > resting.getValue("最近") + 8)
        assertTrue("left neighbor should compress: ${resting.getValue("歌单")} -> $leftWidth", leftWidth < resting.getValue("歌单") - 4)
        assertTrue("right neighbor should compress: ${resting.getValue("本地")} -> $rightWidth", rightWidth < resting.getValue("本地") - 4)
        assertTrue("non-adjacent pill should keep its width", kotlin.math.abs(farWidth - resting.getValue("下载")) <= 1)

        target.performTouchInput { up() }
        repeat(40) { rule.mainClock.advanceTimeBy(16) }
        labels.forEach { label ->
            val settled =
                rule
                    .onNodeWithText(label)
                    .fetchSemanticsNode()
                    .size.width
            assertTrue(
                "$label should spring back to its resting width, expected=${resting.getValue(label)} actual=$settled",
                kotlin.math.abs(settled - resting.getValue(label)) <= 2,
            )
        }
    }

    @Test
    fun playerToolbarOpensCommentsInsteadOfSecondLikeButton() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        rule.onAllNodesWithText("夜航信号").onLast().performSemanticsAction(SemanticsActions.OnClick)
        waitForText("正在播放")

        val addToPlaylistNodes =
            rule.onAllNodesWithContentDescription("添加到歌单").fetchSemanticsNodes().size
        assertEquals("expected only the top add-to-playlist button", 1, addToPlaylistNodes)
        assertEquals(
            "player top bar no longer exposes a like toggle",
            0,
            rule.onAllNodesWithContentDescription("喜欢").fetchSemanticsNodes().size +
                rule.onAllNodesWithContentDescription("取消喜欢").fetchSemanticsNodes().size,
        )
        rule.onNodeWithContentDescription("查看评论").performSemanticsAction(SemanticsActions.OnClick)
        waitForDescription("关闭评论")
        waitForText("这一页的版式和状态用于预览。")
        waitForText("最热")
        waitForText("最新")

        rule.onNode(hasSetTextAction()).performTextInput("测试评论")
        rule.onNodeWithContentDescription("发送评论").performClick()
        waitForText("测试评论")
    }

    @Test
    fun playerRedesignExposesHeartSkipsPlayModeAndCapsuleSeek() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        rule.onAllNodesWithText("夜航信号").onLast().performSemanticsAction(SemanticsActions.OnClick)
        waitForText("正在播放")

        val firstKey =
            seed.session.value.current
                ?.key
        rule.onAllNodesWithContentDescription("下一首").onLast().performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.session.value.current
                ?.key != firstKey
        }
        rule.onAllNodesWithContentDescription("上一首").onLast().performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.session.value.current
                ?.key == firstKey
        }

        rule.onNodeWithContentDescription("添加到歌单").assertExists()

        rule.onNodeWithContentDescription("播放模式：列表循环").performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.session.value.playMode == PlayModeUi.RepeatOne
        }
        waitForDescription("播放模式：单曲循环")

        val capsule = rule.onNodeWithContentDescription("暂停").fetchSemanticsNode()
        val rangeInfo = capsule.config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0f..1f, rangeInfo.range)
        val forward = capsule.config[SemanticsActions.CustomActions].first { it.label == "快进百分之十" }
        rule.runOnIdle { assertTrue(forward.action()) }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.progress.value.positionMs > 0L
        }
        rule.runOnIdle { assertTrue(seed.progress.value.positionMs > 0L) }
    }

    @Test
    fun paletteAndCoverFailureFallBackToThemeColors() {
        val base = fakePorts()
        val noArtwork =
            object : ArtworkPort {
                override suspend fun image(
                    url: String,
                    maxEdge: Int,
                ): ImageBitmap? = null

                override suspend fun palette(url: String): List<Int>? = throw IllegalStateException("no palette")
            }
        mount(base.copy(artwork = noArtwork))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        rule.onAllNodesWithText("夜航信号").onLast().performSemanticsAction(SemanticsActions.OnClick)
        waitForText("正在播放")
        rule.onNodeWithContentDescription("收起播放页").assertIsDisplayed()
    }

    @Test
    fun miniPlayerTapOpensPlayerWithoutTogglingPlayback() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        val bar = rule.onNodeWithContentDescription("迷你播放器")
        bar.assertIsDisplayed()
        bar.performSemanticsAction(SemanticsActions.OnClick)
        waitForText("正在播放")
        rule.runOnIdle {
            assertTrue(seed.session.value.isPlaying)
            assertNotNull(seed.session.value.current)
        }
    }

    @Test
    fun playerShapePickerUpdatesPreferenceAndDismisses() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        rule.onAllNodesWithText("夜航信号").onLast().performSemanticsAction(SemanticsActions.OnClick)
        waitForText("正在播放")

        rule.onNodeWithContentDescription("选择封面形状").performClick()
        waitForText("封面形状")
        rule.onNodeWithText("蓬松菱形").performClick()
        rule.runOnIdle { assertEquals("puffy_diamond", seed.preferences.value.playerCoverShape) }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText("封面形状").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun collapseButtonAnimatesBackToHomeWhilePlaybackContinues() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        rule.onAllNodesWithText("夜航信号").onLast().performSemanticsAction(SemanticsActions.OnClick)
        waitForText("正在播放")

        rule.onNodeWithContentDescription("收起播放页").performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText("正在播放").fetchSemanticsNodes().isEmpty()
        }
        waitForText("每日精选")
        rule.runOnIdle {
            assertNotNull(seed.session.value.current)
            assertTrue(seed.session.value.isPlaying)
        }
    }

    @Test
    fun lyricsModeSwitchPersistsAndKeepsTransportControls() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        rule.onAllNodesWithText("夜航信号").onLast().performSemanticsAction(SemanticsActions.OnClick)
        waitForText("正在播放")
        rule.onNodeWithContentDescription("查看完整歌词").performClick()
        waitForText("普通")
        waitForText("沉浸")
        rule.onNodeWithContentDescription("退出歌词页面").assertExists()
        rule.onNodeWithContentDescription("播放进度").assertExists()
        val lyricsFirstKey =
            seed.session.value.current
                ?.key
        rule.onAllNodesWithContentDescription("下一首").onLast().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.session.value.current
                ?.key != lyricsFirstKey
        }
        rule.onAllNodesWithContentDescription("上一首").onLast().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.session.value.current
                ?.key == lyricsFirstKey
        }

        rule.onNodeWithText("沉浸").performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.preferences.value.lyricsImmersive
        }
        // Immersive mode reuses the same transport controls with mono colours.
        rule.onNodeWithContentDescription("播放进度").assertExists()
        rule.onNodeWithContentDescription("上一首").assertExists()
        rule.onNodeWithContentDescription("下一首").assertExists()
        rule.onAllNodesWithContentDescription("下一首").onLast().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.session.value.current
                ?.key != lyricsFirstKey
        }
        rule.onAllNodesWithContentDescription("上一首").onLast().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.session.value.current
                ?.key == lyricsFirstKey
        }

        rule.onNodeWithContentDescription("退出歌词页面").performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText("正在播放").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithContentDescription("查看完整歌词").performClick()
        waitForText("普通")
        rule.runOnIdle { assertTrue(seed.preferences.value.lyricsImmersive) }
        rule.onNodeWithText("普通").performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            !seed.preferences.value.lyricsImmersive
        }
    }

    @Test
    fun miniPlayerLongPressHidesLayerThreeAndShowsScrubBubble() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        val bar = rule.onNodeWithContentDescription("迷你播放器")
        val normalBarHeight = bar.fetchSemanticsNode().boundsInRoot.height
        bar.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(700)

        // Layer three (title/artist/lyrics/controls) is cleared while the scrub bubble floats outside.
        waitForText("总长 3:34")
        assertBubbleKeepsFullSize("mini player")
        assertEquals(
            "long press must keep the dock at its normal height",
            normalBarHeight,
            bar.fetchSemanticsNode().boundsInRoot.height,
            0.5f,
        )
        assertTrue(
            "layer three should be hidden while scrubbing",
            rule.onAllNodesWithText("夜航信号").fetchSemanticsNodes().isEmpty(),
        )

        bar.performTouchInput { moveTo(Offset(width * 0.75f, height / 2f)) }
        rule.mainClock.advanceTimeBy(80)
        bar.performTouchInput { up() }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText("总长 3:34").fetchSemanticsNodes().isEmpty() &&
                rule.onAllNodesWithText("夜航信号").fetchSemanticsNodes().isNotEmpty()
        }
        rule.runOnIdle {
            assertTrue(
                "expected scrub seek near 25%, got ${seed.progress.value.positionMs}",
                seed.progress.value.positionMs in 45_000L..65_000L,
            )
        }
    }

    @Test
    fun playerCapsuleLongPressShowsScrubBubbleAndSeeks() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        rule.onNodeWithContentDescription("迷你播放器").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("正在播放")

        val capsule = rule.onNodeWithContentDescription("暂停")
        capsule.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(700)
        waitForText("总长 3:34")
        assertBubbleKeepsFullSize("player capsule")
        assertTrue(rule.onAllNodesWithText("夜航信号").fetchSemanticsNodes().isNotEmpty())

        capsule.performTouchInput { moveTo(Offset(width * 0.8f, height / 2f)) }
        rule.mainClock.advanceTimeBy(80)
        capsule.performTouchInput { up() }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText("总长 3:34").fetchSemanticsNodes().isEmpty()
        }
        rule.runOnIdle {
            assertTrue(
                "expected scrub seek near 80%, got ${seed.progress.value.positionMs}",
                seed.progress.value.positionMs > 150_000L,
            )
        }
    }

    @Test
    fun artistAndAlbumChipsOpenTheirDetailPages() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        rule.onNodeWithContentDescription("迷你播放器").performClick()
        waitForText("正在播放")

        rule.onNodeWithContentDescription("查看歌手：林间电台").performClick()
        waitForText("热门歌曲与相关专辑。")
        assertTrue(rule.onAllNodesWithText("正在播放").fetchSemanticsNodes().isEmpty())

        rule.onNodeWithContentDescription("迷你播放器").performClick()
        waitForText("正在播放")
        rule.onNodeWithContentDescription("查看专辑：夜航").performClick()
        waitForText("专辑简介会显示在这里。")
        assertTrue(rule.onAllNodesWithText("正在播放").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun playerStageIsCenteredBetweenCoverAndPlaybackCapsule() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        rule.onNodeWithContentDescription("迷你播放器").performClick()
        waitForText("正在播放")

        val cover = rule.onNodeWithContentDescription("夜航信号 封面").fetchSemanticsNode().boundsInRoot
        val previous = rule.onNodeWithContentDescription("上一首").fetchSemanticsNode().boundsInRoot
        val capsule = rule.onNodeWithContentDescription("暂停").fetchSemanticsNode().boundsInRoot
        val gapAbove = previous.top - cover.bottom
        val gapBelow = capsule.top - previous.bottom
        assertEquals(
            "skip/credits group should be vertically centered between cover and capsule",
            gapAbove,
            gapBelow,
            4f,
        )
        assertTrue("expected visible spacing above the stage, got $gapAbove", gapAbove > 24f)
    }

    @Test
    fun playerDownloadOpensQualitySheetAndQueuesPickedQuality() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        rule.onNodeWithContentDescription("迷你播放器").performClick()
        waitForText("正在播放")

        rule.onNodeWithContentDescription("下载歌曲").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("选择下载音质")
        waitForText("无损")
        waitForText("开始下载")
        rule.onNodeWithText("无损").performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(64)
        rule.onNodeWithText("开始下载").performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle {
            assertEquals(listOf(listOf("demo:1") to "lossless"), seed.downloadRequests)
        }
    }

    @Test
    fun defaultUiPreferencesMatchReleaseDefaults() {
        val prefs = UiPreferences()
        assertFalse(prefs.dynamicColor)
        assertEquals(CoverColorModeUi.Off, prefs.coverColorMode)
        assertEquals(MotionModeUi.Full, prefs.motionMode)
        assertEquals("exhigh", prefs.wifiQuality)
        assertEquals("exhigh", prefs.mobileQuality)
        assertEquals(1024, prefs.audioCacheLimitMb)
        assertFalse(prefs.showMiniLyrics)
        assertTrue(prefs.wordByWord)
    }

    @Test
    fun miniPlayerLongPressToleratesFingerMovementBeforeTimeout() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        val bar = rule.onNodeWithContentDescription("迷你播放器")
        bar.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(80)
        // Move sideways before the long-press timeout fires; this must not abandon the gesture.
        bar.performTouchInput { moveTo(Offset(width * 0.2f, height / 2f)) }
        rule.mainClock.advanceTimeBy(700)
        waitForText("总长 3:34")
        assertBubbleKeepsFullSize("mini player after pre-timeout movement")

        bar.performTouchInput { moveTo(Offset(width * 0.8f, height / 2f)) }
        rule.mainClock.advanceTimeBy(80)
        bar.performTouchInput { up() }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText("总长 3:34").fetchSemanticsNodes().isEmpty()
        }
        rule.runOnIdle {
            assertTrue(
                "expected scrub seek near 60%, got ${seed.progress.value.positionMs}",
                seed.progress.value.positionMs in 110_000L..145_000L,
            )
        }
    }

    @Test
    fun miniPlayerLongPressWorksAfterSwitchingTrack() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        val bar = rule.onNodeWithContentDescription("迷你播放器")
        // Start the long-lived pointerInput gesture loop before switching tracks: the stale-state
        // regression only appeared once that coroutine was already running.
        bar.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(700)
        waitForText("总长 3:34")
        bar.performTouchInput { up() }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText("总长 3:34").fetchSemanticsNodes().isEmpty()
        }
        rule.onAllNodesWithContentDescription("下一首").onFirst().performSemanticsAction(SemanticsActions.OnClick)
        waitForText("慢速环线")
        bar.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(700)
        waitForText("总长 3:58")
        assertBubbleKeepsFullSize("mini player after switching track")
        bar.performTouchInput { up() }
    }

    @Test
    @Config(qualifiers = "w840dp-h900dp-mdpi")
    fun miniPlayerLongPressWorksInWideLayout() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("播放 6 首").performClick()
        waitForDescription("暂停")
        val bar = rule.onNodeWithContentDescription("迷你播放器")
        bar.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(700)
        waitForText("总长 3:34")
        assertBubbleKeepsFullSize("wide mini player")
        bar.performTouchInput { up() }
    }

    @Test
    fun hostMessageFromPortsShowsSnackbar() {
        val base = fakePorts()
        val messages = MutableSharedFlow<String>(extraBufferCapacity = 2)
        mount(base.copy(messages = messages))
        waitForText("每日精选")

        rule.runOnIdle { messages.tryEmit("《坏文件》文件不可用，已自动跳过") }
        waitForText("《坏文件》文件不可用，已自动跳过")
    }

    @Test
    fun libraryDownloadedTabDeletesSongAfterConfirmation() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("音乐库").performClick()
        waitForText("收藏、最近与这台设备上的声音")
        rule.onNodeWithText("下载").performClick()
        waitForText("慢速环线")
        waitForDescription("删除下载：夜航信号")

        rule.onNodeWithContentDescription("删除下载：夜航信号").performClick()
        waitForText("删除已下载歌曲？")
        rule.onNodeWithText("删除").performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithContentDescription("删除下载：夜航信号").fetchSemanticsNodes().isEmpty()
        }
        rule.runOnIdle {
            assertTrue(seed.removedDownloadedKeys.contains("demo:1"))
            assertTrue(rule.onAllNodesWithContentDescription("删除下载：慢速环线").fetchSemanticsNodes().isNotEmpty())
        }
    }
}
