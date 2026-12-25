package com.asmusic.expressive.ui

import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.ImportFlowArguments
import com.asmusic.expressive.ui.port.ImportFlowIds
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowPort
import com.asmusic.expressive.ui.port.ImportFlowRequest
import com.asmusic.expressive.ui.port.ImportFlowResult
import com.asmusic.expressive.ui.port.ImportFlowSpec
import com.asmusic.expressive.ui.port.ImportFlowUpdate
import com.asmusic.expressive.ui.port.ImportInputRecognitionUi
import com.asmusic.expressive.ui.port.ImportInputSpecUi
import com.asmusic.expressive.ui.port.ImportResultItemUi
import com.asmusic.expressive.ui.port.ImportResultSpecUi
import com.asmusic.expressive.ui.port.ImportResultUi
import com.asmusic.expressive.ui.port.ImportSaveRequestUi
import com.asmusic.expressive.ui.port.ImportStageUi
import com.asmusic.expressive.ui.port.ImportStepStateUi
import com.asmusic.expressive.ui.port.ImportStepUi
import com.asmusic.expressive.ui.port.InteractiveImportFlowPort
import com.asmusic.expressive.ui.port.fakePorts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportLinkFlowControllerTest {
    private class FakeInteractiveImportPort :
        ImportFlowPort,
        InteractiveImportFlowPort {
        val runRequests = mutableListOf<ImportFlowRequest>()
        val saveRequests = mutableListOf<ImportSaveRequestUi>()
        val inspectCalls = mutableListOf<String>()

        var spec: ImportFlowSpec? =
            ImportFlowSpec(
                title = "导入歌单链接",
                input =
                    ImportInputSpecUi(
                        description = "粘贴歌单分享链接，支持分享文案中的链接",
                        label = "歌单链接或分享文案",
                        placeholder = "粘贴歌单分享链接",
                        submitLabel = "解析并匹配",
                        emptyInputMessage = "请先粘贴歌单分享链接",
                    ),
            )
        var inspect: suspend (String) -> ImportInputRecognitionUi = { ImportInputRecognitionUi() }
        var run: suspend (ImportFlowRequest, (ImportFlowUpdate) -> Unit) -> ImportFlowResult = { _, _ ->
            ImportFlowResult(ImportFlowPhaseUi.Failed, "未配置运行行为")
        }
        var save: suspend (ImportSaveRequestUi) -> ImportFlowResult = { request ->
            ImportFlowResult(
                phase = ImportFlowPhaseUi.Completed,
                message = "已创建歌单《${request.playlistTitle}》",
                actionLabel = "完成",
                playlistId = "9100",
            )
        }

        override fun flowSpecFor(request: ImportFlowRequest): ImportFlowSpec? = spec

        override suspend fun inspectInput(
            request: ImportFlowRequest,
            text: String,
        ): ImportInputRecognitionUi {
            inspectCalls += text
            return inspect(text)
        }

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

    private fun controllerFor(port: FakeInteractiveImportPort): AppController {
        val seed = FakeMusicState()
        seed.importFlow = port
        return AppController(
            ports = fakePorts(seed),
            scope = CoroutineScope(Dispatchers.Unconfined),
            inputInspectionDebounceMs = 0L,
        )
    }

    private fun sampleResult(
        token: String = "result-token-1",
        matched: List<ImportResultItemUi> =
            listOf(ImportResultItemUi("夜航信号", "示例歌手", "目标平台可播 · 高可信")),
        lowConfidence: List<ImportResultItemUi> =
            listOf(ImportResultItemUi("慢速环线", "示例歌手", "低信度，已跳过")),
        unmatched: List<ImportResultItemUi> =
            listOf(ImportResultItemUi("雨停之前", "未知歌手", "未找到可播歌曲")),
    ): ImportResultUi =
        ImportResultUi(
            token = token,
            suggestedTitle = "夜间通勤",
            matched = matched,
            lowConfidence = lowConfidence,
            unmatched = unmatched,
            note = "原歌单：夜间通勤",
        )

    private fun completedResult(result: ImportResultUi): ImportFlowResult =
        ImportFlowResult(
            phase = ImportFlowPhaseUi.Completed,
            message = "匹配完成，等待确认保存",
            result = result,
        )

    private fun submitAndFinish(
        port: FakeInteractiveImportPort,
        controller: AppController = controllerFor(port),
        text: String = "https://music.example/playlist/1",
        result: ImportResultUi = sampleResult(),
    ): AppController {
        port.run = { _, _ -> completedResult(result) }
        controller.startImportFlow(ImportFlowIds.PLAYLIST_LINK_IMPORT)
        controller.onImportInputChanged(text)
        controller.submitImportInput()
        return controller
    }

    @Test
    fun interactiveFlowStartsInInputStageAndWaitsForInput() {
        val port = FakeInteractiveImportPort()
        val controller = controllerFor(port)

        controller.startImportFlow(ImportFlowIds.PLAYLIST_LINK_IMPORT)

        val state = controller.state.value
        val pending = state.importProgress
        assertEquals(ImportStageUi.Input, pending?.stage)
        assertEquals("导入歌单链接", pending?.title)
        assertEquals("歌单链接或分享文案", pending?.spec?.input?.label)
        assertEquals(ImportFlowPhaseUi.Running, pending?.phase)
        assertTrue("输入阶段不应提前运行导入流程", port.runRequests.isEmpty())
        assertEquals(
            AppRoute.ImportProgress(ImportFlowIds.PLAYLIST_LINK_IMPORT),
            state.backStack.last(),
        )
    }

    @Test
    fun inputRecognitionShowsPlatformAndPlaylistTitleOrUnrecognizedLink() {
        val port = FakeInteractiveImportPort()
        port.inspect = { text ->
            if ("music.example" in text) {
                ImportInputRecognitionUi(
                    recognized = true,
                    platformName = "示例音乐",
                    playlistTitle = "夜间通勤",
                )
            } else {
                ImportInputRecognitionUi()
            }
        }
        val controller = controllerFor(port)
        controller.startImportFlow(ImportFlowIds.PLAYLIST_LINK_IMPORT)

        controller.onImportInputChanged("分享 https://music.example/playlist/1 给你")
        val recognized =
            controller.state.value.importProgress
                ?.recognition
        assertTrue(recognized?.recognized == true)
        assertEquals("已识别：示例音乐 · 《夜间通勤》", recognized?.displayText)
        assertEquals(listOf("分享 https://music.example/playlist/1 给你"), port.inspectCalls)

        controller.onImportInputChanged("这不是链接")
        val unrecognized =
            controller.state.value.importProgress
                ?.recognition
        assertFalse(unrecognized?.recognized == true)
        assertEquals("未识别链接", unrecognized?.displayText)
        assertEquals(
            "这不是链接",
            controller.state.value.importProgress
                ?.inputText,
        )
    }

    @Test
    fun staleRecognitionResultDoesNotOverrideNewerInput() {
        val port = FakeInteractiveImportPort()
        val firstGate = CompletableDeferred<ImportInputRecognitionUi>()
        port.inspect = { text ->
            if (text == "first") {
                firstGate.await()
            } else {
                ImportInputRecognitionUi(recognized = true, platformName = "第二个平台", playlistTitle = "新歌单")
            }
        }
        val controller = controllerFor(port)
        controller.startImportFlow(ImportFlowIds.PLAYLIST_LINK_IMPORT)

        controller.onImportInputChanged("first")
        assertEquals(
            true,
            controller.state.value.importProgress
                ?.inspectingInput,
        )

        controller.onImportInputChanged("second")
        val latest = controller.state.value.importProgress
        assertEquals("已识别：第二个平台 · 《新歌单》", latest?.recognition?.displayText)
        assertEquals(false, latest?.inspectingInput)

        firstGate.complete(ImportInputRecognitionUi(recognized = true, platformName = "旧平台", playlistTitle = "旧歌单"))
        val after = controller.state.value.importProgress
        assertEquals("second", after?.inputText)
        assertEquals("已识别：第二个平台 · 《新歌单》", after?.recognition?.displayText)
    }

    @Test
    fun blankSubmitKeepsTextInInputStageAndShowsInputError() {
        val port = FakeInteractiveImportPort()
        val controller = controllerFor(port)
        controller.startImportFlow(ImportFlowIds.PLAYLIST_LINK_IMPORT)

        controller.onImportInputChanged("   ")
        controller.submitImportInput()

        val pending = controller.state.value.importProgress
        assertEquals(ImportStageUi.Input, pending?.stage)
        assertEquals("   ", pending?.inputText)
        assertEquals("请先粘贴歌单分享链接", pending?.inputError)
        assertTrue(port.runRequests.isEmpty())
    }

    @Test
    fun submitPassesInputArgumentShowsProgressThenPrefillsResultTitle() {
        val port = FakeInteractiveImportPort()
        val gate = CompletableDeferred<Unit>()
        port.run = { _, onUpdate ->
            onUpdate(
                ImportFlowUpdate(
                    title = "解析链接并匹配歌曲",
                    steps =
                        listOf(
                            ImportStepUi("parse", "解析链接", ImportStepStateUi.Done),
                            ImportStepUi("match", "匹配歌曲", ImportStepStateUi.Active, "正在匹配 1/3…"),
                            ImportStepUi("done", "完成", ImportStepStateUi.Pending),
                        ),
                    done = 1,
                    total = 3,
                    detail = "正在匹配 1/3…",
                ),
            )
            gate.await()
            completedResult(sampleResult())
        }
        val controller = controllerFor(port)
        controller.startImportFlow(ImportFlowIds.PLAYLIST_LINK_IMPORT)
        controller.onImportInputChanged("  https://music.example/playlist/1  ")
        controller.submitImportInput()

        val running = controller.state.value
        val progress = running.importProgress
        assertEquals(ImportStageUi.Progress, progress?.stage)
        assertEquals(ImportFlowPhaseUi.Running, progress?.phase)
        assertEquals("解析链接并匹配歌曲", progress?.title)
        assertEquals(listOf("parse", "match", "done"), progress?.steps?.map { it.id })
        assertEquals("正在匹配 1/3…", progress?.detail)
        assertEquals(1, progress?.done)
        assertEquals(3, progress?.total)
        val request = port.runRequests.single()
        assertEquals(ImportFlowIds.PLAYLIST_LINK_IMPORT, request.flowId)
        assertEquals("https://music.example/playlist/1", request.arguments[ImportFlowArguments.INPUT_TEXT])
        val route = running.backStack.last() as AppRoute.ImportProgress
        assertEquals("https://music.example/playlist/1", route.arguments[ImportFlowArguments.INPUT_TEXT])

        gate.complete(Unit)

        val done = controller.state.value.importProgress
        assertEquals(ImportStageUi.Result, done?.stage)
        assertEquals(ImportFlowPhaseUi.Completed, done?.phase)
        assertFalse("匹配结果尚未保存", done?.saved == true)
        assertEquals("夜间通勤", done?.playlistTitle)
        assertEquals("result-token-1", done?.result?.token)
        assertEquals(1, done?.result?.matched?.size)
        assertEquals(1, done?.result?.lowConfidence?.size)
        assertEquals(1, done?.result?.unmatched?.size)
        assertEquals(
            "夜航信号",
            done
                ?.result
                ?.matched
                ?.first()
                ?.title,
        )
        assertEquals(
            "低信度，已跳过",
            done
                ?.result
                ?.lowConfidence
                ?.first()
                ?.detail,
        )
    }

    @Test
    fun parseErrorReturnsToInputWithMessageAndKeepsText() {
        val port = FakeInteractiveImportPort()
        var attempts = 0
        port.run = { _, _ ->
            attempts++
            if (attempts == 1) {
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.Failed,
                    message = "链接无法解析",
                    inputError = "链接无法解析，请检查后重试",
                )
            } else {
                completedResult(sampleResult())
            }
        }
        val controller = controllerFor(port)
        controller.startImportFlow(ImportFlowIds.PLAYLIST_LINK_IMPORT)
        controller.onImportInputChanged("https://bad.example/playlist/1")
        controller.submitImportInput()

        val error = controller.state.value.importProgress
        assertEquals(ImportStageUi.Input, error?.stage)
        assertEquals("https://bad.example/playlist/1", error?.inputText)
        assertEquals("链接无法解析，请检查后重试", error?.inputError)
        assertNull(error?.result)
        assertTrue(error?.steps.isNullOrEmpty())
        assertEquals(ImportFlowPhaseUi.Running, error?.phase)

        controller.onImportInputChanged("https://music.example/playlist/1")
        assertEquals(
            null,
            controller.state.value.importProgress
                ?.inputError,
        )
        controller.submitImportInput()
        val done = controller.state.value.importProgress
        assertEquals(2, attempts)
        assertEquals(ImportStageUi.Result, done?.stage)
        assertEquals("夜间通勤", done?.playlistTitle)
    }

    @Test
    fun cancelDuringMatchingReturnsToInputKeepingTextAndIgnoresLateUpdates() {
        val port = FakeInteractiveImportPort()
        val gate = CompletableDeferred<ImportFlowResult>()
        var lateUpdate: ((ImportFlowUpdate) -> Unit)? = null
        port.run = { _, onUpdate ->
            lateUpdate = onUpdate
            onUpdate(
                ImportFlowUpdate(
                    title = "匹配歌曲",
                    steps = listOf(ImportStepUi("match", "匹配歌曲", ImportStepStateUi.Active, "正在匹配 1/2…")),
                    done = 1,
                    total = 2,
                    detail = "正在匹配 1/2…",
                ),
            )
            gate.await()
        }
        val controller = controllerFor(port)
        controller.startImportFlow(ImportFlowIds.PLAYLIST_LINK_IMPORT)
        controller.onImportInputChanged("https://music.example/playlist/1")
        controller.submitImportInput()
        assertEquals(
            ImportStageUi.Progress,
            controller.state.value.importProgress
                ?.stage,
        )

        controller.cancelImportFlow()

        val cancelled = controller.state.value.importProgress
        assertEquals(ImportStageUi.Input, cancelled?.stage)
        assertEquals("https://music.example/playlist/1", cancelled?.inputText)
        assertEquals("已取消匹配，可修改链接后重新解析", cancelled?.inputNotice)
        assertTrue(cancelled?.steps.isNullOrEmpty())
        assertEquals(ImportFlowPhaseUi.Running, cancelled?.phase)
        assertNull(cancelled?.result)

        lateUpdate?.invoke(
            ImportFlowUpdate(
                title = "迟到更新",
                steps = listOf(ImportStepUi("match", "匹配歌曲", ImportStepStateUi.Done)),
            ),
        )
        gate.complete(completedResult(sampleResult()))
        val after = controller.state.value.importProgress
        assertEquals(ImportStageUi.Input, after?.stage)
        assertEquals("https://music.example/playlist/1", after?.inputText)
        assertNull(after?.result)
    }

    @Test
    fun editInputAfterResultReturnsToInputPreservingTextAndRetries() {
        val port = FakeInteractiveImportPort()
        val controller = submitAndFinish(port)
        assertEquals(
            ImportStageUi.Result,
            controller.state.value.importProgress
                ?.stage,
        )
        controller.onImportTitleChanged("修改后的标题")
        assertEquals(
            "修改后的标题",
            controller.state.value.importProgress
                ?.playlistTitle,
        )

        controller.editImportInput()

        val editing = controller.state.value.importProgress
        assertEquals(ImportStageUi.Input, editing?.stage)
        assertEquals("https://music.example/playlist/1", editing?.inputText)
        assertEquals("", editing?.playlistTitle)
        assertNull(editing?.result)
        assertEquals(true, port.inspectCalls.isNotEmpty())

        port.run = { _, _ -> completedResult(sampleResult(token = "result-token-2")) }
        controller.submitImportInput()
        val again = controller.state.value.importProgress
        assertEquals(ImportStageUi.Result, again?.stage)
        assertEquals("result-token-2", again?.result?.token)
        assertEquals(2, port.runRequests.size)
    }

    @Test
    fun saveValidatesTitleAndZeroMatchesThenSavesEditedTitle() {
        val port = FakeInteractiveImportPort()
        val controller = submitAndFinish(port)
        assertEquals(
            ImportStageUi.Result,
            controller.state.value.importProgress
                ?.stage,
        )

        controller.onImportTitleChanged("   ")
        controller.saveImportResult()
        assertEquals(
            "歌单名称不能为空",
            controller.state.value.importProgress
                ?.titleError,
        )
        assertTrue(port.saveRequests.isEmpty())

        controller.onImportTitleChanged("  周末通勤  ")
        controller.saveImportResult()

        val request = port.saveRequests.single()
        assertEquals("周末通勤", request.playlistTitle)
        assertEquals("result-token-1", request.resultToken)
        assertEquals("https://music.example/playlist/1", request.arguments[ImportFlowArguments.INPUT_TEXT])
        val saved = controller.state.value.importProgress
        assertEquals(true, saved?.saved)
        assertEquals(false, saved?.saving)
        assertEquals(ImportFlowPhaseUi.Completed, saved?.phase)
        assertEquals("9100", saved?.playlistId)
        assertEquals("完成", saved?.actionLabel)
        assertEquals("已创建歌单《周末通勤》", saved?.message)
        assertEquals("周末通勤", saved?.playlistTitle)

        controller.performImportAction()
        assertNull(controller.state.value.importProgress)
        assertTrue(
            controller.state.value.backStack
                .isEmpty(),
        )
    }

    @Test
    fun zeroMatchedTracksCannotCreateEmptyPlaylist() {
        val port = FakeInteractiveImportPort()
        val controller =
            submitAndFinish(
                port = port,
                controller = controllerFor(port),
                result =
                    sampleResult(
                        matched = emptyList(),
                        lowConfidence = listOf(ImportResultItemUi("慢速环线", "示例歌手", "低信度，已跳过")),
                        unmatched = listOf(ImportResultItemUi("雨停之前", "未知歌手", "未找到可播歌曲")),
                    ),
            )
        assertEquals(
            ImportStageUi.Result,
            controller.state.value.importProgress
                ?.stage,
        )
        controller.onImportTitleChanged("空歌单")
        controller.saveImportResult()

        val state = controller.state.value.importProgress
        assertEquals(false, state?.saved)
        assertEquals("没有匹配到可播放的歌曲，无法创建空歌单", state?.saveError)
        assertTrue("0 匹配不应调用保存", port.saveRequests.isEmpty())
    }

    @Test
    fun failedSaveKeepsResultEditableAndAllowsRetry() {
        val port = FakeInteractiveImportPort()
        var attempts = 0
        port.save = { request ->
            attempts++
            if (attempts == 1) {
                ImportFlowResult(phase = ImportFlowPhaseUi.Failed, message = "保存失败，请检查存储空间")
            } else {
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.Completed,
                    message = "已创建歌单《${request.playlistTitle}》",
                    actionLabel = "完成",
                    playlistId = "9101",
                )
            }
        }
        val controller = submitAndFinish(port)

        controller.saveImportResult()
        val failed = controller.state.value.importProgress
        assertEquals(ImportStageUi.Result, failed?.stage)
        assertEquals(false, failed?.saved)
        assertEquals(false, failed?.saving)
        assertEquals("保存失败，请检查存储空间", failed?.saveError)
        assertEquals("夜间通勤", failed?.playlistTitle)
        assertEquals(1, failed?.result?.matched?.size)

        controller.saveImportResult()
        val saved = controller.state.value.importProgress
        assertEquals(2, attempts)
        assertEquals(true, saved?.saved)
        assertEquals("9101", saved?.playlistId)
    }

    @Test
    fun customSpecLabelsDriveStateWithoutChangingController() {
        val port = FakeInteractiveImportPort()
        port.spec =
            ImportFlowSpec(
                title = "自定义导入",
                input =
                    ImportInputSpecUi(
                        description = "任意来源说明",
                        label = "自定义输入标签",
                        submitLabel = "开始自定义导入",
                        emptyInputMessage = "自定义空输入提示",
                    ),
                result =
                    ImportResultSpecUi(
                        matchedTitle = "自定义已匹配",
                        lowConfidenceTitle = "自定义低信度",
                        unmatchedTitle = "自定义未匹配",
                        saveLabel = "自定义保存",
                    ),
            )
        val controller = submitAndFinish(port)
        val pending = controller.state.value.importProgress
        assertEquals("自定义导入", pending?.spec?.title)
        assertEquals("自定义输入标签", pending?.spec?.input?.label)
        assertEquals("自定义已匹配", pending?.spec?.result?.matchedTitle)
        assertEquals("自定义保存", pending?.spec?.result?.saveLabel)
    }

    @Test
    fun recognitionDisplayTextHandlesMissingTitleAndErrors() {
        assertEquals(
            "已识别：网易云音乐 · 《两 难》",
            ImportInputRecognitionUi(recognized = true, platformName = "网易云音乐", playlistTitle = "两 难").displayText,
        )
        assertEquals(
            "已识别：网易云音乐",
            ImportInputRecognitionUi(recognized = true, platformName = "网易云音乐").displayText,
        )
        assertEquals(
            "暂不支持该平台链接：酷我音乐",
            ImportInputRecognitionUi(error = "暂不支持该平台链接：酷我音乐").displayText,
        )
        assertEquals("未识别链接", ImportInputRecognitionUi().displayText)
    }
}
