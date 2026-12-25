package com.asmusic.expressive.ui

import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.ImportFlowArguments
import com.asmusic.expressive.ui.port.ImportFlowIds
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowPort
import com.asmusic.expressive.ui.port.ImportFlowRequest
import com.asmusic.expressive.ui.port.ImportFlowResult
import com.asmusic.expressive.ui.port.ImportFlowUpdate
import com.asmusic.expressive.ui.port.ImportStepStateUi
import com.asmusic.expressive.ui.port.ImportStepUi
import com.asmusic.expressive.ui.port.fakePorts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ImportFlowControllerTest {
    private lateinit var seed: FakeMusicState
    private lateinit var controller: AppController

    @Before
    fun setUp() {
        seed = FakeMusicState()
        controller = AppController(fakePorts(seed), CoroutineScope(Dispatchers.Unconfined))
    }

    @Test
    fun importFlowShowsUpdatesAndCompletedResultOnProgressRoute() {
        seed.importFlow =
            ImportFlowPort { request, onUpdate ->
                assertEquals("folder-playlist", request.flowId)
                onUpdate(
                    ImportFlowUpdate(
                        title = "从文件夹创建本地歌单",
                        steps =
                            listOf(
                                ImportStepUi("scan", "扫描文件", ImportStepStateUi.Active, "正在遍历文件夹…"),
                                ImportStepUi("tags", "读取标签", ImportStepStateUi.Pending),
                                ImportStepUi("adapt", "联网适配", ImportStepStateUi.Pending),
                            ),
                        detail = "正在扫描文件夹",
                    ),
                )
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.Completed,
                    message = "已创建歌单《Music》，共 2 首歌曲",
                    actionLabel = "完成",
                    playlistId = "9002",
                )
            }

        controller.startImportFlow("folder-playlist")

        val state = controller.state.value
        assertEquals(AppRoute.ImportProgress("folder-playlist"), state.backStack.last())
        val progress = state.importProgress
        assertEquals("从文件夹创建本地歌单", progress?.title)
        assertEquals("正在扫描文件夹", progress?.detail)
        assertEquals(3, progress?.steps?.size)
        val firstStep = progress?.steps?.first()
        assertEquals("scan", firstStep?.id)
        assertEquals(ImportFlowPhaseUi.Completed, progress?.phase)
        assertEquals("已创建歌单《Music》，共 2 首歌曲", progress?.message)
        assertEquals("完成", progress?.actionLabel)
        assertEquals("9002", progress?.playlistId)
    }

    @Test
    fun emptyResultKeepsRecoveryActionAndRetryRestartsSameFlow() {
        var attempts = 0
        seed.importFlow =
            ImportFlowPort { _, onUpdate ->
                attempts++
                if (attempts == 1) {
                    ImportFlowResult(
                        phase = ImportFlowPhaseUi.Empty,
                        message = "所选文件夹中没有找到支持的音频文件",
                        actionLabel = "重新选择文件夹",
                    )
                } else {
                    onUpdate(
                        ImportFlowUpdate(
                            title = "从文件夹创建本地歌单",
                            steps = listOf(ImportStepUi("scan", "扫描文件", ImportStepStateUi.Done)),
                        ),
                    )
                    ImportFlowResult(ImportFlowPhaseUi.Completed, "已创建歌单《Music》", "完成")
                }
            }

        controller.startImportFlow("folder-playlist")
        val firstState = controller.state.value
        assertEquals(ImportFlowPhaseUi.Empty, firstState.importProgress?.phase)
        assertEquals("重新选择文件夹", firstState.importProgress?.actionLabel)
        assertEquals(1, firstState.backStack.size)

        controller.performImportAction()
        val retriedState = controller.state.value
        assertEquals(2, attempts)
        assertEquals(ImportFlowPhaseUi.Completed, retriedState.importProgress?.phase)
        assertEquals(1, retriedState.backStack.size)
        assertEquals(AppRoute.ImportProgress("folder-playlist"), retriedState.backStack.last())
    }

    @Test
    fun permissionResultCanRedirectRecoveryActionToAnotherFlowWithArguments() {
        val requests = mutableListOf<ImportFlowRequest>()
        seed.importFlow =
            ImportFlowPort { request, _ ->
                requests += request
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.PermissionRequired,
                    message = "文件夹授权已失效",
                    actionLabel = "重新选择文件夹",
                    actionFlowId = ImportFlowIds.FOLDER_REAUTH,
                    actionArguments = mapOf(ImportFlowArguments.PLAYLIST_ID to "9001"),
                )
            }

        controller.startImportFlow(ImportFlowIds.FOLDER_RESCAN, mapOf(ImportFlowArguments.PLAYLIST_ID to "9001"))
        val authorization = controller.state.value.importProgress
        assertEquals(ImportFlowIds.FOLDER_RESCAN, authorization?.flowId)
        assertEquals("9001", authorization?.arguments?.get(ImportFlowArguments.PLAYLIST_ID))
        assertEquals(ImportFlowIds.FOLDER_REAUTH, authorization?.actionFlowId)

        controller.performImportAction()
        val second = requests.last()
        assertEquals(ImportFlowIds.FOLDER_REAUTH, second.flowId)
        assertEquals("9001", second.arguments[ImportFlowArguments.PLAYLIST_ID])
        assertEquals(2, requests.size)
        val state = controller.state.value
        val expectedRoute =
            AppRoute.ImportProgress(
                flowId = ImportFlowIds.FOLDER_REAUTH,
                arguments = mapOf(ImportFlowArguments.PLAYLIST_ID to "9001"),
            )
        assertEquals(expectedRoute, state.backStack.last())
        assertEquals(1, state.backStack.size)
        assertEquals(ImportFlowPhaseUi.PermissionRequired, state.importProgress?.phase)
    }

    @Test
    fun cancelStopsFlowAndLateUpdatesDoNotOverrideRetryableState() {
        val gate = CompletableDeferred<Unit>()
        var lateUpdate: ((ImportFlowUpdate) -> Unit)? = null
        seed.importFlow =
            ImportFlowPort { _, onUpdate ->
                lateUpdate = onUpdate
                onUpdate(
                    ImportFlowUpdate(
                        title = "从文件夹创建本地歌单",
                        steps = listOf(ImportStepUi("scan", "扫描文件", ImportStepStateUi.Active)),
                    ),
                )
                gate.await()
                ImportFlowResult(ImportFlowPhaseUi.Completed, "迟到的完成结果", "完成")
            }

        controller.startImportFlow("folder-playlist")
        val running = controller.state.value.importProgress
        assertEquals(ImportFlowPhaseUi.Running, running?.phase)

        controller.cancelImportFlow()
        val cancelled = controller.state.value.importProgress
        assertEquals(ImportFlowPhaseUi.Cancelled, cancelled?.phase)
        assertEquals("重新开始", cancelled?.actionLabel)
        assertEquals("已取消扫描，可重新开始", cancelled?.message)

        lateUpdate?.invoke(
            ImportFlowUpdate(
                title = "迟到更新",
                steps = listOf(ImportStepUi("scan", "扫描文件", ImportStepStateUi.Done)),
            ),
        )
        gate.complete(Unit)
        val after = controller.state.value.importProgress
        assertEquals(ImportFlowPhaseUi.Cancelled, after?.phase)
        assertEquals("从文件夹创建本地歌单", after?.title)
    }

    @Test
    fun completedActionDismissesProgressRouteAndClearsState() {
        seed.importFlow = ImportFlowPort { _, _ -> ImportFlowResult(ImportFlowPhaseUi.Completed, "已完成", "完成") }

        controller.startImportFlow("folder-playlist")
        val started = controller.state.value
        assertEquals(AppRoute.ImportProgress("folder-playlist"), started.backStack.last())

        controller.performImportAction()
        val finished = controller.state.value
        assertTrue(finished.backStack.isEmpty())
        assertNull(finished.importProgress)
    }

    @Test
    fun backFromProgressRouteCancelsAndClearsState() {
        val gate = CompletableDeferred<Unit>()
        seed.importFlow =
            ImportFlowPort { _, _ ->
                gate.await()
                ImportFlowResult(ImportFlowPhaseUi.Completed, "迟到的完成结果", "完成")
            }

        controller.startImportFlow("folder-playlist")
        controller.back()

        val finished = controller.state.value
        assertTrue(finished.backStack.isEmpty())
        assertNull(finished.importProgress)
    }
}
