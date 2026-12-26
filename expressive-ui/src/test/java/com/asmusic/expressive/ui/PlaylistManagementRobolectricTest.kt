package com.asmusic.expressive.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.asmusic.expressive.ui.port.ImportFlowArguments
import com.asmusic.expressive.ui.port.ImportFlowIds
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowPort
import com.asmusic.expressive.ui.port.ImportFlowRequest
import com.asmusic.expressive.ui.port.ImportFlowResult
import com.asmusic.expressive.ui.port.ImportFlowUpdate
import com.asmusic.expressive.ui.port.ImportStepStateUi
import com.asmusic.expressive.ui.port.ImportStepUi
import com.asmusic.expressive.ui.port.ImportedPlaylistMeta
import com.asmusic.expressive.ui.port.MusicPorts
import com.asmusic.expressive.ui.port.fakePorts
import com.asmusic.expressive.ui.registry.BadgeSpec
import com.asmusic.expressive.ui.registry.BadgeTone
import com.asmusic.expressive.ui.registry.ExpressiveRegistries
import com.asmusic.expressive.ui.registry.PlaylistCreationEntry
import com.asmusic.expressive.ui.registry.PlaylistOriginIds
import com.asmusic.expressive.ui.registry.TrackActionSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
class PlaylistManagementRobolectricTest {
    @get:Rule
    val rule = createComposeRule()

    private fun mount(
        ports: MusicPorts,
        registries: ExpressiveRegistries? = null,
    ) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ExpressiveApp(
                ports = ports,
                systemMotionReduced = true,
                registries = registries,
            )
        }
    }

    private fun waitForText(text: String) {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForDescription(description: String) {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitUntilGone(text: String) {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun scrollAndClick(text: String) {
        rule.mainClock.autoAdvance = true
        val node = rule.onNodeWithText(text)
        node.performScrollTo()
        node.performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.autoAdvance = false
    }

    private fun scrollToDescription(description: String) {
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasContentDescription(description))
        rule.mainClock.autoAdvance = false
    }

    private fun openLibrary() {
        waitForText("每日精选")
        rule.onNodeWithText("音乐库").performClick()
        waitForText("我的歌单")
    }

    private fun openDailyPlaylist() {
        waitForText("每日精选")
        rule.onNodeWithContentDescription("查看歌单").performClick()
        waitForText("歌曲 · 6")
    }

    @Test
    fun libraryMergesOnlineAndLocalPlaylistsWithLocalBadgeAndOpensLocalDetail() {
        mount(fakePorts(FakeMusicState()))
        openLibrary()
        waitForText("通勤不降速")
        waitForText("本地收藏")
        waitForDescription("本地歌单，仅保存在本机")
        assertTrue(
            "本地歌单不应再单独成区",
            rule.onAllNodesWithText("本地歌单").fetchSemanticsNodes().isEmpty(),
        )

        scrollAndClick("本地收藏")
        waitForText("3 首歌曲")
        waitForText("夜航信号")
        waitForText("歌单")
        rule.onNodeWithContentDescription("本地歌单，仅保存在本机").assertExists()
    }

    @Test
    fun playlistCreationEntryShowsNameDialogAndAddsLocalPlaylistCard() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        openLibrary()
        scrollAndClick("新建 / 添加")
        waitForText("新建 / 添加歌单")
        waitForText("新建歌单")
        rule.onNodeWithText("新建歌单").performClick()

        waitForText("歌单名称")
        rule.onNode(hasSetTextAction()).performTextInput("周末歌单")
        rule.onNodeWithText("创建").performClick()

        waitForText("已创建歌单《周末歌单》")
        waitForText("周末歌单")
        assertTrue(seed.localPlaylists.any { it.name == "周末歌单" })
    }

    @Test
    fun folderCreationEntryRunsImportFlowAndShowsGenericProgressScreen() {
        val seed = FakeMusicState()
        seed.importFlow =
            ImportFlowPort { request, onUpdate ->
                assertEquals(ImportFlowIds.FOLDER_PLAYLIST, request.flowId)
                onUpdate(
                    ImportFlowUpdate(
                        title = "从文件夹创建本地歌单",
                        steps =
                            listOf(
                                ImportStepUi("scan", "扫描文件", ImportStepStateUi.Done, "发现 2 首音频"),
                                ImportStepUi("tags", "读取标签", ImportStepStateUi.Done, "已读取 2 首"),
                                ImportStepUi("adapt", "联网适配", ImportStepStateUi.Pending, "将在后台适配歌曲信息"),
                            ),
                        done = 2,
                        total = 2,
                        detail = "扫描完成",
                    ),
                )
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.Completed,
                    message = "已创建歌单《Albums》，共 2 首歌曲",
                    actionLabel = "完成",
                    playlistId = "9002",
                )
            }
        mount(fakePorts(seed))
        openLibrary()
        scrollAndClick("新建 / 添加")
        waitForText("从文件夹创建本地歌单")
        rule.onNodeWithText("从文件夹创建本地歌单").performClick()

        waitForText("导入步骤")
        waitForText("1 · 扫描文件")
        waitForText("2 · 读取标签")
        waitForText("已读取 2 首")
        waitForText("已创建歌单《Albums》，共 2 首歌曲")
        rule.onNodeWithText("完成").performClick()
        waitForText("我的歌单")
        assertTrue(rule.onAllNodesWithText("导入步骤").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun importedPlaylistMenuOffersRematchOnlyWhilePendingEntriesExist() {
        val seed = FakeMusicState()
        val imported =
            seed.addLocalPlaylist(
                name = "导入歌单",
                originId = PlaylistOriginIds.IMPORTED,
                metadata = mapOf(ImportedPlaylistMeta.KEY_PENDING_ENTRIES to "[{\"title\":\"稻香\"}]"),
                tracks = seed.tracks.take(1),
            )
        var request: ImportFlowRequest? = null
        seed.importFlow =
            ImportFlowPort { started, onUpdate ->
                request = started
                onUpdate(
                    ImportFlowUpdate(
                        title = "重新匹配未匹配项",
                        steps = listOf(ImportStepUi("rematch-load", "读取歌单", ImportStepStateUi.Done, "待重新匹配 1 首")),
                        done = 1,
                        total = 1,
                        detail = "重新匹配完成",
                    ),
                )
                imported.metadata = emptyMap()
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.Completed,
                    message = "已新增 1 首歌曲，所有曲目均已匹配",
                    actionLabel = "完成",
                    playlistId = imported.id,
                )
            }
        mount(fakePorts(seed))
        openLibrary()
        scrollAndClick("导入歌单")
        waitForText("1 首歌曲")

        rule.onNodeWithContentDescription("歌单管理").performClick()
        waitForText("重新匹配未匹配项")
        rule.onNodeWithText("重新匹配未匹配项").performClick()

        waitForText("已新增 1 首歌曲，所有曲目均已匹配")
        assertEquals(ImportFlowIds.PLAYLIST_LINK_REMATCH, request?.flowId)
        assertEquals(imported.id, request?.arguments?.get(ImportFlowArguments.PLAYLIST_ID))
        rule.onNodeWithText("完成").performClick()
        waitForText("1 首歌曲")

        rule.onNodeWithContentDescription("歌单管理").performClick()
        waitForText("重命名")
        assertTrue(rule.onAllNodesWithText("重新匹配未匹配项").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun folderPlaylistMenuShowsCapabilityActionsAndStartsRescanFlowWithArguments() {
        val seed = FakeMusicState()
        val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FAlbums"
        seed.addLocalPlaylist(
            name = "Albums",
            originId = PlaylistOriginIds.FOLDER,
            metadata = mapOf(FolderPlaylistMeta.KEY_TREE_URI to treeUri),
            tracks = seed.tracks.take(2),
        )
        var request: ImportFlowRequest? = null
        seed.importFlow =
            ImportFlowPort { started, onUpdate ->
                request = started
                onUpdate(
                    ImportFlowUpdate(
                        title = "重新扫描文件夹",
                        steps = listOf(ImportStepUi("scan", "扫描文件", ImportStepStateUi.Done, "发现 2 首音频")),
                        done = 2,
                        total = 2,
                        detail = "扫描完成",
                    ),
                )
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.Completed,
                    message = "已重新扫描《Albums》：保留 2 首，新增 0 首，移除 0 首",
                    actionLabel = "完成",
                    playlistId = "9002",
                )
            }
        mount(fakePorts(seed))
        openLibrary()
        scrollAndClick("Albums")
        waitForText("2 首歌曲")

        rule.onNodeWithContentDescription("歌单管理").performClick()
        waitForText("重新扫描")
        waitForText("重新授权")
        waitForText("联网适配")
        rule.onNodeWithText("重新扫描").performClick()

        waitForText("重新扫描文件夹")
        waitForText("已重新扫描《Albums》：保留 2 首，新增 0 首，移除 0 首")
        assertEquals(ImportFlowIds.FOLDER_RESCAN, request?.flowId)
        assertEquals("9002", request?.arguments?.get(ImportFlowArguments.PLAYLIST_ID))
    }

    @Test
    fun folderPlaylistMenuStartsAdaptMetadataFlowWithPlaylistId() {
        val seed = FakeMusicState()
        val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FAlbums"
        seed.addLocalPlaylist(
            name = "Albums",
            originId = PlaylistOriginIds.FOLDER,
            metadata = mapOf(FolderPlaylistMeta.KEY_TREE_URI to treeUri),
            tracks = seed.tracks.take(2),
        )
        var request: ImportFlowRequest? = null
        seed.importFlow =
            ImportFlowPort { started, onUpdate ->
                request = started
                onUpdate(
                    ImportFlowUpdate(
                        title = "联网适配歌曲信息",
                        steps = listOf(ImportStepUi("match", "联网匹配歌曲信息", ImportStepStateUi.Done, "已匹配 2/2 首")),
                        done = 2,
                        total = 2,
                        detail = "适配完成",
                    ),
                )
                ImportFlowResult(
                    phase = ImportFlowPhaseUi.Completed,
                    message = "已完成联网适配《Albums》：2/2 首匹配成功",
                    actionLabel = "完成",
                    playlistId = "9002",
                )
            }
        mount(fakePorts(seed))
        openLibrary()
        scrollAndClick("Albums")
        waitForText("2 首歌曲")

        rule.onNodeWithContentDescription("歌单管理").performClick()
        waitForText("联网适配")
        rule.onNodeWithText("联网适配").performClick()

        waitForText("联网适配歌曲信息")
        waitForText("已完成联网适配《Albums》：2/2 首匹配成功")
        assertEquals(ImportFlowIds.FOLDER_ADAPT, request?.flowId)
        assertEquals("9002", request?.arguments?.get(ImportFlowArguments.PLAYLIST_ID))
    }

    @Test
    fun localPlaylistDetailMenuRenamesThenDeletesPlaylistWithConfirmation() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        openLibrary()
        scrollAndClick("本地收藏")
        waitForText("3 首歌曲")

        rule.onNodeWithContentDescription("歌单管理").performClick()
        waitForText("重命名")
        waitForText("删除歌单")
        rule.onNodeWithText("重命名").performClick()

        waitForText("重命名歌单")
        rule.onNode(hasSetTextAction()).performTextReplacement("通勤收藏")
        rule.onNodeWithText("保存").performClick()
        waitForText("已重命名为《通勤收藏》")
        waitForText("通勤收藏")
        assertEquals("通勤收藏", seed.localPlaylists.single().name)

        rule.onNodeWithContentDescription("歌单管理").performClick()
        waitForText("删除歌单")
        rule.onNodeWithText("删除歌单").performClick()
        waitForText("删除后不可恢复；歌单里的歌曲、下载与本地文件不会被删除。")
        rule.onNodeWithText("删除").performClick()

        waitForText("已删除歌单《通勤收藏》")
        waitForText("我的歌单")
        assertTrue(seed.localPlaylists.isEmpty())
        waitUntilGone("通勤收藏")
    }

    @Test
    fun fakeBadgeAndCreationEntryShowUpAndRespondWithoutChangingPublicPages() {
        val seed = FakeMusicState()
        var fakeCreationClicks = 0
        val dummyController = AppController(fakePorts(), CoroutineScope(Dispatchers.Unconfined))
        val registries =
            buildExpressiveRegistries(dummyController).apply {
                badges.register {
                    listOf(
                        BadgeSpec(
                            id = "fake-recommend",
                            text = "推荐",
                            tone = BadgeTone.Status,
                            contentDescription = "编辑推荐",
                            priority = 99,
                        ),
                    )
                }
                playlistCreation.register {
                    listOf(
                        PlaylistCreationEntry(
                            id = "fake-import",
                            label = "假导入入口",
                            description = "来自测试贡献者",
                            priority = 99,
                        ),
                    )
                }
                playlistCreation.registerHandler("fake-import") { fakeCreationClicks++ }
            }
        mount(fakePorts(seed), registries)
        openLibrary()
        waitForDescription("编辑推荐")

        scrollAndClick("新建 / 添加")
        waitForText("新建 / 添加歌单")
        waitForText("假导入入口")
        waitForText("新建歌单")
        rule.onNodeWithText("假导入入口").performClick()

        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            fakeCreationClicks == 1 && rule.onAllNodesWithText("新建 / 添加歌单").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun trackRowAddsSongToExistingLocalPlaylistFromActionSheet() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        openDailyPlaylist()
        scrollToDescription("更多操作：清晨五号站")
        waitForDescription("更多操作：清晨五号站")
        rule.onNodeWithContentDescription("更多操作：清晨五号站").performSemanticsAction(SemanticsActions.OnClick)

        waitForText("歌曲操作")
        rule.onNodeWithText("添加到歌单").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("新建歌单并添加")
        waitForText("本地收藏")
        rule.onNodeWithText("本地收藏").performSemanticsAction(SemanticsActions.OnClick)

        waitForText("已添加到歌单《本地收藏》")
        waitUntilGone("新建歌单并添加")
        val local = seed.localPlaylists.first { it.id == "9001" }
        assertTrue(local.tracks.any { it.key == "demo:4" })
    }

    @Test
    fun trackRowCreatesNewLocalPlaylistWithSongFromActionSheet() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        openDailyPlaylist()
        waitForDescription("更多操作：夜航信号")
        rule.onNodeWithContentDescription("更多操作：夜航信号").performSemanticsAction(SemanticsActions.OnClick)

        waitForText("歌曲操作")
        rule.onNodeWithText("添加到歌单").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("新建歌单并添加")
        rule.onNodeWithText("新建歌单并添加").performSemanticsAction(SemanticsActions.OnClick)

        waitForText("创建并添加")
        rule.onNode(hasSetTextAction()).performTextInput("夜跑")
        rule.onNodeWithText("创建并添加").performClick()

        waitForText("已创建并添加到歌单《夜跑》")
        val created = seed.localPlaylists.first { it.name == "夜跑" }
        assertEquals(listOf("demo:1"), created.tracks.map { it.key })
    }

    @Test
    fun localPlaylistDetailRemovesSongFromCurrentPlaylist() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        openLibrary()
        scrollAndClick("本地收藏")
        waitForText("3 首歌曲")
        waitForDescription("更多操作：夜航信号")
        rule.onNodeWithContentDescription("更多操作：夜航信号").performSemanticsAction(SemanticsActions.OnClick)

        waitForText("歌曲操作")
        waitForText("从当前歌单移除")
        rule.onNodeWithText("从当前歌单移除").performSemanticsAction(SemanticsActions.OnClick)

        waitForText("已从歌单移除《夜航信号》")
        waitForText("2 首歌曲")
        val remainingPlaylist = seed.localPlaylists.single()
        val remaining = remainingPlaylist.tracks.map { it.key }
        assertEquals(listOf("demo:2", "demo:3"), remaining)
    }

    @Test
    fun fakeTrackActionIsListedInSheetAndRespondsWithoutChangingSharedPages() {
        val seed = FakeMusicState()
        var fakeActionClicks = 0
        val dummyController = AppController(fakePorts(), CoroutineScope(Dispatchers.Unconfined))
        val registries =
            buildExpressiveRegistries(dummyController).apply {
                trackActions.register { context ->
                    if (context.track.key == "demo:1") {
                        listOf(TrackActionSpec(id = "fake-pin", label = "假歌曲动作", priority = 99))
                    } else {
                        emptyList()
                    }
                }
                trackActions.registerHandler("fake-pin") { fakeActionClicks++ }
            }
        mount(fakePorts(seed), registries)
        openDailyPlaylist()
        waitForDescription("更多操作：夜航信号")
        rule.onNodeWithContentDescription("更多操作：夜航信号").performSemanticsAction(SemanticsActions.OnClick)

        waitForText("歌曲操作")
        waitForText("假歌曲动作")
        assertTrue(rule.onAllNodesWithText("从当前歌单移除").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("假歌曲动作").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            fakeActionClicks == 1
        }
    }

    @Test
    fun localPlaylistDetailMovesTrackDownAndUpFromActionSheet() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        openLibrary()
        scrollAndClick("本地收藏")
        waitForText("3 首歌曲")
        waitForDescription("更多操作：夜航信号")
        rule.onNodeWithContentDescription("更多操作：夜航信号").performSemanticsAction(SemanticsActions.OnClick)

        waitForText("歌曲操作")
        waitForText("下移")
        assertTrue(rule.onAllNodesWithText("上移").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("下移").performSemanticsAction(SemanticsActions.OnClick)

        waitForText("已调整歌曲顺序")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            val local = seed.localPlaylists.single()
            local.tracks.map { it.key } == listOf("demo:2", "demo:1", "demo:3")
        }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            val movedUp = rule.onAllNodesWithText("慢速环线").fetchSemanticsNodes().firstOrNull()
            val movedDown = rule.onAllNodesWithText("夜航信号").fetchSemanticsNodes().firstOrNull()
            movedUp != null && movedDown != null && movedUp.boundsInRoot.top < movedDown.boundsInRoot.top
        }

        scrollToDescription("更多操作：雨停之前")
        waitForDescription("更多操作：雨停之前")
        rule.onNodeWithContentDescription("更多操作：雨停之前").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("上移")
        rule.onNodeWithText("上移").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            val local = seed.localPlaylists.single()
            local.tracks.map { it.key } == listOf("demo:2", "demo:3", "demo:1")
        }
    }

    @Test
    fun localPlaylistCustomCoverShapeSheetSavesSelectionAndResetsToAuto() {
        val seed = FakeMusicState()
        mount(fakePorts(seed))
        openLibrary()
        scrollAndClick("本地收藏")
        waitForText("3 首歌曲")

        rule.onNodeWithContentDescription("歌单管理").performClick()
        waitForText("自定义封面形状")
        rule.onNodeWithText("自定义封面形状").performClick()
        waitForText("歌单封面形状")
        waitForText("跟随歌单")
        rule.onNodeWithText("蓬松菱形").performSemanticsAction(SemanticsActions.OnClick)

        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.preferences.value.playlistCoverShapes == mapOf("local:9001" to "puffy_diamond") &&
                rule.onAllNodesWithText("歌单封面形状").fetchSemanticsNodes().isEmpty()
        }

        rule.onNodeWithContentDescription("歌单管理").performClick()
        waitForText("自定义封面形状")
        rule.onNodeWithText("自定义封面形状").performClick()
        waitForText("歌单封面形状")
        rule.onNodeWithText("跟随歌单").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.preferences.value.playlistCoverShapes
                .isEmpty() &&
                rule.onAllNodesWithText("歌单封面形状").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun ownedOnlinePlaylistMenuCustomizesCoverShape() {
        val seed = FakeMusicState()
        val online = seed.addOnlinePlaylist(name = "我的在线歌单", tracks = seed.tracks.take(2))
        mount(fakePorts(seed))
        openLibrary()
        scrollAndClick("我的在线歌单")
        waitForText("我的歌单 · 网易云")
        waitForText("夜航信号")

        rule.onNodeWithContentDescription("歌单管理").performClick()
        waitForText("自定义封面形状")
        rule.onNodeWithText("自定义封面形状").performClick()
        waitForText("歌单封面形状")
        rule.onNodeWithText("六边曲奇").performSemanticsAction(SemanticsActions.OnClick)

        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.preferences.value.playlistCoverShapes == mapOf("playlist:wy:${online.id}" to "cookie6")
        }
    }

    @Test
    fun localPlaylistMenuMovesPlaylistUpAmongLocalPlaylists() {
        val seed = FakeMusicState()
        seed.addLocalPlaylist("周末歌单")
        mount(fakePorts(seed))
        openLibrary()
        waitForText("周末歌单")
        scrollAndClick("周末歌单")
        waitForText("0 首歌曲")
        rule.onNodeWithContentDescription("歌单管理").performClick()
        waitForText("上移歌单")
        assertTrue(rule.onAllNodesWithText("下移歌单").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("上移歌单").performClick()

        waitForText("已调整歌单顺序")
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            seed.localPlaylists.map { it.name } == listOf("周末歌单", "本地收藏")
        }
    }
}
