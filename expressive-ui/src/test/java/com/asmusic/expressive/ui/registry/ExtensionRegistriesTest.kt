package com.asmusic.expressive.ui.registry

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Subtitles
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionRegistriesTest {
    private val track = TrackUi(key = "wy:1", title = "夜航信号", artist = "测试歌手")

    @Test
    fun badgeRegistryMergesProvidersByPriorityAndDropsBlankSpecs() {
        val registry = BadgeRegistry()
        registry.register { subject ->
            listOf(
                BadgeSpec(id = "source", text = "来源", tone = BadgeTone.Source, priority = 1),
                BadgeSpec(id = "local", text = "本地", tone = BadgeTone.Accent, priority = 5),
                BadgeSpec(id = "blank", text = " "),
                BadgeSpec(id = "", text = "无 id"),
            ).filter { subject.isLocal || it.id != "local" }
        }
        registry.register {
            listOf(
                BadgeSpec(id = "source", text = "更高优先来源", tone = BadgeTone.Source, priority = 3),
                BadgeSpec(id = "state", text = "已适配", tone = BadgeTone.Status, priority = 3),
            )
        }

        val local = registry.badgesFor(BadgeSubject(key = "local-1", isLocal = true))
        assertEquals(listOf("local", "source", "state"), local.map { it.id })
        assertEquals("更高优先来源", local.first { it.id == "source" }.text)
        assertEquals(BadgeTone.Accent, local.first { it.id == "local" }.tone)
        assertEquals("本地", local.first { it.id == "local" }.contentDescription)

        val remote = registry.badgesFor(BadgeSubject(key = "wy:1", platformId = "wy"))
        assertEquals(listOf("source", "state"), remote.map { it.id })
    }

    @Test
    fun fakeTrackActionIsListedAndDispatchedWithoutTouchingSharedUi() {
        val registry = TrackActionRegistry()
        val invoked = mutableListOf<TrackActionContext>()
        registry.register { context ->
            listOf(
                TrackActionSpec(id = "fake-share", label = "假动作", priority = 5),
                TrackActionSpec(id = "fake-disabled", label = "停用动作", enabled = false, priority = 9),
                TrackActionSpec(id = "", label = "无效动作"),
            ).filter { context.track.key == "wy:1" }
        }
        registry.register { listOf(TrackActionSpec(id = "remove-from-playlist", label = "从当前歌单移除", priority = 10)) }
        registry.registerHandler("fake-share") { invoked += it }

        val context = TrackActionContext(track = track, localPlaylistId = "local-1")
        val actions = registry.actionsFor(context)
        assertEquals(listOf("remove-from-playlist", "fake-disabled", "fake-share"), actions.map { it.id })
        assertFalse(actions.first { it.id == "fake-disabled" }.enabled)

        assertTrue(registry.perform("fake-share", context))
        assertEquals(listOf(context), invoked)
        assertFalse(registry.perform("fake-disabled", context))
        assertFalse(registry.perform("unknown-action", context))
        assertEquals(1, invoked.size)
    }

    @Test
    fun playlistCreationRegistryListsEntriesAndDispatchesHandler() {
        val registry = PlaylistCreationRegistry()
        val context = PlaylistCreationContext()
        val invoked = mutableListOf<String>()
        registry.register {
            listOf(
                PlaylistCreationEntry(id = "fake-import", label = "假导入入口", description = "测试贡献", priority = 2),
                PlaylistCreationEntry(id = "disabled-entry", label = "不可用入口", enabled = false, priority = 8),
            )
        }
        registry.register { listOf(PlaylistCreationEntry(id = "manual", label = "新建歌单", priority = 1)) }
        registry.registerHandler("fake-import") { invoked += it.hashCode().toString() }

        val entries = registry.entriesFor(context)
        assertEquals(listOf("disabled-entry", "fake-import", "manual"), entries.map { it.id })
        assertTrue(registry.perform("fake-import", context))
        assertFalse(registry.perform("disabled-entry", context))
        assertFalse(registry.perform("manual", context))
        assertEquals(1, invoked.size)
    }

    @Test
    fun playlistActionRegistryIsDrivenByTargetCapabilities() {
        val registry = PlaylistActionRegistry()
        val invoked = mutableListOf<PlaylistActionTarget>()
        registry.register { target ->
            buildList {
                add(PlaylistActionSpec(id = "rename", label = "重命名", priority = 2))
                if ("rescan" in target.capabilities) {
                    add(PlaylistActionSpec(id = "rescan", label = "重新扫描", priority = 4))
                }
                if (target.isLocal) {
                    add(
                        PlaylistActionSpec(
                            id = "delete",
                            label = "删除歌单",
                            destructive = true,
                            confirmationMessage = "删除后不可恢复",
                            priority = 0,
                        ),
                    )
                }
            }
        }
        registry.registerHandler("rescan") { invoked += it }
        registry.registerHandler("delete") { invoked += it }

        val manual = PlaylistActionTarget(playlistId = "local-1", title = "手动歌单", isLocal = true)
        assertEquals(listOf("rename", "delete"), registry.actionsFor(manual).map { it.id })
        assertTrue(registry.perform("delete", manual))
        assertFalse(registry.perform("rescan", manual))

        val folder =
            PlaylistActionTarget(
                playlistId = "local-2",
                title = "文件夹歌单",
                originId = "folder",
                capabilities = setOf("rescan"),
                isLocal = true,
            )
        assertEquals(listOf("rescan", "rename", "delete"), registry.actionsFor(folder).map { it.id })
        assertTrue(registry.perform("rescan", folder))
        assertEquals(listOf(manual, folder), invoked)
        assertEquals("删除后不可恢复", registry.actionsFor(folder).first { it.id == "delete" }.confirmationMessage)
    }

    @Test
    fun playlistOpenRegistryPicksFirstMatchingRuleAndReportsUnhandled() {
        val registry = PlaylistOpenRegistry()
        val opened = mutableListOf<String>()
        registry.register(
            matches = { playlist -> playlist.kind == PlaylistKindUi.Local },
            open = { playlist -> opened += "local:${playlist.title}" },
        )
        registry.register(
            matches = { true },
            open = { playlist -> opened += "detail:${playlist.title}" },
        )

        val local = PlaylistUi(id = 1, title = "本地收藏", kind = PlaylistKindUi.Local, stableKey = "local:1")
        val online = PlaylistUi(id = 2, title = "每日推荐", stableKey = "playlist:2")
        assertTrue(registry.open(local))
        assertTrue(registry.open(online))
        assertEquals(listOf("local:本地收藏", "detail:每日推荐"), opened)

        val empty = PlaylistOpenRegistry()
        assertFalse(empty.open(local))
    }

    @Test
    fun librarySectionRegistrySortsSpecsByOrderThenId() {
        val registry = LibrarySectionRegistry()
        registry.register(LibrarySectionSpec(id = "downloads", label = "下载", order = 3)) { }
        registry.register(LibrarySectionSpec(id = "playlists", label = "歌单", order = 0)) { }
        registry.register(LibrarySectionSpec(id = "local", label = "本地", order = 2)) { }
        registry.register(LibrarySectionSpec(id = "recent", label = "最近", order = 2)) { }

        assertEquals(listOf("playlists", "local", "recent", "downloads"), registry.specs().map { it.id })
        assertFalse(registry.specs().any { it.id == "missing" })
    }

    @Test
    fun playerActionRegistrySortsDeduplicatesAndFiltersHiddenActions() {
        val registry = PlayerActionRegistry()
        val invoked = mutableListOf<String>()
        registry.register { context ->
            buildList {
                add(
                    PlayerActionSpec(
                        id = "comments",
                        icon = Icons.Rounded.Subtitles,
                        label = "评论",
                        priority = 40,
                        isVisible = context.track.supportsComments,
                        onClick = { invoked += "comments" },
                    ),
                )
                add(
                    PlayerActionSpec(
                        id = "fake-share",
                        icon = Icons.Rounded.Subtitles,
                        label = "假分享",
                        priority = 5,
                        onClick = { invoked += "fake-share" },
                    ),
                )
                add(PlayerActionSpec(id = "blank", icon = Icons.Rounded.Subtitles, label = " "))
            }.filter { it.id != "blank" }
        }
        registry.register { context ->
            listOf(
                PlayerActionSpec(id = "comments", icon = Icons.Rounded.Subtitles, label = "旧评论", priority = 1),
                PlayerActionSpec(
                    id = "comments",
                    icon = Icons.Rounded.Subtitles,
                    label = "新评论",
                    priority = 50,
                    isVisible = context.track.supportsComments,
                    onClick = { invoked += "new-comments" },
                ),
            )
        }

        val netease = PlayerActionContext(track = track)
        val visible = registry.visibleActionsFor(netease)
        assertEquals(listOf("comments", "fake-share"), visible.map { it.id })
        assertEquals("新评论", visible.first().label)
        visible.forEach { it.onClick() }
        assertEquals(listOf("new-comments", "fake-share"), invoked)

        val qq = PlayerActionContext(track = track.copy(platformId = "tx", platformLabel = "QQ 音乐"))
        assertEquals(listOf("fake-share"), registry.visibleActionsFor(qq).map { it.id })
        assertTrue(registry.actionsFor(qq).any { it.id == "comments" && !it.isVisible })

        val kugou = PlayerActionContext(track = track.copy(platformId = "kg", platformLabel = "酷狗音乐"))
        assertFalse(registry.actionsFor(kugou).first { it.id == "comments" }.isVisible)
        val local = PlayerActionContext(track = track.copy(platformId = "local", platformLabel = "本地", isLocal = true))
        assertTrue(registry.visibleActionsFor(local).any { it.id == "comments" })
    }
}
