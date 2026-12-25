@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.DetailTopBar
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.PlaylistCard
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.responsiveGridColumns
import com.asmusic.expressive.ui.port.PlaylistUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val CATALOG_PAGE_SIZE = 24

@Composable
fun NewAlbumsScreen(
    controller: AppController,
    state: AppUiState,
) {
    PagedCatalogScreen(
        controller = controller,
        state = state,
        title = "新碟上架",
        subtitle = "最新上架专辑 · 滑动查看全部",
        loadingLabel = "正在加载新碟",
        loadingMoreLabel = "正在加载更多新碟",
        failureMessage = "新碟加载失败，请稍后重试",
        loadMoreFailureMessage = "加载更多新碟失败",
        emptyTitle = "暂时没有新碟",
        doneLabel = "已展示全部新碟",
        keyPrefix = "new-album",
        subtitleFor = { album -> album.subtitle.ifBlank { "专辑" } },
        loadPage = { offset, limit -> controller.ports.catalog.newAlbums(offset = offset, limit = limit) },
        onClick = { controller.push(AppRoute.AlbumDetail(it)) },
    )
}

@Composable
fun HotPlaylistsScreen(
    controller: AppController,
    state: AppUiState,
) {
    PagedCatalogScreen(
        controller = controller,
        state = state,
        title = "热门推荐",
        subtitle = "热门歌单 · 滑动查看全部",
        loadingLabel = "正在加载热门推荐",
        loadingMoreLabel = "正在加载更多推荐",
        failureMessage = "热门推荐加载失败，请稍后重试",
        loadMoreFailureMessage = "加载更多推荐失败",
        emptyTitle = "暂时没有热门推荐",
        doneLabel = "已展示全部推荐",
        keyPrefix = "hot-page",
        subtitleFor = { playlist -> playlist.subtitle.ifBlank { "热门歌单" } },
        loadPage = { offset, limit -> controller.ports.catalog.hotPlaylists(offset = offset, limit = limit) },
        onClick = { controller.push(AppRoute.PlaylistDetail(it)) },
    )
}

@Composable
private fun PagedCatalogScreen(
    controller: AppController,
    state: AppUiState,
    title: String,
    subtitle: String,
    loadingLabel: String,
    loadingMoreLabel: String,
    failureMessage: String,
    loadMoreFailureMessage: String,
    emptyTitle: String,
    doneLabel: String,
    keyPrefix: String,
    subtitleFor: (PlaylistUi) -> String,
    loadPage: suspend (offset: Int, limit: Int) -> List<PlaylistUi>,
    onClick: (PlaylistUi) -> Unit,
) {
    var items by remember { mutableStateOf<List<PlaylistUi>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.refreshToken, reloadKey) {
        loading = true
        error = null
        loadMoreError = null
        items = emptyList()
        hasMore = false
        val result =
            try {
                loadPage(0, CATALOG_PAGE_SIZE)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Throwable) {
                error = failure.message ?: failureMessage
                emptyList()
            }
        items = result.distinctBy { it.stableKey }
        hasMore = result.size >= CATALOG_PAGE_SIZE
        loading = false
    }

    fun loadMore() {
        if (loading || loadingMore || !hasMore) return
        loadingMore = true
        loadMoreError = null
        scope.launch {
            try {
                val result = loadPage(items.size, CATALOG_PAGE_SIZE)
                val existing = items.mapTo(HashSet()) { it.stableKey }
                val fresh = result.filterNot { it.stableKey in existing }
                items = items + fresh
                hasMore = result.size >= CATALOG_PAGE_SIZE && fresh.isNotEmpty()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Throwable) {
                loadMoreError = failure.message ?: loadMoreFailureMessage
            } finally {
                loadingMore = false
            }
        }
    }

    CatalogListScaffold(
        title = title,
        subtitle = subtitle,
        onBack = controller::back,
    ) { columns ->
        when {
            loading -> {
                item(key = "loading") { LoadingBlock(loadingLabel) }
            }

            error != null -> {
                item(key = "failure") {
                    ErrorBlock(message = error.orEmpty(), onRetry = { reloadKey++ })
                }
            }

            items.isEmpty() -> {
                item(key = "empty") {
                    EmptyBlock(
                        title = emptyTitle,
                        body = "稍后再来看看，或刷新重新加载。",
                        actionLabel = "刷新",
                        onAction = { reloadKey++ },
                    )
                }
            }

            else -> {
                playlistGridRows(
                    keyPrefix = keyPrefix,
                    playlists = items,
                    columns = columns,
                    subtitleFor = subtitleFor,
                    onClick = onClick,
                )
                item(key = "footer") {
                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        when {
                            loadingMore -> {
                                LoadMoreRow(loadingMoreLabel)
                            }

                            loadMoreError != null -> {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = loadMoreError.orEmpty(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(onClick = ::loadMore) { Text("重试") }
                                }
                            }

                            hasMore -> {
                                LaunchedEffect(items.size) { loadMore() }
                                LoadMoreRow(loadingMoreLabel)
                            }

                            else -> {
                                Text(
                                    text = doneLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChartsScreen(
    controller: AppController,
    state: AppUiState,
) {
    val load = rememberLoad("charts-page", state.refreshToken) { controller.ports.catalog.charts() }
    val charts =
        remember(load) {
            when (val value = load) {
                is LoadState.Success -> value.value.distinctBy { it.stableKey }
                else -> emptyList()
            }
        }
    CatalogListScaffold(
        title = "排行榜",
        subtitle = "热门榜单 · 查看完整排行",
        onBack = controller::back,
    ) { columns ->
        when (load) {
            LoadState.Loading -> {
                item(key = "loading") { LoadingBlock("正在加载排行榜") }
            }

            is LoadState.Failure -> {
                item(key = "failure") {
                    ErrorBlock(message = load.message, onRetry = controller::refresh)
                }
            }

            is LoadState.Success -> {
                if (charts.isEmpty()) {
                    item(key = "empty") {
                        EmptyBlock(
                            title = "暂时没有榜单",
                            body = "稍后再来看看，或刷新重新加载。",
                            actionLabel = "刷新",
                            onAction = controller::refresh,
                        )
                    }
                } else {
                    playlistGridRows(
                        keyPrefix = "chart",
                        playlists = charts,
                        columns = columns,
                        subtitleFor = { chart -> chart.subtitle.ifBlank { "排行榜" } },
                        onClick = { controller.push(AppRoute.PlaylistDetail(it)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogListScaffold(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    content: LazyListScope.(columns: Int) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title = title, onBack = onBack)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = responsiveGridColumns(maxWidth)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = AppSpacing.xs, bottom = 140.dp + LocalBottomOverlayInset.current),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            ) {
                item(key = "subtitle") {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = AppSpacing.md),
                    )
                }
                content(columns)
            }
        }
    }
}

@Composable
private fun LoadMoreRow(label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

internal fun LazyListScope.playlistGridRows(
    keyPrefix: String,
    playlists: List<PlaylistUi>,
    columns: Int,
    subtitleFor: (PlaylistUi) -> String? = { null },
    onClick: (PlaylistUi) -> Unit,
) {
    val safeColumns = columns.coerceAtLeast(1)
    itemsIndexed(
        playlists.chunked(safeColumns),
        key = { index, row -> "$keyPrefix-$index-${row.firstOrNull()?.stableKey.orEmpty()}" },
    ) { _, row ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            row.forEach { playlist ->
                PlaylistCard(
                    playlist = playlist,
                    modifier = Modifier.weight(1f),
                    subtitleOverride = subtitleFor(playlist),
                    onClick = { onClick(playlist) },
                )
            }
            repeat(safeColumns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
