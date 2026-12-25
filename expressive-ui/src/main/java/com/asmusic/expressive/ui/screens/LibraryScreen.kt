@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.ExpressiveSegmentedControl
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.PageTitle
import com.asmusic.expressive.ui.components.PlaylistCard
import com.asmusic.expressive.ui.components.SectionHeader
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.components.TrackRow
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.responsiveGridColumns
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.LibraryPort
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private data class LibraryData(
    val playlists: List<PlaylistUi>,
    val liked: List<TrackUi>,
    val recent: List<TrackUi>,
    val localPlaylists: List<PlaylistUi>,
    val localTracks: List<TrackUi>,
    val downloaded: List<TrackUi>,
    val hasPermission: Boolean,
)

private suspend fun loadLibrary(library: LibraryPort): LibraryData =
    coroutineScope {
        val playlists = async { library.personalPlaylists() }
        val liked = async { library.likedTracks() }
        val recent = async { library.recentTracks() }
        val localPlaylists = async { library.localPlaylists() }
        val localTracks = async { library.localTracks() }
        val downloaded = async { library.downloadedTracks() }
        LibraryData(
            playlists = playlists.await(),
            liked = liked.await(),
            recent = recent.await(),
            localPlaylists = localPlaylists.await(),
            localTracks = localTracks.await(),
            downloaded = downloaded.await(),
            hasPermission = library.hasLocalPermission(),
        )
    }

@Composable
fun LibraryScreen(
    controller: AppController,
    state: AppUiState,
) {
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    var pendingDelete by remember { mutableStateOf<TrackUi?>(null) }
    val tabs = remember { listOf("歌单", "最近", "本地", "下载") }
    val load = rememberLoad("library", state.refreshToken) { loadLibrary(controller.ports.library) }
    val scope = rememberCoroutineScope()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = responsiveGridColumns(maxWidth)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = AppSpacing.xs, bottom = 116.dp + LocalBottomOverlayInset.current),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            item(key = "header") {
                PageTitle(
                    title = "音乐库",
                    subtitle = "收藏、最近与这台设备上的声音",
                    actions = {
                        IconButton(onClick = { controller.push(AppRoute.Search) }) {
                            Icon(Icons.Rounded.Search, contentDescription = "搜索")
                        }
                        IconButton(onClick = controller::refresh) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
                        }
                    },
                )
            }
            item(key = "tabs") {
                ExpressiveSegmentedControl(
                    options = tabs.mapIndexed { index, label -> index to label },
                    selected = selectedIndex,
                    onSelect = { selectedIndex = it },
                    modifier = Modifier.padding(horizontal = AppSpacing.md),
                )
            }
            when (load) {
                LoadState.Loading -> {
                    item(key = "loading") { LoadingBlock("正在整理音乐库") }
                }

                is LoadState.Failure -> {
                    item(key = "failure") {
                        ErrorBlock(message = load.message, onRetry = controller::refresh)
                    }
                }

                is LoadState.Success -> {
                    val data = load.value
                    when (selectedIndex) {
                        0 -> {
                            item(key = "liked-card") {
                                LikedCard(
                                    count = data.liked.size,
                                    onClick = { controller.push(AppRoute.LikedDetail) },
                                )
                            }
                            if (data.playlists.isEmpty()) {
                                item(key = "playlists-empty") {
                                    EmptyBlock(title = "还没有歌单", body = "登录后同步个人歌单，或从发现页收藏喜欢的歌单。")
                                }
                            } else {
                                item(key = "playlists-title") { SectionHeader("我的歌单") }
                                items(
                                    data.playlists.chunked(columns),
                                    key = { row -> "pl-${row.joinToString("|") { it.stableKey }}" },
                                ) { row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        row.forEach { playlist ->
                                            PlaylistCard(
                                                playlist = playlist,
                                                modifier = Modifier.weight(1f),
                                                onClick = { controller.push(AppRoute.PlaylistDetail(playlist)) },
                                            )
                                        }
                                        if (row.size < columns) repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }

                        1 -> {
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

                        2 -> {
                            if (!data.hasPermission) {
                                item(key = "local-permission") {
                                    LocalPermissionCard(
                                        onRequest = {
                                            scope.launch {
                                                val granted =
                                                    runCatching { controller.ports.library.requestLocalPermission() }.getOrDefault(
                                                        false,
                                                    )
                                                if (granted) {
                                                    controller.refresh()
                                                } else {
                                                    controller.showMessage("没有获得本地音乐权限，可稍后在系统设置中开启")
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                            if (data.localPlaylists.isNotEmpty()) {
                                item(key = "local-playlists-title") { SectionHeader("本地歌单") }
                                items(
                                    data.localPlaylists.chunked(columns),
                                    key = { row -> "local-pl-${row.joinToString("|") { it.stableKey }}" },
                                ) { row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        row.forEach { playlist ->
                                            PlaylistCard(
                                                playlist = playlist,
                                                modifier = Modifier.weight(1f),
                                                onClick = { controller.push(AppRoute.LocalPlaylistDetail(playlist)) },
                                            )
                                        }
                                        if (row.size < columns) repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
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
                            if (data.localPlaylists.isEmpty() && data.localTracks.isEmpty()) {
                                item(key = "local-empty") {
                                    EmptyBlock(
                                        title = "没有找到本地音乐",
                                        body = if (data.hasPermission) "设备里暂时没有可扫描的音频文件。" else "允许访问本地音乐后，会自动扫描设备中的音频。",
                                        actionLabel = if (data.hasPermission) null else "允许访问",
                                        onAction =
                                            if (data.hasPermission) {
                                                null
                                            } else {
                                                {
                                                    scope.launch {
                                                        val granted =
                                                            runCatching { controller.ports.library.requestLocalPermission() }
                                                                .getOrDefault(
                                                                    false,
                                                                )
                                                        if (granted) controller.refresh() else controller.showMessage("未获得本地音乐权限")
                                                    }
                                                }
                                            },
                                    )
                                }
                            }
                        }

                        else -> {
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
                                                    onClick = { pendingDelete = track },
                                                    modifier = Modifier.size(40.dp),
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
                    }
                }
            }
        }
        val deleteTarget = pendingDelete
        if (deleteTarget != null) {
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text("删除已下载歌曲？") },
                text = { Text("《${deleteTarget.title}》将从设备中移除，同时清除下载记录，之后需要重新下载。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingDelete = null
                            controller.deleteDownload(deleteTarget)
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text("删除")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) { Text("取消") }
                },
            )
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
