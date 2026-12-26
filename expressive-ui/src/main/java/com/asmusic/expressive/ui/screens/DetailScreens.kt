@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import android.os.SystemClock
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.CoverArt
import com.asmusic.expressive.ui.components.DetailTopBar
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.ExpressiveBadgeRow
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.PlaylistCard
import com.asmusic.expressive.ui.components.SectionHeader
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.components.TRACK_ITEM_KEY_PREFIX
import com.asmusic.expressive.ui.components.TrackDragReorderState
import com.asmusic.expressive.ui.components.TrackRow
import com.asmusic.expressive.ui.components.rememberTrackDragReorderState
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.playlistCoverShapeFor
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.ArtistUi
import com.asmusic.expressive.ui.port.DetailUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.registry.BadgeSpec
import com.asmusic.expressive.ui.registry.LocalExpressiveRegistries
import com.asmusic.expressive.ui.registry.PlaylistCapabilityIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.math.roundToInt

@Composable
fun PlaylistDetailScreen(
    route: AppRoute.PlaylistDetail,
    controller: AppController,
    state: AppUiState,
) {
    val registries = LocalExpressiveRegistries.current
    val load =
        rememberLoad("playlist", route.playlist.stableKey, state.refreshToken) {
            controller.ports.catalog.playlistDetail(route.playlist)
        }
    // 在线歌单的收藏状态以云端详情为准；详情未返回时沿用列表映射值，收藏 / 取消收藏后刷新菜单文案。
    val subscribed =
        (load as? LoadState.Success)?.value?.playlistSubscribed ?: route.playlist.subscribed
    val target =
        remember(route.playlist, subscribed) {
            route.playlist.toPlaylistActionTarget(subscribed = subscribed)
        }
    val actions = registries.playlistActions.actionsFor(target)
    val topActions: (@Composable RowScope.() -> Unit)? =
        if (actions.isEmpty()) {
            null
        } else {
            {
                PlaylistActionsMenu(
                    actions = actions,
                    target = target,
                    registry = registries.playlistActions,
                    controller = controller,
                )
            }
        }
    // 本人创建的在线歌单：详情页支持长按拖动、菜单上移 / 下移与移除歌曲，操作真实同步网易云。
    val editableOnlinePlaylistId =
        route.playlist.id.takeIf {
            PlaylistCapabilityIds.EDIT_TRACKS in route.playlist.capabilities && it > 0L
        }
    DetailBody(
        topTitle = "歌单",
        load = load,
        controller = controller,
        state = state,
        actions = topActions,
        onlineEditablePlaylistId = editableOnlinePlaylistId,
        playlistCoverKey = route.playlist.stableKey,
    )
}

@Composable
fun AlbumDetailScreen(
    route: AppRoute.AlbumDetail,
    controller: AppController,
    state: AppUiState,
) {
    val registries = LocalExpressiveRegistries.current
    val load =
        rememberLoad("album", route.album.stableKey, state.refreshToken) {
            controller.ports.catalog.albumDetail(route.album)
        }
    val badges = remember(route.album) { registries.badges.badgesFor(route.album.toBadgeSubject()) }
    DetailBody(topTitle = "专辑", load = load, controller = controller, state = state, badges = badges)
}

@Composable
fun LocalPlaylistDetailScreen(
    route: AppRoute.LocalPlaylistDetail,
    controller: AppController,
    state: AppUiState,
) {
    val registries = LocalExpressiveRegistries.current
    val load =
        rememberLoad("local-playlist", route.playlist.stableKey, state.refreshToken) {
            controller.ports.library.localPlaylistTracks(route.playlist)
        }
    val badges = remember(route.playlist) { registries.badges.badgesFor(route.playlist.toBadgeSubject()) }
    // 本地歌单顺序用于管理菜单判断「上移歌单 / 下移歌单」是否可用；其他来源歌单不参与排序。
    val orderLoad = rememberLoad("local-playlist-order", state.refreshToken) { controller.ports.library.localPlaylists() }
    val localPlaylists =
        when (orderLoad) {
            is LoadState.Success -> orderLoad.value
            else -> emptyList()
        }
    // 重命名后路由上仍带着旧标题，管理动作优先使用详情加载到的最新标题。
    val targetTitle =
        when (load) {
            is LoadState.Success -> load.value.title
            else -> route.playlist.title
        }
    val orderIndex = localPlaylists.indexOfFirst { it.sourceId == route.playlist.sourceId }
    // 动作目标优先用刷新后的歌单描述，保证重新匹配后的来源能力变化能立即反映到管理菜单。
    val actionSource = localPlaylists.firstOrNull { it.sourceId == route.playlist.sourceId } ?: route.playlist
    val target =
        remember(actionSource, targetTitle, orderIndex, localPlaylists.size) {
            actionSource.toPlaylistActionTarget().copy(
                title = targetTitle,
                orderIndex = orderIndex,
                orderCount = localPlaylists.size,
            )
        }
    val actions = registries.playlistActions.actionsFor(target)
    val topActions: (@Composable RowScope.() -> Unit)? =
        if (actions.isEmpty()) {
            null
        } else {
            {
                PlaylistActionsMenu(
                    actions = actions,
                    target = target,
                    registry = registries.playlistActions,
                    controller = controller,
                )
            }
        }
    DetailBody(
        topTitle = "歌单",
        load = load,
        controller = controller,
        state = state,
        actions = topActions,
        badges = badges,
        localPlaylistId = route.playlist.sourceId,
        playlistCoverKey = route.playlist.stableKey,
    )
}

@Composable
fun LikedDetailScreen(
    controller: AppController,
    state: AppUiState,
) {
    val load =
        rememberLoad("liked-detail", state.refreshToken) {
            val tracks = controller.ports.library.likedTracks()
            DetailUi(
                title = "我喜欢的音乐",
                subtitle = if (tracks.isEmpty()) "还没有喜欢的歌曲" else "${tracks.size} 首歌曲",
                coverUrl = tracks.firstOrNull()?.coverUrl,
                description = "在歌曲行或播放页点亮喜欢后，歌曲会收集在这里。",
                tracks = tracks,
            )
        }
    val playlistLoad =
        rememberLoad("liked-playlist", state.refreshToken) {
            controller.ports.library.likedPlaylist()
        }
    val likedPlaylist = (playlistLoad as? LoadState.Success)?.value
    val editableOnlinePlaylistId =
        likedPlaylist?.id?.takeIf {
            it > 0L && PlaylistCapabilityIds.EDIT_TRACKS in likedPlaylist.capabilities
        }
    DetailBody(
        topTitle = "我喜欢",
        load = load,
        controller = controller,
        state = state,
        onlineEditablePlaylistId = editableOnlinePlaylistId,
    )
}

private data class ArtistPageData(
    val detail: DetailUi,
    val albums: List<PlaylistUi>,
)

@Composable
fun ArtistDetailScreen(
    route: AppRoute.ArtistDetail,
    controller: AppController,
    state: AppUiState,
) {
    val artist: ArtistUi = route.artist
    val load =
        rememberLoad("artist", artist.stableKey, state.refreshToken) {
            coroutineScope {
                val detail = async { controller.ports.catalog.artistDetail(artist) }
                val albums =
                    async {
                        try {
                            controller.ports.catalog.artistAlbums(artist)
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Throwable) {
                            emptyList()
                        }
                    }
                ArtistPageData(detail.await(), albums.await())
            }
        }
    when (load) {
        LoadState.Loading -> {
            DetailBody(topTitle = "歌手", load = LoadState.Loading, controller = controller, state = state)
        }

        is LoadState.Failure -> {
            DetailBody(topTitle = "歌手", load = LoadState.Failure(load.message), controller = controller, state = state)
        }

        is LoadState.Success -> {
            DetailBody(
                topTitle = "歌手",
                load = LoadState.Success(load.value.detail),
                controller = controller,
                state = state,
                circularArt = true,
                albums = load.value.albums,
            )
        }
    }
}

@Composable
private fun DetailBody(
    topTitle: String,
    load: LoadState<DetailUi>,
    controller: AppController,
    state: AppUiState,
    circularArt: Boolean = false,
    albums: List<PlaylistUi> = emptyList(),
    actions: (@Composable RowScope.() -> Unit)? = null,
    badges: List<BadgeSpec> = emptyList(),
    localPlaylistId: String? = null,
    onlineEditablePlaylistId: Long? = null,
    playlistCoverKey: String? = null,
) {
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title = topTitle, onBack = controller::back, actions = actions)
        when (load) {
            LoadState.Loading -> {
                LoadingBlock("正在加载$topTitle")
            }

            is LoadState.Failure -> {
                ErrorBlock(message = load.message, onRetry = controller::refresh)
            }

            is LoadState.Success -> {
                val detail = load.value
                val listState = rememberLazyListState()
                val dragScope = rememberCoroutineScope()
                val haptic = LocalHapticFeedback.current
                val lastStepTickAt = remember { longArrayOf(0L) }
                val dragState =
                    rememberTrackDragReorderState(
                        listState = listState,
                        scope = dragScope,
                        onPickUp = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                        onStep = {
                            val now = SystemClock.uptimeMillis()
                            if (now - lastStepTickAt[0] >= 35L) {
                                lastStepTickAt[0] = now
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            }
                        },
                        onDrop = { haptic.performHapticFeedback(HapticFeedbackType.GestureEnd) },
                    )
                val editableOnlineId = onlineEditablePlaylistId?.takeIf { it > 0L }
                // 长按拖动松手后先在本页保留新顺序，等云端写入成功并刷新详情后再以刷新结果为准；失败立即回滚。
                var pendingOrder by remember(detail.tracks) { mutableStateOf<List<String>?>(null) }
                // 拖动过程中实时按 dragState.orderedKeys 重排可见行，其余行让位动画与拖拽行跟手才能同时成立。
                val liveOrder = if (dragState.draggingKey != null) dragState.orderedKeys.toList() else pendingOrder
                val displayedTracks = remember(detail.tracks, liveOrder) { orderedTracks(detail.tracks, liveOrder) }
                val displayedDetail = if (displayedTracks === detail.tracks) detail else detail.copy(tracks = displayedTracks)
                val canDrag = editableOnlineId != null && detail.tracks.size > 1
                LaunchedEffect(displayedTracks.map { it.key }, canDrag) {
                    dragState.sync(if (canDrag) displayedTracks.map { it.key } else emptyList())
                }
                val currentOrder by rememberUpdatedState(displayedTracks.map { it.key })
                var rootWindowTop by remember { mutableFloatStateOf(0f) }
                var rootWindowLeft by remember { mutableFloatStateOf(0f) }
                var listWindowLeft by remember { mutableFloatStateOf(0f) }
                var listWindowWidth by remember { mutableFloatStateOf(0f) }
                val trackListPositionModifier =
                    Modifier.onGloballyPositioned { coordinates ->
                        val position = coordinates.positionInWindow()
                        dragState.listWindowTop = position.y
                        if (listWindowLeft != position.x) listWindowLeft = position.x
                        val width = coordinates.size.width.toFloat()
                        if (listWindowWidth != width) listWindowWidth = width
                    }
                val committedOrder = pendingOrder ?: detail.tracks.map { it.key }
                val latestCommittedOrder by rememberUpdatedState(committedOrder)
                val commitOrder: (List<String>) -> Unit = { nextOrder ->
                    val playlistId = editableOnlineId
                    if (playlistId != null && nextOrder != latestCommittedOrder) {
                        pendingOrder = nextOrder
                        controller.reorderOnlinePlaylistTracks(playlistId, nextOrder, refreshOnSuccess = false) { ok ->
                            if (!ok) {
                                val anchorIndex = listState.firstVisibleItemIndex
                                val anchorOffset = listState.firstVisibleItemScrollOffset
                                pendingOrder = null
                                listState.requestScrollToItem(anchorIndex, anchorOffset)
                            }
                        }
                    }
                }
                val latestCommitOrder by rememberUpdatedState(commitOrder)
                BoxWithConstraints(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { coordinates ->
                                val position = coordinates.positionInWindow()
                                if (rootWindowTop != position.y) rootWindowTop = position.y
                                if (rootWindowLeft != position.x) rootWindowLeft = position.x
                            },
                ) {
                    val wideDetail = maxWidth >= 600.dp
                    val expanded = maxWidth >= 840.dp
                    if (wideDetail) {
                        Row(Modifier.fillMaxSize()) {
                            Column(
                                modifier =
                                    Modifier
                                        .width(if (expanded) 360.dp else 264.dp)
                                        .fillMaxHeight()
                                        .verticalScroll(rememberScrollState())
                                        .padding(vertical = AppSpacing.md),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                DetailHero(
                                    detail = detail,
                                    circularArt = circularArt,
                                    controller = controller,
                                    coverSize = if (expanded) 220.dp else 164.dp,
                                    titleStyle =
                                        if (expanded) {
                                            MaterialTheme.typography.headlineSmallEmphasized
                                        } else {
                                            MaterialTheme.typography.titleLargeEmphasized
                                        },
                                    modifier = Modifier.padding(horizontal = AppSpacing.md),
                                    stackActions = true,
                                    badges = badges,
                                    playlistCoverKey = playlistCoverKey,
                                )
                            }
                            LazyColumn(
                                state = listState,
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .then(trackListPositionModifier),
                                contentPadding = PaddingValues(top = AppSpacing.sm, bottom = 140.dp + LocalBottomOverlayInset.current),
                                verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                            ) {
                                detailSupplementalItems(
                                    detail = displayedDetail,
                                    albums = albums,
                                    controller = controller,
                                    state = state,
                                    localPlaylistId = localPlaylistId,
                                    onlineEditablePlaylistId = editableOnlineId,
                                    dragState = dragState.takeIf { canDrag },
                                    currentOrder = currentOrder,
                                    onDragFinished = latestCommitOrder,
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .then(trackListPositionModifier),
                            contentPadding = PaddingValues(top = AppSpacing.xs, bottom = 140.dp + LocalBottomOverlayInset.current),
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                        ) {
                            item(key = "hero") {
                                DetailHero(
                                    detail = detail,
                                    circularArt = circularArt,
                                    controller = controller,
                                    coverSize = 188.dp,
                                    titleStyle = MaterialTheme.typography.headlineMediumEmphasized,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                                    badges = badges,
                                    playlistCoverKey = playlistCoverKey,
                                )
                            }
                            detailSupplementalItems(
                                detail = displayedDetail,
                                albums = albums,
                                controller = controller,
                                state = state,
                                localPlaylistId = localPlaylistId,
                                onlineEditablePlaylistId = editableOnlineId,
                                dragState = dragState.takeIf { canDrag },
                                currentOrder = currentOrder,
                                onDragFinished = latestCommitOrder,
                            )
                        }
                    }
                    val draggedKey = dragState.draggingKey
                    val draggedTrack = if (canDrag && draggedKey != null) detail.tracks.firstOrNull { it.key == draggedKey } else null
                    if (draggedTrack != null) {
                        TrackDragOverlay(
                            track = draggedTrack,
                            index = displayedTracks.indexOfFirst { it.key == draggedTrack.key }.takeIf { it >= 0 },
                            isCurrent = state.player.current?.key == draggedTrack.key,
                            isPlaying = state.player.current?.key == draggedTrack.key && state.player.isPlaying,
                            dragState = dragState,
                            listWindowLeft = listWindowLeft,
                            listWindowWidth = listWindowWidth,
                            rootWindowTop = rootWindowTop,
                            rootWindowLeft = rootWindowLeft,
                            localPlaylistId = localPlaylistId,
                            localTrackOrder = displayedTracks.map { it.key },
                            onlinePlaylistId = editableOnlineId,
                        )
                    }
                }
            }
        }
    }
}

/** 按拖动后的 key 顺序重排歌曲；顺序与当前歌曲集合不一致时回退原列表，避免丢歌或重复。 */
private fun orderedTracks(
    tracks: List<TrackUi>,
    order: List<String>?,
): List<TrackUi> {
    if (order == null) return tracks
    val byKey = tracks.associateBy { it.key }
    if (order.size != tracks.size) return tracks
    val ordered = order.mapNotNull { byKey[it] }
    return if (ordered.size == tracks.size) ordered else tracks
}

/**
 * 拖动中的悬浮行：独立于 LazyColumn 槽位绘制，位置只跟手指的抓取偏移走，
 * 因此列表实时重排或自动滚动时不会因为槽位切换而闪现到上方/下方。
 */
@Composable
private fun TrackDragOverlay(
    track: TrackUi,
    index: Int?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    dragState: TrackDragReorderState,
    listWindowLeft: Float,
    listWindowWidth: Float,
    rootWindowTop: Float,
    rootWindowLeft: Float,
    localPlaylistId: String?,
    localTrackOrder: List<String>,
    onlinePlaylistId: Long?,
) {
    val density = LocalDensity.current
    val dragShape = remember { RoundedCornerShape(22.dp) }
    val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val borderColor = MaterialTheme.colorScheme.primary
    val overlayWidth = with(density) { listWindowWidth.toDp() }
    val overlayX = (listWindowLeft - rootWindowLeft).roundToInt()
    TrackRow(
        track = track,
        index = index,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        onClick = null,
        localPlaylistId = localPlaylistId,
        localTrackOrder = localTrackOrder,
        onlinePlaylistId = onlinePlaylistId,
        modifier =
            Modifier
                .offset {
                    IntOffset(
                        overlayX,
                        (dragState.draggedTopWindowY() - rootWindowTop).roundToInt(),
                    )
                }.width(overlayWidth)
                .zIndex(10f),
        containerModifier =
            Modifier
                .clip(dragShape)
                .background(containerColor)
                .border(BorderStroke(1.dp, borderColor.copy(alpha = 0.32f)), dragShape),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHero(
    detail: DetailUi,
    circularArt: Boolean,
    controller: AppController,
    coverSize: Dp,
    titleStyle: TextStyle,
    modifier: Modifier = Modifier,
    stackActions: Boolean = false,
    badges: List<BadgeSpec> = emptyList(),
    playlistCoverKey: String? = null,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val artShape =
            when {
                circularArt -> ExpressiveShapes.avatar(detail.title).toExpressiveShape()
                playlistCoverKey != null -> playlistCoverShapeFor(playlistCoverKey).toExpressiveShape()
                else -> ExpressiveShapes.playlistCover(detail.title).toExpressiveShape()
            }
        CoverArt(
            url = detail.coverUrl,
            contentDescription = "${detail.title} 封面",
            modifier = Modifier.size(coverSize),
            shape = artShape,
            edgeDp = 512,
        )
        Spacer(Modifier.height(AppSpacing.md))
        Text(
            text = detail.title,
            style = titleStyle,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (badges.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            ExpressiveBadgeRow(specs = badges)
        }
        if (detail.subtitle.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = detail.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (detail.description.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = detail.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = AppSpacing.xs),
            )
        }
        Spacer(Modifier.height(AppSpacing.md))
        if (stackActions) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DetailPlayAllButton(detail, controller, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DetailShuffleButton(detail, controller)
                    DetailDownloadButton(detail, controller)
                }
            }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                DetailPlayAllButton(detail, controller)
                DetailShuffleButton(detail, controller)
                DetailDownloadButton(detail, controller)
            }
        }
    }
}

@Composable
private fun DetailPlayAllButton(
    detail: DetailUi,
    controller: AppController,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = { controller.playAll(detail.tracks) },
        enabled = detail.tracks.isNotEmpty(),
        modifier = modifier,
    ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.size(4.dp))
        Text("播放全部")
    }
}

@Composable
private fun DetailShuffleButton(
    detail: DetailUi,
    controller: AppController,
) {
    FilledTonalButton(
        onClick = { controller.shuffleAll(detail.tracks) },
        enabled = detail.tracks.isNotEmpty(),
    ) {
        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(4.dp))
        Text("随机")
    }
}

@Composable
private fun DetailDownloadButton(
    detail: DetailUi,
    controller: AppController,
) {
    FilledTonalButton(
        onClick = { controller.requestDownload(detail.tracks) },
        enabled = detail.tracks.isNotEmpty(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(4.dp))
        Text("下载")
    }
}

private fun LazyListScope.detailSupplementalItems(
    detail: DetailUi,
    albums: List<PlaylistUi>,
    controller: AppController,
    state: AppUiState,
    localPlaylistId: String? = null,
    onlineEditablePlaylistId: Long? = null,
    dragState: TrackDragReorderState? = null,
    currentOrder: List<String> = emptyList(),
    onDragFinished: (List<String>) -> Unit = {},
) {
    if (!detail.warning.isNullOrBlank()) {
        item(key = "warning") {
            ShapedPanel(
                modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                shape = ExpressiveShapes.container("detail-warning"),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Text(
                    detail.warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
    if (detail.tracks.isEmpty()) {
        item(key = "empty") {
            EmptyBlock(
                title = "这里还没有歌曲",
                body = "换一个内容看看，或者稍后刷新重试。",
                actionLabel = "刷新",
                onAction = controller::refresh,
            )
        }
    } else {
        item(key = "tracks-header") {
            SectionHeader(
                title = "歌曲 · ${detail.tracks.size}",
                actionLabel = "播放",
                onAction = { controller.playAll(detail.tracks) },
            )
        }
        val localTrackOrder = if (localPlaylistId != null) detail.tracks.map { it.key } else emptyList()
        val onlineTrackOrder = if (onlineEditablePlaylistId != null) detail.tracks.map { it.key } else emptyList()
        val rowTrackOrder = if (localPlaylistId != null) localTrackOrder else onlineTrackOrder
        itemsIndexed(detail.tracks, key = { _, track -> "$TRACK_ITEM_KEY_PREFIX${track.key}" }) { index, track ->
            val current = state.player.current?.key == track.key
            val draggable = dragState != null && onlineEditablePlaylistId != null
            val dragging = draggable && dragState?.draggingKey == track.key
            val latestOrder by rememberUpdatedState(currentOrder)
            val latestOnDragFinished by rememberUpdatedState(onDragFinished)
            val dragModifier =
                if (draggable && dragState != null) {
                    // 拖动中的行只保留一个不可见的占位行（参与列表重排），实际跟手的卡片由悬浮层绘制。
                    val dragActive = dragState.draggingKey != null
                    Modifier
                        .zIndex(if (dragging) 1f else 0f)
                        .animateItem(
                            placementSpec =
                                if (dragActive) {
                                    // 自动滚动 + 实时重排时禁用位移动画，避免滚动与让位动画互相拉扯。
                                    snap()
                                } else {
                                    spring(
                                        stiffness = Spring.StiffnessMediumLow,
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                    )
                                },
                            fadeInSpec = null,
                            fadeOutSpec = null,
                        ).pointerInput(track.key, draggable) {
                            if (draggable) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset ->
                                        dragState.beginDrag(track.key, offset.y, latestOrder)
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragState.dragBy(track.key, dragAmount.y)
                                    },
                                    onDragEnd = {
                                        dragState.finishDrag(track.key)?.let(latestOnDragFinished)
                                    },
                                    onDragCancel = { dragState.cancelDrag(track.key) },
                                )
                            }
                        }.graphicsLayer {
                            alpha = if (dragging) 0f else 1f
                        }
                } else {
                    Modifier
                }
            TrackRow(
                track = track,
                modifier = dragModifier,
                index = index,
                isCurrent = current,
                isPlaying = current && state.player.isPlaying,
                onClick =
                    if (draggable && dragState?.draggingKey != null) {
                        null
                    } else {
                        { controller.playFrom(detail.tracks, track) }
                    },
                localPlaylistId = localPlaylistId,
                localTrackOrder = rowTrackOrder,
                onlinePlaylistId = if (draggable) onlineEditablePlaylistId else null,
            )
        }
    }
    if (albums.isNotEmpty()) {
        item(key = "albums-header") { SectionHeader("专辑") }
        items(
            albums.chunked(2),
            key = { row -> "artist-albums-${row.joinToString("|") { it.stableKey }}" },
        ) { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val registries = LocalExpressiveRegistries.current
                row.forEach { album ->
                    PlaylistCard(
                        playlist = album,
                        modifier = Modifier.weight(1f),
                        onClick = { controller.push(AppRoute.AlbumDetail(album)) },
                        badges = registries.badges.badgesFor(album.toBadgeSubject()),
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    item(key = "bottom-space") { Spacer(Modifier.height(AppSpacing.xl)) }
}
