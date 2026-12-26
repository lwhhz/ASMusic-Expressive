@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.ExpressiveSegmentedControl
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.PageHeaderAction
import com.asmusic.expressive.ui.components.PageTitle
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.LocalAppEntryEpoch
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.design.rememberMorphingRandomChipPair
import com.asmusic.expressive.ui.design.responsiveGridColumns
import com.asmusic.expressive.ui.port.LibraryPort
import com.asmusic.expressive.ui.registry.LibrarySectionData
import com.asmusic.expressive.ui.registry.LibrarySectionScope
import com.asmusic.expressive.ui.registry.LocalExpressiveRegistries
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private suspend fun loadLibrary(library: LibraryPort): LibrarySectionData =
    coroutineScope {
        val playlists = async { library.personalPlaylists() }
        val liked = async { library.likedTracks() }
        val recent = async { library.recentTracks() }
        val localPlaylists = async { library.localPlaylists() }
        val localRoot = async { library.localFolder(null) }
        val downloaded = async { library.downloadedTracks() }
        val root = localRoot.await()
        LibrarySectionData(
            playlists = playlists.await(),
            liked = liked.await(),
            recent = recent.await(),
            localPlaylists = localPlaylists.await(),
            localTracks = root.allTracks,
            localRoot = root,
            downloaded = downloaded.await(),
            hasPermission = library.hasLocalPermission(),
        )
    }

/**
 * 音乐库壳层：只渲染标题、分区标签行与当前分区内容。
 * 分区列表、标签、顺序和内容全部来自 [LocalExpressiveRegistries] 中的 `LibrarySectionRegistry`，
 * 页面本身不包含任何具体分区或业务枚举分支。
 */
@Composable
fun LibraryScreen(
    controller: AppController,
    state: AppUiState,
) {
    val registries = LocalExpressiveRegistries.current
    val sections = registries.librarySections.specs()
    // 除内置分区外还允许外部动态注册分区，保存 id 而不是下标，注册项变化后仍能落回有效分区。
    var selectedId by rememberSaveable { mutableStateOf(sections.firstOrNull()?.id.orEmpty()) }
    val activeId = selectedId.takeIf { id -> sections.any { it.id == id } } ?: sections.firstOrNull()?.id.orEmpty()
    val load = rememberLoad("library", state.refreshToken) { loadLibrary(controller.ports.library) }
    val reduceMotion = LocalReduceMotion.current
    val entryEpoch = LocalAppEntryEpoch.current
    val (searchShape, refreshShape) = rememberMorphingRandomChipPair(entryEpoch, reduceMotion)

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
                        PageHeaderAction(
                            icon = Icons.Rounded.Search,
                            contentDescription = "搜索",
                            onClick = { controller.push(AppRoute.Search) },
                            shape = searchShape,
                        )
                        PageHeaderAction(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "刷新",
                            onClick = controller::refresh,
                            shape = refreshShape,
                        )
                    },
                )
            }
            if (sections.isNotEmpty()) {
                item(key = "tabs") {
                    ExpressiveSegmentedControl(
                        options = sections.map { it.id to it.label },
                        selected = activeId,
                        onSelect = { selectedId = it },
                        modifier = Modifier.padding(horizontal = AppSpacing.md),
                    )
                }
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
                    val content = registries.librarySections.contentFor(activeId)
                    if (content == null) {
                        item(key = "section-missing") {
                            EmptyBlock(
                                title = "没有可用的分区",
                                body = "当前没有注册任何音乐库分区，请刷新重试。",
                                actionLabel = "刷新",
                                onAction = controller::refresh,
                            )
                        }
                    } else {
                        val scope =
                            LibrarySectionScope(
                                controller = controller,
                                state = state,
                                data = load.value,
                                columns = columns,
                                registries = registries,
                            )
                        content(scope)
                    }
                }
            }
        }
    }
}
