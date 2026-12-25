package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.asmusic.expressive.ui.components.ExpressiveScrollableSegmentedControl
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.PageHeaderAction
import com.asmusic.expressive.ui.components.PageTitle
import com.asmusic.expressive.ui.components.PlaylistCard
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.LocalAppEntryEpoch
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.design.rememberMorphingRandomChipPair
import com.asmusic.expressive.ui.design.responsiveGridColumns
import com.asmusic.expressive.ui.port.PlaylistUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val PLAYLIST_CATEGORIES =
    listOf(
        "全部",
        "华语",
        "流行",
        "摇滚",
        "民谣",
        "电子",
        "说唱",
        "爵士",
        "古典",
        "轻音乐",
        "影视原声",
        "游戏",
        "动漫",
        "欧美",
        "日语",
        "韩语",
        "粤语",
    )

private const val SQUARE_PAGE_SIZE = 24

/**
 * Discover is the public playlist square: browse NetEase playlists by category with pagination.
 * Home already owns editor picks, new releases, charts and personal playlists, so Discover avoids
 * duplicating those blocks and offers a way to dig into one genre at a time.
 */
@Composable
fun DiscoverScreen(
    controller: AppController,
    state: AppUiState,
) {
    var category by rememberSaveable { mutableStateOf(PLAYLIST_CATEGORIES.first()) }
    var playlists by remember { mutableStateOf<List<PlaylistUi>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val entryEpoch = LocalAppEntryEpoch.current
    val (searchShape, refreshShape) = rememberMorphingRandomChipPair(entryEpoch, reduceMotion)

    LaunchedEffect(category, state.refreshToken, reloadKey) {
        loading = true
        error = null
        playlists = emptyList()
        hasMore = false
        val result =
            try {
                controller.ports.catalog.playlistSquare(category, 0, SQUARE_PAGE_SIZE)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Throwable) {
                error = failure.message ?: "分类歌单加载失败，请稍后重试"
                emptyList()
            }
        playlists = result
        hasMore = result.size >= SQUARE_PAGE_SIZE
        loading = false
    }

    fun loadMore() {
        if (loading || loadingMore || !hasMore) return
        scope.launch {
            loadingMore = true
            val result =
                try {
                    controller.ports.catalog.playlistSquare(category, playlists.size, SQUARE_PAGE_SIZE)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    emptyList()
                }
            if (result.isEmpty()) {
                hasMore = false
            } else {
                val existing = playlists.mapTo(HashSet()) { it.stableKey }
                playlists = playlists + result.filterNot { it.stableKey in existing }
                hasMore = result.size >= SQUARE_PAGE_SIZE
            }
            loadingMore = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = responsiveGridColumns(maxWidth)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = AppSpacing.xs, bottom = 116.dp + LocalBottomOverlayInset.current),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            item(key = "header") {
                PageTitle(
                    title = "发现",
                    subtitle = "分类歌单广场 · 按风格和心情慢慢逛",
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
                            onClick = {
                                controller.refresh()
                                reloadKey++
                            },
                            shape = refreshShape,
                        )
                    },
                )
            }
            item(key = "categories") {
                ExpressiveScrollableSegmentedControl(
                    options = PLAYLIST_CATEGORIES,
                    selected = category,
                    onSelect = { item -> if (item != category) category = item },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            when {
                loading -> {
                    item(key = "loading") { LoadingBlock("正在加载「$category」歌单") }
                }

                error != null && playlists.isEmpty() -> {
                    item(key = "failure") {
                        ErrorBlock(message = error.orEmpty(), onRetry = { reloadKey++ })
                    }
                }

                playlists.isEmpty() -> {
                    item(key = "empty") {
                        EmptyBlock(
                            title = "「$category」暂时没有歌单",
                            body = "换一个分类看看，或刷新重新加载。",
                            actionLabel = "刷新",
                            onAction = { reloadKey++ },
                        )
                    }
                }

                else -> {
                    items(playlists.chunked(columns), key = { row -> row.joinToString("|") { it.stableKey } }) { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.forEach { item ->
                                PlaylistCard(
                                    playlist = item,
                                    modifier = Modifier.weight(1f),
                                    onClick = { controller.push(AppRoute.PlaylistDetail(item)) },
                                )
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    item(key = "footer") {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            when {
                                loadingMore -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Text("正在加载更多歌单")
                                    }
                                }

                                hasMore -> {
                                    TextButton(onClick = ::loadMore, modifier = Modifier.height(48.dp)) {
                                        Text("加载更多「$category」歌单")
                                    }
                                }

                                else -> {
                                    Text(
                                        text = "已展示全部「$category」歌单",
                                        style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
