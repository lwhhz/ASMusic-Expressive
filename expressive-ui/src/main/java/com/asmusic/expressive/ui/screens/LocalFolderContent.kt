package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.DetailTopBar
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.SectionHeader
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.components.TrackRow
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.port.LocalFolderCrumbUi
import com.asmusic.expressive.ui.port.LocalFolderEntryUi
import com.asmusic.expressive.ui.port.LocalFolderPageUi
import com.asmusic.expressive.ui.registry.LibrarySectionScope

@Composable
fun LocalFolderScreen(
    route: AppRoute.LocalFolder,
    controller: AppController,
    state: AppUiState,
) {
    val load =
        rememberLoad("local-folder", route.folderId, state.refreshToken) {
            controller.ports.library.localFolder(route.folderId)
        }
    val title =
        when (load) {
            is LoadState.Success -> load.value.title.ifBlank { "本地音乐" }
            else -> "本地音乐"
        }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title = title, onBack = controller::back)
        when (load) {
            LoadState.Loading -> {
                LoadingBlock("正在整理本地文件夹")
            }

            is LoadState.Failure -> {
                ErrorBlock(message = load.message, onRetry = controller::refresh)
            }

            is LoadState.Success -> {
                val page = load.value
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding =
                        PaddingValues(
                            top = AppSpacing.xs,
                            bottom = 140.dp + LocalBottomOverlayInset.current,
                        ),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                ) {
                    if (page.breadcrumbs.isNotEmpty()) {
                        item(key = "local-folder-crumbs") {
                            LocalFolderBreadcrumbs(
                                crumbs = page.breadcrumbs,
                                onOpen = controller::backToLocalFolder,
                            )
                        }
                    }
                    if (page.totalSongCount > 0) {
                        item(key = "local-folder-summary") {
                            SectionHeader(
                                title = "${page.totalSongCount} 首歌曲",
                                actionLabel = "播放全部",
                                onAction = { controller.playAll(page.allTracks) },
                            )
                        }
                    }
                    localFolderItems(
                        page = page,
                        keyPrefix = "local-folder-page",
                        controller = controller,
                        state = state,
                        emptyTitle = "这个文件夹里没有可播放的歌曲",
                        emptyBody = "文件可能已被移动或删除，返回上一级或点击刷新重试。",
                    )
                }
            }
        }
    }
}

@Composable
internal fun LocalFolderBreadcrumbs(
    crumbs: List<LocalFolderCrumbUi>,
    onOpen: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = AppSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        crumbs.forEachIndexed { index, crumb ->
            if (index > 0) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (index == crumbs.lastIndex) {
                Text(
                    text = crumb.label,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            } else {
                TextButton(
                    onClick = { onOpen(crumb.id) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = crumb.label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LocalFolderRow(
    folder: LocalFolderEntryUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ShapedPanel(
        shape = ExpressiveShapes.container("local-folder-${folder.id}"),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.md)
                .heightIn(min = 68.dp)
                .semantics { contentDescription = "打开文件夹 ${folder.name}" },
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShapedPanel(
                shape = ExpressiveShapes.container("local-folder-icon-${folder.id}"),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(44.dp),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${folder.songCount} 首歌曲",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

internal fun LazyListScope.localFolderItems(
    page: LocalFolderPageUi,
    keyPrefix: String,
    controller: AppController,
    state: AppUiState,
    emptyTitle: String,
    emptyBody: String,
) {
    if (page.folders.isNotEmpty()) {
        item(key = "$keyPrefix-folders-title") {
            SectionHeader(title = "文件夹")
        }
        items(page.folders, key = { "$keyPrefix-folder-${it.id}" }) { folder ->
            LocalFolderRow(
                folder = folder,
                onClick = { controller.push(AppRoute.LocalFolder(folder.id)) },
            )
        }
    }
    if (page.tracks.isNotEmpty()) {
        item(key = "$keyPrefix-tracks-title") {
            SectionHeader(title = if (page.folders.isEmpty()) "歌曲" else "此文件夹的歌曲")
        }
        items(page.tracks, key = { "$keyPrefix-track-${it.key}" }) { track ->
            val current = state.player.current?.key == track.key
            TrackRow(
                track = track,
                isCurrent = current,
                isPlaying = current && state.player.isPlaying,
                onClick = { controller.playFrom(page.tracks, track) },
            )
        }
    }
    if (page.folders.isEmpty() && page.tracks.isEmpty()) {
        item(key = "$keyPrefix-empty") {
            EmptyBlock(title = emptyTitle, body = emptyBody)
        }
    }
}
