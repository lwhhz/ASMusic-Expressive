package com.asmusic.expressive.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.port.ImportFlowArguments
import com.asmusic.expressive.ui.port.ImportFlowIds
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.registry.BADGE_ATTR_SUBJECT_KIND
import com.asmusic.expressive.ui.registry.BADGE_SUBJECT_TRACK
import com.asmusic.expressive.ui.registry.BadgeSpec
import com.asmusic.expressive.ui.registry.BadgeTone
import com.asmusic.expressive.ui.registry.ExpressiveRegistries
import com.asmusic.expressive.ui.registry.PlayerActionSpec
import com.asmusic.expressive.ui.registry.PlaylistActionSpec
import com.asmusic.expressive.ui.registry.PlaylistCapabilityIds
import com.asmusic.expressive.ui.registry.PlaylistCreationEntry
import com.asmusic.expressive.ui.registry.PlaylistOriginIds
import com.asmusic.expressive.ui.registry.TrackActionSpec
import com.asmusic.expressive.ui.screens.AboutScreen
import com.asmusic.expressive.ui.screens.AccountsScreen
import com.asmusic.expressive.ui.screens.AlbumDetailScreen
import com.asmusic.expressive.ui.screens.ArtistDetailScreen
import com.asmusic.expressive.ui.screens.ChartsScreen
import com.asmusic.expressive.ui.screens.HotPlaylistsScreen
import com.asmusic.expressive.ui.screens.ImportScreen
import com.asmusic.expressive.ui.screens.LikedDetailScreen
import com.asmusic.expressive.ui.screens.LocalFolderScreen
import com.asmusic.expressive.ui.screens.LocalPlaylistDetailScreen
import com.asmusic.expressive.ui.screens.NewAlbumsScreen
import com.asmusic.expressive.ui.screens.PlaylistDetailScreen
import com.asmusic.expressive.ui.screens.ScriptsScreen
import com.asmusic.expressive.ui.screens.SearchScreen
import com.asmusic.expressive.ui.screens.SelfCheckScreen
import com.asmusic.expressive.ui.screens.SettingsScreen
import com.asmusic.expressive.ui.screens.StatsScreen
import com.asmusic.expressive.ui.screens.registerDefaultLibrarySections

/** 歌单标签查询属性：`BadgeSubject.attributes` 中记录歌单来源的键。 */
internal const val BADGE_ATTR_ORIGIN_ID = "originId"

/**
 * 组合根：在这里组装全部扩展注册项。
 * 新增页面、音乐库分区、歌曲动作、歌单动作或标签贡献时，只在本文件追加注册，
 * 不修改 `ExpressiveApp` 的中央路由分发，也不修改音乐库页面结构。
 */
internal fun buildExpressiveRegistries(controller: AppController): ExpressiveRegistries =
    ExpressiveRegistries().apply {
        registerDefaultDestinations()
        registerDefaultLibrarySections(librarySections)
        registerDefaultPlaylistOpenRules(controller)
        registerDefaultBadges()
        registerDefaultPlaylistCreation(controller)
        registerDefaultPlaylistActions(controller)
        registerDefaultTrackActions(controller)
        registerDefaultPlayerActions(controller)
    }

private fun ExpressiveRegistries.registerDefaultDestinations() {
    destinations.register<AppRoute.Search> { _, controller, _ -> SearchScreen(controller) }
    destinations.register<AppRoute.PlaylistDetail> { route, controller, state ->
        PlaylistDetailScreen(route, controller, state)
    }
    destinations.register<AppRoute.AlbumDetail> { route, controller, state ->
        AlbumDetailScreen(route, controller, state)
    }
    destinations.register<AppRoute.ArtistDetail> { route, controller, state ->
        ArtistDetailScreen(route, controller, state)
    }
    destinations.register<AppRoute.LocalPlaylistDetail> { route, controller, state ->
        LocalPlaylistDetailScreen(route, controller, state)
    }
    destinations.register<AppRoute.LocalFolder> { route, controller, state ->
        LocalFolderScreen(route, controller, state)
    }
    destinations.register<AppRoute.LikedDetail> { _, controller, state -> LikedDetailScreen(controller, state) }
    destinations.register<AppRoute.HotPlaylists> { _, controller, state -> HotPlaylistsScreen(controller, state) }
    destinations.register<AppRoute.NewAlbums> { _, controller, state -> NewAlbumsScreen(controller, state) }
    destinations.register<AppRoute.Charts> { _, controller, state -> ChartsScreen(controller, state) }
    destinations.register<AppRoute.Settings> { _, controller, state -> SettingsScreen(controller, state) }
    destinations.register<AppRoute.About> { _, controller, _ -> AboutScreen(controller) }
    destinations.register<AppRoute.Accounts> { _, controller, state -> AccountsScreen(controller, state) }
    destinations.register<AppRoute.Stats> { _, controller, state -> StatsScreen(controller, state) }
    destinations.register<AppRoute.SelfCheck> { _, controller, state -> SelfCheckScreen(controller, state) }
    destinations.register<AppRoute.Scripts> { _, controller, _ -> ScriptsScreen(controller) }
    destinations.register<AppRoute.ImportProgress> { route, controller, state ->
        ImportScreen(route, controller, state)
    }
}

/** 歌单卡片打开规则：本地歌单进入本地歌单详情，其余歌单进入通用歌单详情；共享列表页不判断类型。 */
private fun ExpressiveRegistries.registerDefaultPlaylistOpenRules(controller: AppController) {
    playlistOpen.register(
        matches = { playlist -> playlist.kind == PlaylistKindUi.Local },
        open = { playlist -> controller.push(AppRoute.LocalPlaylistDetail(playlist)) },
    )
    playlistOpen.register(
        matches = { true },
        open = { playlist -> controller.push(AppRoute.PlaylistDetail(playlist)) },
    )
}

/** 默认歌曲动作：任意歌曲可「添加到歌单」；位于本地歌单详情时可按当前位置「上移 / 下移」或「从当前歌单移除」。 */
private fun ExpressiveRegistries.registerDefaultTrackActions(controller: AppController) {
    trackActions.register { context ->
        buildList {
            add(
                TrackActionSpec(
                    id = "add-to-playlist",
                    label = "添加到歌单",
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    priority = 10,
                ),
            )
            if (context.track.canEditLocalTags) {
                add(
                    TrackActionSpec(
                        id = "edit-local-tags",
                        label = "用 Lyrico 编辑标签",
                        icon = Icons.Rounded.Edit,
                        priority = 6,
                        contentDescription = "在 Lyrico 中编辑本地歌曲标签",
                    ),
                )
            }
            if ((context.localPlaylistId != null || context.onlinePlaylistId != null) && context.orderedTrackKeys.isNotEmpty()) {
                val index = context.orderedTrackKeys.indexOf(context.track.key)
                if (index > 0) {
                    add(
                        TrackActionSpec(
                            id = "move-up",
                            label = "上移",
                            icon = Icons.Rounded.KeyboardArrowUp,
                            priority = 8,
                        ),
                    )
                }
                if (index >= 0 && index < context.orderedTrackKeys.lastIndex) {
                    add(
                        TrackActionSpec(
                            id = "move-down",
                            label = "下移",
                            icon = Icons.Rounded.KeyboardArrowDown,
                            priority = 7,
                        ),
                    )
                }
                add(
                    TrackActionSpec(
                        id = "remove-from-playlist",
                        label = "从当前歌单移除",
                        icon = Icons.Rounded.RemoveCircleOutline,
                        priority = 5,
                    ),
                )
            }
        }
    }
    trackActions.registerHandler("add-to-playlist") { context -> controller.openAddToPlaylist(context.track) }
    trackActions.registerHandler("edit-local-tags") { context -> controller.editLocalTags(context.track) }
    trackActions.registerHandler("move-up") { context ->
        val onlineId = context.onlinePlaylistId
        if (onlineId != null) {
            controller.moveOnlinePlaylistTrack(onlineId, context.orderedTrackKeys, context.track.key, offset = -1)
        } else {
            val playlistId = context.localPlaylistId ?: return@registerHandler
            controller.moveLocalPlaylistTrack(playlistId, context.orderedTrackKeys, context.track.key, offset = -1)
        }
    }
    trackActions.registerHandler("move-down") { context ->
        val onlineId = context.onlinePlaylistId
        if (onlineId != null) {
            controller.moveOnlinePlaylistTrack(onlineId, context.orderedTrackKeys, context.track.key, offset = 1)
        } else {
            val playlistId = context.localPlaylistId ?: return@registerHandler
            controller.moveLocalPlaylistTrack(playlistId, context.orderedTrackKeys, context.track.key, offset = 1)
        }
    }
    trackActions.registerHandler("remove-from-playlist") { context ->
        val onlineId = context.onlinePlaylistId
        if (onlineId != null) {
            controller.removeTrackFromOnlinePlaylist(onlineId, context.track)
        } else {
            val playlistId = context.localPlaylistId ?: return@registerHandler
            controller.removeTrackFromLocalPlaylist(playlistId, context.track)
        }
    }
}

/** 播放页工具栏默认动作：评论（按歌曲评论区能力显隐）、歌词、下载、分享歌词海报。 */
private fun ExpressiveRegistries.registerDefaultPlayerActions(controller: AppController) {
    playerActions.register { context ->
        val track = context.track
        buildList {
            add(
                PlayerActionSpec(
                    id = "comments",
                    icon = Icons.Rounded.ChatBubble,
                    label = "评论",
                    priority = 40,
                    isVisible = track.supportsComments,
                    onClick = context.onOpenComments,
                    contentDescription = "查看评论",
                    iconOffsetY = 1.5.dp,
                ),
            )
            add(
                PlayerActionSpec(
                    id = "lyrics",
                    icon = Icons.Rounded.Subtitles,
                    label = "歌词",
                    priority = 30,
                    onClick = context.onOpenLyrics,
                    contentDescription =
                        if (context.hasLyrics) "查看完整歌词" else context.lyricsMessage ?: "歌词",
                    tintAlpha = if (context.hasLyrics) 1f else 0.58f,
                ),
            )
            add(
                PlayerActionSpec(
                    id = "download",
                    icon = if (context.downloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                    label = "下载",
                    priority = 20,
                    onClick = {
                        if (context.downloaded) {
                            controller.showMessage("已下载，可在音乐库的下载页管理")
                        } else {
                            controller.requestDownload(listOf(track))
                        }
                    },
                    contentDescription = "下载歌曲",
                ),
            )
            add(
                PlayerActionSpec(
                    id = "share-lyrics-poster",
                    icon = Icons.Rounded.Share,
                    label = "分享歌词海报",
                    priority = 10,
                    onClick = {
                        controller.ports.lyrics.sharePoster(
                            track,
                            context.currentLyricText(),
                            context.currentLyricTranslation(),
                        )
                        controller.showMessage("正在准备歌词分享图")
                    },
                    contentDescription = "分享歌词海报",
                ),
            )
        }
    }
}

/** 默认来源 / 本地标签：歌单卡片与详情只读 [BadgeSubject]；链接导入歌单只保留「本地」标签。 */
private fun ExpressiveRegistries.registerDefaultBadges() {
    // 第三方平台来源：由映射层在 BadgeSubject.sourceLabels 里给出展示名（网易云 / 本地为空）；
    // 合并歌曲只输出一个胶囊，组件不识别平台枚举。
    badges.register { subject ->
        val labels =
            subject.sourceLabels
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
        if (labels.isEmpty()) {
            emptyList()
        } else {
            val isTrack = subject.attributes[BADGE_ATTR_SUBJECT_KIND] == BADGE_SUBJECT_TRACK
            listOf(
                BadgeSpec(
                    id = "platform-source",
                    text = labels.joinToString(" · "),
                    tone = BadgeTone.Source,
                    contentDescription =
                        if (isTrack) {
                            "非网易云歌曲，来源：${labels.joinToString("、")}"
                        } else {
                            "来源：${labels.joinToString("、")}"
                        },
                    priority = 8,
                ),
            )
        }
    }
    badges.register { subject ->
        buildList {
            if (subject.isLocal) {
                add(
                    BadgeSpec(
                        id = "local",
                        text = "本地",
                        tone = BadgeTone.Accent,
                        contentDescription = "本地歌单，仅保存在本机",
                        priority = 10,
                    ),
                )
            }
            when (subject.attributes[BADGE_ATTR_ORIGIN_ID]) {
                PlaylistOriginIds.FOLDER -> {
                    add(
                        BadgeSpec(
                            id = "origin-folder",
                            text = "文件夹",
                            tone = BadgeTone.Neutral,
                            contentDescription = "来源：设备文件夹",
                            priority = 5,
                        ),
                    )
                }
            }
        }
    }
}

/** 默认歌单创建入口：手动新建、从文件夹创建与导入歌单链接；后续导入方式继续以贡献者形式追加。 */
private fun ExpressiveRegistries.registerDefaultPlaylistCreation(controller: AppController) {
    playlistCreation.register {
        listOf(
            PlaylistCreationEntry(
                id = "online-manual",
                label = "新建网易云歌单",
                description = "创建到你的网易云账号，多设备同步，可继续添加歌曲与排序",
                priority = 11,
            ),
            PlaylistCreationEntry(
                id = "manual",
                label = "新建歌单",
                description = "创建一个空白本地歌单，之后可以把任意歌曲添加进来",
                priority = 10,
            ),
            PlaylistCreationEntry(
                id = "folder",
                label = "从文件夹创建本地歌单",
                description = "选择设备里的文件夹，递归扫描其中的音频并生成本地歌单",
                icon = Icons.Rounded.FolderOpen,
                priority = 9,
                contentDescription = "从文件夹创建本地歌单",
            ),
            PlaylistCreationEntry(
                id = "link-import",
                label = "导入歌单链接",
                description = "粘贴歌单分享链接，自动识别并匹配可播歌曲，保存为本地歌单",
                icon = Icons.Rounded.Link,
                priority = 8,
                contentDescription = "导入歌单链接",
            ),
        )
    }
    playlistCreation.registerHandler("online-manual") {
        controller.requestTextInput(
            TextInputDialogState(
                title = "新建网易云歌单",
                label = "歌单名称",
                confirmLabel = "创建",
                onConfirm = controller::createOnlinePlaylist,
            ),
        )
    }
    playlistCreation.registerHandler("manual") {
        controller.requestTextInput(
            TextInputDialogState(
                title = "新建歌单",
                label = "歌单名称",
                confirmLabel = "创建",
                onConfirm = controller::createLocalPlaylist,
            ),
        )
    }
    playlistCreation.registerHandler("folder") {
        controller.startImportFlow(ImportFlowIds.FOLDER_PLAYLIST)
    }
    playlistCreation.registerHandler("link-import") {
        controller.startImportFlow(ImportFlowIds.PLAYLIST_LINK_IMPORT)
    }
}

/** 默认歌单管理动作：本地歌单支持重命名、在本地歌单中上移 / 下移与删除；来源能力驱动重扫 / 重新授权。 */
private fun ExpressiveRegistries.registerDefaultPlaylistActions(controller: AppController) {
    playlistActions.register { target ->
        if (!target.isLocal) {
            emptyList()
        } else {
            buildList {
                add(
                    PlaylistActionSpec(
                        id = "playlist-cover-shape",
                        label = "自定义封面形状",
                        icon = Icons.Rounded.Category,
                        priority = 11,
                    ),
                )
                add(
                    PlaylistActionSpec(
                        id = "rename",
                        label = "重命名",
                        icon = Icons.Rounded.Edit,
                        priority = 10,
                    ),
                )
                if (PlaylistCapabilityIds.RESCAN in target.capabilities) {
                    add(
                        PlaylistActionSpec(
                            id = "folder-rescan",
                            label = "重新扫描",
                            icon = Icons.Rounded.Refresh,
                            priority = 9,
                            contentDescription = "重新扫描文件夹并更新歌单",
                        ),
                    )
                }
                if (target.orderIndex > 0) {
                    add(
                        PlaylistActionSpec(
                            id = "move-up",
                            label = "上移歌单",
                            icon = Icons.Rounded.KeyboardArrowUp,
                            priority = 8,
                        ),
                    )
                }
                if (target.orderIndex >= 0 && target.orderIndex < target.orderCount - 1) {
                    add(
                        PlaylistActionSpec(
                            id = "move-down",
                            label = "下移歌单",
                            icon = Icons.Rounded.KeyboardArrowDown,
                            priority = 7,
                        ),
                    )
                }
                if (PlaylistCapabilityIds.ADAPT_METADATA in target.capabilities) {
                    add(
                        PlaylistActionSpec(
                            id = "folder-adapt",
                            label = "联网适配",
                            icon = Icons.Rounded.Search,
                            priority = 7,
                            contentDescription = "联网匹配歌曲的标题、歌手、专辑与封面",
                        ),
                    )
                }
                if (PlaylistCapabilityIds.REMATCH_UNMATCHED in target.capabilities) {
                    add(
                        PlaylistActionSpec(
                            id = "link-rematch",
                            label = "重新匹配未匹配项",
                            icon = Icons.Rounded.Refresh,
                            priority = 7,
                            contentDescription = "重新匹配导入歌单时未匹配到的歌曲",
                        ),
                    )
                }
                if (PlaylistCapabilityIds.REAUTHORIZE in target.capabilities) {
                    add(
                        PlaylistActionSpec(
                            id = "folder-reauthorize",
                            label = "重新授权",
                            icon = Icons.Rounded.FolderOpen,
                            priority = 6,
                            contentDescription = "重新选择并授权文件夹",
                        ),
                    )
                }
                add(
                    PlaylistActionSpec(
                        id = "delete",
                        label = "删除歌单",
                        icon = Icons.Rounded.DeleteOutline,
                        destructive = true,
                        priority = 0,
                        confirmationMessage = "删除后不可恢复；歌单里的歌曲、下载与本地文件不会被删除。",
                        confirmationConfirmLabel = "删除",
                    ),
                )
            }
        }
    }
    playlistActions.register { target ->
        if (target.isLocal) {
            emptyList()
        } else {
            buildList {
                // 「我的歌单」里的在线歌单：本人创建的（可编辑歌曲）或已收藏（订阅）的歌单。
                val inMyPlaylists =
                    target.subscribed || PlaylistCapabilityIds.EDIT_TRACKS in target.capabilities
                if (inMyPlaylists) {
                    add(
                        PlaylistActionSpec(
                            id = "playlist-cover-shape",
                            label = "自定义封面形状",
                            icon = Icons.Rounded.Category,
                            priority = 11,
                        ),
                    )
                }
                if (PlaylistCapabilityIds.SUBSCRIBE in target.capabilities) {
                    if (target.subscribed) {
                        add(
                            PlaylistActionSpec(
                                id = "playlist-unsubscribe",
                                label = "取消收藏歌单",
                                icon = Icons.Rounded.Favorite,
                                priority = 10,
                                confirmationMessage = "取消收藏后，这张歌单会从你的音乐库移除；已下载的歌曲不会受影响。",
                                confirmationConfirmLabel = "取消收藏",
                            ),
                        )
                    } else {
                        add(
                            PlaylistActionSpec(
                                id = "playlist-subscribe",
                                label = "收藏歌单",
                                icon = Icons.Rounded.FavoriteBorder,
                                priority = 10,
                            ),
                        )
                    }
                }
            }
        }
    }
    playlistActions.registerHandler("playlist-cover-shape") { target ->
        controller.openPlaylistCoverShape(
            PlaylistCoverShapeTarget(stableKey = target.stableKey, title = target.title),
        )
    }
    playlistActions.registerHandler("playlist-subscribe") { target ->
        val playlistId = target.playlistId.toLongOrNull() ?: return@registerHandler
        controller.setPlaylistSubscribed(playlistId, target.title, subscribe = true)
    }
    playlistActions.registerHandler("playlist-unsubscribe") { target ->
        val playlistId = target.playlistId.toLongOrNull() ?: return@registerHandler
        controller.setPlaylistSubscribed(playlistId, target.title, subscribe = false)
    }
    playlistActions.registerHandler("rename") { target ->
        controller.requestTextInput(
            TextInputDialogState(
                title = "重命名歌单",
                label = "歌单名称",
                confirmLabel = "保存",
                initialValue = target.title,
                onConfirm = { name -> controller.renameLocalPlaylist(target.playlistId, name) },
            ),
        )
    }
    playlistActions.registerHandler("move-up") { target -> controller.moveLocalPlaylist(target.playlistId, offset = -1) }
    playlistActions.registerHandler("move-down") { target -> controller.moveLocalPlaylist(target.playlistId, offset = 1) }
    playlistActions.registerHandler("folder-rescan") { target ->
        controller.startImportFlow(
            flowId = ImportFlowIds.FOLDER_RESCAN,
            arguments = mapOf(ImportFlowArguments.PLAYLIST_ID to target.playlistId),
        )
    }
    playlistActions.registerHandler("folder-reauthorize") { target ->
        controller.startImportFlow(
            flowId = ImportFlowIds.FOLDER_REAUTH,
            arguments = mapOf(ImportFlowArguments.PLAYLIST_ID to target.playlistId),
        )
    }
    playlistActions.registerHandler("folder-adapt") { target ->
        controller.startImportFlow(
            flowId = ImportFlowIds.FOLDER_ADAPT,
            arguments = mapOf(ImportFlowArguments.PLAYLIST_ID to target.playlistId),
        )
    }
    playlistActions.registerHandler("link-rematch") { target ->
        controller.startImportFlow(
            flowId = ImportFlowIds.PLAYLIST_LINK_REMATCH,
            arguments = mapOf(ImportFlowArguments.PLAYLIST_ID to target.playlistId),
        )
    }
    playlistActions.registerHandler("delete") { target ->
        controller.deleteLocalPlaylist(target.playlistId, target.title)
    }
}
