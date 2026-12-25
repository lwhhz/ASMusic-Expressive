@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.ConfirmDialogState
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.PlaylistCard
import com.asmusic.expressive.ui.components.SectionHeader
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.components.TrackRow
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.registry.BadgeSpec
import com.asmusic.expressive.ui.registry.LibrarySectionRegistry
import com.asmusic.expressive.ui.registry.LibrarySectionScope
import com.asmusic.expressive.ui.registry.LibrarySectionSpec

internal const val LIBRARY_SECTION_PLAYLISTS = "playlists"
internal const val LIBRARY_SECTION_RECENT = "recent"
internal const val LIBRARY_SECTION_LOCAL = "local"
internal const val LIBRARY_SECTION_DOWNLOADS = "downloads"

/**
 * 音乐库四个内置分区：只注册描述与内容，`LibraryScreen` 不写死分区、分区顺序或分区内容。
 * 后续新增分区（如文件夹、导入）时在此文件或新贡献者中注册即可。
 */
internal fun registerDefaultLibrarySections(registry: LibrarySectionRegistry) {
    registry.register(LibrarySectionSpec(id = LIBRARY_SECTION_PLAYLISTS, label = "歌单", order = 0)) { scope ->
        playlistsSection(scope)
    }
    registry.register(LibrarySectionSpec(id = LIBRARY_SECTION_RECENT, label = "最近", order = 1)) { scope ->
        recentSection(scope)
    }
    registry.register(LibrarySectionSpec(id = LIBRARY_SECTION_LOCAL, label = "本地", order = 2)) { scope ->
        localSection(scope)
    }
    registry.register(LibrarySectionSpec(id = LIBRARY_SECTION_DOWNLOADS, label = "下载", order = 3)) { scope ->
        downloadsSection(scope)
    }
}

private fun LazyListScope.playlistsSection(scope: LibrarySectionScope) {
    val data = scope.data
    val controller = scope.controller
    val badges = scope.registries.badges
    // 在线歌单与用户本地歌单统一展示在「我的歌单」，用 Card 上的来源 badge 区分。
    val merged = data.playlists + data.localPlaylists
    item(key = "liked-card") {
        LikedCard(
            count = data.liked.size,
            onClick = { controller.push(AppRoute.LikedDetail) },
        )
    }
    item(key = "playlists-title") {
        SectionHeader(
            title = "我的歌单",
            actionLabel = "新建 / 添加",
            onAction = { controller.openPlaylistCreation(data.localPlaylists) },
        )
    }
    if (merged.isEmpty()) {
        item(key = "playlists-empty") {
            EmptyBlock(
                title = "还没有歌单",
                body = "点右上角「新建 / 添加」创建本地歌单，或登录后同步个人歌单。",
            )
        }
    } else {
        playlistGrid(
            prefix = "pl",
            playlists = merged,
            columns = scope.columns,
            badgesFor = { playlist -> badges.badgesFor(playlist.toBadgeSubject()) },
        ) { playlist ->
            if (playlist.kind == PlaylistKindUi.Local) {
                controller.push(AppRoute.LocalPlaylistDetail(playlist))
            } else {
                controller.push(AppRoute.PlaylistDetail(playlist))
            }
        }
    }
}

private fun LazyListScope.recentSection(scope: LibrarySectionScope) {
    val data = scope.data
    val controller = scope.controller
    val state = scope.state
    if (data.recent.isEmpty()) {
        item(key = "recent-empty") {
            EmptyBlock(title = "还没有播放记录", body = "听过的歌曲会自动出现在这里。")
        }
    } else {
        item(key = "recent-header") {
            SectionHeader(
                title = "最近播放",
                actionLabel = "播放全部",
                onAction = { controller.playAll(data.recent) },
            )
        }
        items(data.recent, key = { "recent-${it.key}" }) { track ->
            val current = state.player.current?.key == track.key
            TrackRow(
                track = track,
                isCurrent = current,
                isPlaying = current && state.player.isPlaying,
                onClick = { controller.playFrom(data.recent, track) },
            )
        }
    }
}

private fun LazyListScope.localSection(scope: LibrarySectionScope) {
    val data = scope.data
    val controller = scope.controller
    val state = scope.state
    if (!data.hasPermission) {
        item(key = "local-permission") { LocalPermissionCard(onRequest = controller::requestLocalPermission) }
    }
    if (data.localTracks.isNotEmpty()) {
        item(key = "local-tracks-title") {
            SectionHeader(
                title = "本地歌曲",
                actionLabel = "播放全部",
                onAction = { controller.playAll(data.localTracks) },
            )
        }
        items(data.localTracks, key = { "local-${it.key}" }) { track ->
            val current = state.player.current?.key == track.key
            TrackRow(
                track = track,
                isCurrent = current,
                isPlaying = current && state.player.isPlaying,
                onClick = { controller.playFrom(data.localTracks, track) },
            )
        }
    }
    if (data.localTracks.isEmpty()) {
        item(key = "local-empty") {
            EmptyBlock(
                title = "没有找到本地音乐",
                body = if (data.hasPermission) "设备里暂时没有可扫描的音频文件。" else "允许访问本地音乐后，会自动扫描设备中的音频。",
                actionLabel = if (data.hasPermission) null else "允许访问",
                onAction = if (data.hasPermission) null else controller::requestLocalPermission,
            )
        }
    }
}

private fun LazyListScope.downloadsSection(scope: LibrarySectionScope) {
    val data = scope.data
    val controller = scope.controller
    val state = scope.state
    if (data.downloaded.isEmpty()) {
        item(key = "downloaded-empty") {
            EmptyBlock(
                title = "还没有下载的歌曲",
                body = "在歌曲或歌单页面点击下载，离线歌曲会出现在这里。",
            )
        }
    } else {
        item(key = "downloaded-header") {
            SectionHeader(
                title = "已下载",
                actionLabel = "播放全部",
                onAction = { controller.playAll(data.downloaded) },
            )
        }
        items(data.downloaded, key = { "down-${it.key}" }) { track ->
            val current = state.player.current?.key == track.key
            TrackRow(
                track = track,
                isCurrent = current,
                isPlaying = current && state.player.isPlaying,
                onClick = { controller.playFrom(data.downloaded, track) },
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = track.durationText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        IconButton(
                            onClick = {
                                controller.confirmAction(
                                    ConfirmDialogState(
                                        title = "删除已下载歌曲？",
                                        message = "《${track.title}》将从设备中移除，同时清除下载记录，之后需要重新下载。",
                                        confirmLabel = "删除",
                                        destructive = true,
                                        onConfirm = { controller.deleteDownload(track) },
                                    ),
                                )
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除下载：${track.title}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                },
            )
        }
    }
}

private fun LazyListScope.playlistGrid(
    prefix: String,
    playlists: List<PlaylistUi>,
    columns: Int,
    badgesFor: (PlaylistUi) -> List<BadgeSpec> = { emptyList() },
    onClick: (PlaylistUi) -> Unit,
) {
    items(
        playlists.chunked(columns.coerceAtLeast(1)),
        key = { row -> "$prefix-${row.joinToString("|") { it.stableKey }}" },
    ) { row ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            row.forEach { playlist ->
                PlaylistCard(
                    playlist = playlist,
                    modifier = Modifier.weight(1f),
                    badges = badgesFor(playlist),
                    onClick = { onClick(playlist) },
                )
            }
            if (row.size < columns) repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun LikedCard(
    count: Int,
    onClick: () -> Unit,
) {
    ShapedPanel(
        onClick = onClick,
        modifier = Modifier.padding(horizontal = AppSpacing.md).widthIn(max = 640.dp).fillMaxWidth(),
        shape = ExpressiveShapes.container("liked-card"),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = MaterialShapes.SoftBurst.toShape(),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("我喜欢的音乐", style = MaterialTheme.typography.titleLargeEmphasized)
                Text(
                    if (count > 0) "$count 首歌曲" else "还没有喜欢的歌曲",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.72f),
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null)
        }
    }
}

@Composable
private fun LocalPermissionCard(onRequest: () -> Unit) {
    ShapedPanel(
        modifier = Modifier.padding(horizontal = AppSpacing.md).widthIn(max = 640.dp).fillMaxWidth(),
        shape = ExpressiveShapes.container("local-permission"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("允许访问本地音乐", style = MaterialTheme.typography.titleMediumEmphasized)
            Text(
                "授权后才会扫描设备里的音频文件，未授权时不会读取任何本地媒体。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onRequest) { Text("授权访问") }
        }
    }
}
