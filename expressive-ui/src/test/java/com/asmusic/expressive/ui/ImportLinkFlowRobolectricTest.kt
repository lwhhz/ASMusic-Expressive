package com.asmusic.expressive.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowPort
import com.asmusic.expressive.ui.port.ImportFlowRequest
import com.asmusic.expressive.ui.port.ImportFlowResult
import com.asmusic.expressive.ui.port.ImportFlowSpec
import com.asmusic.expressive.ui.port.ImportFlowUpdate
import com.asmusic.expressive.ui.port.ImportInputRecognitionUi
import com.asmusic.expressive.ui.port.ImportInputSpecUi
import com.asmusic.expressive.ui.port.ImportResultItemUi
import com.asmusic.expressive.ui.port.ImportResultUi
import com.asmusic.expressive.ui.port.ImportSaveRequestUi
import com.asmusic.expressive.ui.port.ImportStepStateUi
import com.asmusic.expressive.ui.port.ImportStepUi
import com.asmusic.expressive.ui.port.InteractiveImportFlowPort
import com.asmusic.expressive.ui.port.fakePorts
import kotlinx.coroutines.CompletableDeferred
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
class ImportLinkFlowRobolectricTest {
    @get:Rule
    val rule = createComposeRule()

    private inner class FakeUiImportPort :
        ImportFlowPort,
        InteractiveImportFlowPort {
        val runRequests = mutableListOf<ImportFlowRequest>()
        val saveRequests = mutableListOf<ImportSaveRequestUi>()

        var spec =
            ImportFlowSpec(
                title = "导入歌单链接",
                input =
                    ImportInputSpecUi(
                        description = "粘贴歌单分享链接，支持分享文案中的链接",
                        label = "歌单链接或分享文案",
                        placeholder = "粘贴歌单分享链接",
                        submitLabel = "解析并匹配",
                    ),
            )
        var inspect: suspend (String) -> ImportInputRecognitionUi = {
            ImportInputRecognitionUi(recognized = true, platformName = "示例音乐", playlistTitle = "夜间通勤")
        }
        var run: suspend (ImportFlowRequest, (ImportFlowUpdate) -> Unit) -> ImportFlowResult = { _, _ ->
            completedResult()
        }
        var save: suspend (ImportSaveRequestUi) -> ImportFlowResult = { request ->
            ImportFlowResult(
                phase = ImportFlowPhaseUi.Completed,
                message = "已创建歌单《${request.playlistTitle}》",
                actionLabel = "完成",
                playlistId = "9100",
            )
        }

        override fun flowSpecFor(request: ImportFlowRequest): ImportFlowSpec = spec

        override suspend fun inspectInput(
            request: ImportFlowRequest,
            text: String,
        ): ImportInputRecognitionUi = inspect(text)

        override suspend fun runImportFlow(
            request: ImportFlowRequest,
            onUpdate: (ImportFlowUpdate) -> Unit,
        ): ImportFlowResult {
            runRequests += request
            return run(request, onUpdate)
        }

        override suspend fun saveImportResult(request: ImportSaveRequestUi): ImportFlowResult {
            saveRequests += request
            return save(request)
        }
    }

    private fun completedResult(
        token: String = "result-token-ui",
        matched: List<ImportResultItemUi> =
            listOf(
                ImportResultItemUi("夜航信号", "示例歌手", "示例音乐 · 高品质"),
                ImportResultItemUi("慢速环线", "示例歌手", "示例音乐 · 标准"),
            ),
        lowConfidence: List<ImportResultItemUi> =
            listOf(ImportResultItemUi("疑似清晨", "某歌手", "相似度较低，未自动采用")),
        unmatched: List<ImportResultItemUi> =
            listOf(ImportResultItemUi("雨停之前", "未知歌手", "未找到可播歌曲")),
        message: String = "匹配完成",
    ): ImportFlowResult =
        ImportFlowResult(
            phase = ImportFlowPhaseUi.Completed,
            message = message,
            result =
                ImportResultUi(
                    token = token,
                    suggestedTitle = "夜间通勤",
                    matched = matched,
                    lowConfidence = lowConfidence,
                    unmatched = unmatched,
                    note = "示例音乐 · 原歌单 4 首",
                ),
        )

    private fun mount(ports: com.asmusic.expressive.ui.port.MusicPorts) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ExpressiveApp(
                ports = ports,
                systemMotionReduced = true,
            )
        }
    }

    private fun waitForText(text: String) {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun scrollToText(text: String) {
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text))
        rule.mainClock.autoAdvance = false
    }

    private fun scrollToAndClick(text: String) {
        scrollToText(text)
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText(text).performClick()
        rule.mainClock.autoAdvance = false
    }

    private fun openImportEntry(seed: FakeMusicState) {
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("音乐库").performClick()
        waitForText("我的歌单")
        scrollToAndClick("新建 / 添加")
        waitForText("新建 / 添加歌单")
        waitForText("导入歌单链接")
        rule.onNodeWithText("导入歌单链接").performClick()
        waitForText("解析并匹配")
    }

    @Test
    fun linkEntryShowsInputRecognitionProgressEditTitleSaveAndReturn() {
        val port = FakeUiImportPort()
        val gate = CompletableDeferred<Unit>()
        port.run = { _, onUpdate ->
            onUpdate(
                ImportFlowUpdate(
                    title = "解析链接并匹配歌曲",
                    steps =
                        listOf(
                            ImportStepUi("parse", "解析链接", ImportStepStateUi.Done),
                            ImportStepUi("match", "匹配歌曲", ImportStepStateUi.Active, "正在匹配 1 / 4…"),
                            ImportStepUi("done", "完成", ImportStepStateUi.Pending),
                        ),
                    done = 1,
                    total = 4,
                    detail = "正在匹配 1 / 4…",
                ),
            )
            gate.await()
            completedResult()
        }
        val seed = FakeMusicState()
        seed.importFlow = port
        openImportEntry(seed)

        waitForText("粘贴歌单分享链接，支持分享文案中的链接")
        val inputField = rule.onNode(hasSetTextAction())
        inputField.performTextInput("分享 https://music.example/playlist/1 给你")
        waitForText("已识别：示例音乐 · 《夜间通勤》")

        rule.onNodeWithText("解析并匹配").performClick()
        waitForText("解析链接并匹配歌曲")
        waitForText("1 · 解析链接")
        waitForText("2 · 匹配歌曲")
        waitForText("正在匹配 1 / 4…")
        waitForText("1 / 4")
        assertEquals(
            "分享 https://music.example/playlist/1 给你",
            port.runRequests.single().let { request ->
                request.arguments[com.asmusic.expressive.ui.port.ImportFlowArguments.INPUT_TEXT]
            },
        )

        gate.complete(Unit)
        waitForText("匹配结果")
        waitForText("已匹配")
        waitForText("低信度跳过")
        waitForText("未匹配")
        waitForText("夜航信号")
        waitForText("疑似清晨")
        scrollToText("雨停之前")
        waitForText("雨停之前")

        val titleField = rule.onNode(hasSetTextAction())
        titleField.assertTextContains("夜间通勤")
        titleField.performTextReplacement("通勤精选")

        scrollToAndClick("创建歌单")
        waitForText("导入完成")
        waitForText("已创建歌单《通勤精选》")
        val saveRequest = port.saveRequests.single()
        assertEquals("通勤精选", saveRequest.playlistTitle)
        assertEquals("result-token-ui", saveRequest.resultToken)

        scrollToAndClick("完成")
        waitForText("我的歌单")
        assertTrue(rule.onAllNodesWithText("匹配结果").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun parseErrorStaysOnInputKeepsTextAndAllowsResubmit() {
        val port = FakeUiImportPort()
        port.inspect = { ImportInputRecognitionUi() }
        port.run = { _, _ ->
            ImportFlowResult(
                phase = ImportFlowPhaseUi.Failed,
                message = "链接无法解析",
                inputError = "链接无法解析，请检查后重试",
            )
        }
        val seed = FakeMusicState()
        seed.importFlow = port
        openImportEntry(seed)

        val inputField = rule.onNode(hasSetTextAction())
        inputField.performTextInput("https://bad.example/playlist/1")
        waitForText("未识别链接")
        rule.onNodeWithText("解析并匹配").performClick()

        waitForText("链接无法解析，请检查后重试")
        waitForText("解析并匹配")
        val errorField = rule.onNode(hasSetTextAction())
        errorField.assertTextContains("https://bad.example/playlist/1")
        errorField.assertIsFocused()
        assertEquals(
            "链接无法解析，请检查后重试",
            errorField.fetchSemanticsNode().config[SemanticsProperties.Error],
        )

        port.inspect = { ImportInputRecognitionUi(recognized = true, platformName = "示例音乐", playlistTitle = "夜间通勤") }
        port.run = { _, _ -> completedResult() }
        rule.onNode(hasSetTextAction()).performTextReplacement("https://music.example/playlist/1")
        waitForText("已识别：示例音乐 · 《夜间通勤》")
        rule.onNodeWithText("解析并匹配").performClick()
        waitForText("匹配结果")
        waitForText("夜航信号")
    }

    @Test
    fun cancelDuringMatchingReturnsToInputKeepingText() {
        val port = FakeUiImportPort()
        val gate = CompletableDeferred<ImportFlowResult>()
        port.run = { _, onUpdate ->
            onUpdate(
                ImportFlowUpdate(
                    title = "解析链接并匹配歌曲",
                    steps =
                        listOf(
                            ImportStepUi("parse", "解析链接", ImportStepStateUi.Done),
                            ImportStepUi("match", "匹配歌曲", ImportStepStateUi.Active, "正在匹配 1 / 2…"),
                        ),
                    done = 1,
                    total = 2,
                    detail = "正在匹配 1 / 2…",
                ),
            )
            gate.await()
        }
        val seed = FakeMusicState()
        seed.importFlow = port
        openImportEntry(seed)

        rule.onNode(hasSetTextAction()).performTextInput("https://music.example/playlist/1")
        rule.onNodeWithText("解析并匹配").performClick()
        waitForText("正在匹配 1 / 2…")
        waitForText("取消")
        rule.onNodeWithText("取消").performClick()

        waitForText("解析并匹配")
        waitForText("已取消匹配，可修改链接后重新解析")
        rule.onNode(hasSetTextAction()).assertTextContains("https://music.example/playlist/1")
        gate.complete(completedResult())
        rule.waitForIdle()
        assertTrue("取消后不应跳到结果页", rule.onAllNodesWithText("匹配结果").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("解析并匹配").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun zeroMatchedTracksDisableCreateAndEditReturnsToInput() {
        val port = FakeUiImportPort()
        port.run = { _, _ ->
            completedResult(
                matched = emptyList(),
                lowConfidence = listOf(ImportResultItemUi("疑似清晨", "某歌手", "低信度跳过")),
                unmatched = listOf(ImportResultItemUi("雨停之前", "未知歌手", "未找到可播歌曲")),
                message = "",
            )
        }
        val seed = FakeMusicState()
        seed.importFlow = port
        openImportEntry(seed)

        rule.onNode(hasSetTextAction()).performTextInput("https://music.example/playlist/1")
        rule.onNodeWithText("解析并匹配").performClick()
        waitForText("匹配结果")
        waitForText("没有匹配到可播放的歌曲，无法创建空歌单")
        scrollToText("创建歌单")
        rule.onNodeWithText("创建歌单").assertIsNotEnabled()
        assertTrue("0 匹配不应调用保存", port.saveRequests.isEmpty())

        scrollToAndClick("修改链接")
        waitForText("解析并匹配")
        rule.onNode(hasSetTextAction()).assertTextContains("https://music.example/playlist/1")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-560dpi", fontScale = 2.0f)
    fun resultSectionsAndSaveRemainUsableAtTwoHundredPercentFont() {
        val port = FakeUiImportPort()
        val seed = FakeMusicState()
        seed.importFlow = port
        openImportEntry(seed)

        rule.onNode(hasSetTextAction()).performTextInput("https://music.example/playlist/1")
        scrollToAndClick("解析并匹配")
        waitForText("匹配结果")
        waitForText("已匹配")
        scrollToText("雨停之前")
        waitForText("雨停之前")
        scrollToText("创建歌单")
        rule.onNodeWithText("创建歌单").assertIsDisplayed()
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText("创建歌单").performClick()
        rule.mainClock.autoAdvance = false
        scrollToText("导入完成")
        waitForText("导入完成")
        waitForText("已创建歌单《夜间通勤》")
    }

    @Test
    fun customImportFlowSpecDrivesScreenTextWithoutPlatformBranches() {
        val port = FakeUiImportPort()
        port.spec =
            ImportFlowSpec(
                title = "假导入流程",
                input =
                    ImportInputSpecUi(
                        description = "来自假贡献者的说明",
                        label = "假输入框",
                        placeholder = "假占位",
                        submitLabel = "假解析",
                    ),
            )
        val seed = FakeMusicState()
        seed.importFlow = port
        mount(fakePorts(seed))
        waitForText("每日精选")
        rule.onNodeWithText("音乐库").performClick()
        waitForText("我的歌单")
        scrollToAndClick("新建 / 添加")
        waitForText("新建 / 添加歌单")
        rule.onNodeWithText("导入歌单链接").performClick()

        waitForText("假导入流程")
        waitForText("来自假贡献者的说明")
        waitForText("假输入框")
        waitForText("假解析")
    }
}
