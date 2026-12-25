@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppTab
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.CoverArt
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.PageTitle
import com.asmusic.expressive.ui.components.PlaylistCard
import com.asmusic.expressive.ui.components.SectionHeader
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.responsiveGridColumns
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi
import java.util.Calendar

@Composable
fun HomeScreen(
    controller: AppController,
    state: AppUiState,
) {
    val load = rememberLoad("today", state.refreshToken) { controller.ports.catalog.today() }
    val greeting =
        remember {
            when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
                in 5..10 -> "早上好"
                in 11..13 -> "中午好"
                in 14..17 -> "下午好"
                else -> "晚上好"
            }
        }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val baseColumns = responsiveGridColumns(maxWidth)
        val gridColumns =
            if (LocalDensity.current.fontScale >= 1.5f) {
                minOf(baseColumns, 3).coerceAtLeast(1)
            } else {
                baseColumns.coerceAtLeast(1)
            }
        val heroStacked = LocalDensity.current.fontScale >= 1.5f
        val heroCompact = maxWidth < 600.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = AppSpacing.xs, bottom = 116.dp + LocalBottomOverlayInset.current),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            item(key = "header") {
                PageTitle(
                    title = "今天",
                    subtitle = "$greeting，从一张唱片开始",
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
            if (load is LoadState.Success && !state.player.loggedIn) {
                item(key = "login-cta") {
                    ShapedPanel(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md, vertical = 4.dp),
                        shape = ExpressiveShapes.container("home-login"),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("登录网易云音乐", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "同步每日推荐、心动模式与个人歌单；未登录也能浏览热门推荐、新碟和榜单。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                                )
                            }
                            Button(
                                onClick = { controller.push(AppRoute.Accounts) },
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                Text("去登录")
                            }
                        }
                    }
                }
            }
            when (load) {
                LoadState.Loading -> {
                    item(key = "loading") { LoadingBlock("正在准备今天的推荐") }
                }

                is LoadState.Failure -> {
                    item(key = "failure") {
                        ErrorBlock(message = load.message, onRetry = controller::refresh)
                    }
                }

                is LoadState.Success -> {
                    val today = load.value
                    val dailyPlaylist = today.dailyPlaylist ?: today.daily.toCollectionForTracks()
                    val heartPlaylist = today.heartPlaylist ?: today.heartPool.toHeartCollectionForTracks()
                    val hotPlaylists = today.hotPlaylists.distinctBy { it.stableKey }.take(10)
                    val albums =
                        today.newAlbums
                            .ifEmpty { today.newReleases }
                            .distinctBy { it.stableKey }
                            .take(10)
                    val charts = today.charts.distinctBy { it.stableKey }.take(6)
                    val playlists = today.playlists.distinctBy { it.stableKey }.take(10)
                    val hasDaily = dailyPlaylist != null
                    val nothingToShow =
                        !hasDaily &&
                            heartPlaylist == null &&
                            playlists.isEmpty() &&
                            hotPlaylists.isEmpty() &&
                            albums.isEmpty() &&
                            charts.isEmpty()
                    if (nothingToShow) {
                        item(key = "empty") {
                            EmptyBlock(
                                title = "今天还没有内容",
                                body = "登录音乐账号或刷新后再来看看。",
                                actionLabel = "刷新",
                                onAction = controller::refresh,
                            )
                        }
                    }
                    val loggedIn = state.player.loggedIn
                    item(key = "hero-pair") {
                        HeroPair(
                            dailyPlaylist = dailyPlaylist,
                            dailyTracks = today.daily,
                            dailyNote = today.note,
                            heartPlaylist = heartPlaylist,
                            heartTracks = today.heartPool,
                            loggedIn = loggedIn,
                            heartModeActive = state.player.heartMode,
                            stacked = heroStacked,
                            compact = heroCompact,
                            onOpenDaily = { dailyPlaylist?.let { controller.push(AppRoute.PlaylistDetail(it)) } },
                            onPlayDaily = { controller.playAll(today.daily) },
                            onShuffleDaily = { controller.shuffleAll(today.daily) },
                            onStartHeart = {
                                if (!loggedIn) {
                                    controller.showMessage("需要登录网易云才能使用心动模式")
                                    controller.push(AppRoute.Accounts)
                                } else {
                                    controller.ports.player.enterHeartMode(true)
                                    controller.showMessage("已开启心动模式：红心老歌与新歌交替推荐")
                                }
                            },
                            onOpenHeart = { heartPlaylist?.let { controller.push(AppRoute.PlaylistDetail(it)) } },
                            onPlayHeart = { controller.playAll(today.heartPool) },
                            modifier = Modifier.padding(horizontal = AppSpacing.md, vertical = AppSpacing.xs),
                        )
                    }
                    if (hotPlaylists.isNotEmpty()) {
                        item(key = "hot-header") { SectionHeader(title = "热门推荐") }
                        playlistGridRows(
                            keyPrefix = "hot",
                            playlists = hotPlaylists,
                            columns = gridColumns,
                            subtitleFor = { it.subtitle.ifBlank { "热门歌单" } },
                            onClick = { controller.push(AppRoute.PlaylistDetail(it)) },
                        )
                    }
                    if (albums.isNotEmpty()) {
                        item(key = "albums-header") {
                            SectionHeader(
                                title = "新碟上架",
                                actionLabel = "去发现",
                                onAction = { controller.selectTab(AppTab.Discover) },
                            )
                        }
                        playlistGridRows(
                            keyPrefix = "album",
                            playlists = albums,
                            columns = gridColumns,
                            subtitleFor = { it.subtitle.ifBlank { "专辑" } },
                            onClick = { controller.push(AppRoute.AlbumDetail(it)) },
                        )
                    }
                    if (charts.isNotEmpty()) {
                        item(key = "charts-header") {
                            SectionHeader(
                                title = "排行榜",
                                actionLabel = "去发现",
                                onAction = { controller.selectTab(AppTab.Discover) },
                            )
                        }
                        item(key = "charts") {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = AppSpacing.md),
                                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                            ) {
                                items(charts, key = { it.stableKey }) { chart ->
                                    PlaylistCard(
                                        playlist = chart,
                                        modifier = Modifier.width(176.dp),
                                        subtitleOverride = chart.subtitle.ifBlank { "排行榜" },
                                        onClick = { controller.push(AppRoute.PlaylistDetail(chart)) },
                                    )
                                }
                            }
                        }
                    }
                    if (playlists.isNotEmpty()) {
                        item(key = "playlists-header") {
                            SectionHeader(
                                title = "你的歌单",
                                actionLabel = "音乐库",
                                onAction = { controller.selectTab(AppTab.Library) },
                            )
                        }
                        item(key = "playlists") {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = AppSpacing.md),
                                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                            ) {
                                items(playlists, key = { it.stableKey }) { playlist ->
                                    PlaylistCard(
                                        playlist = playlist,
                                        modifier = Modifier.width(156.dp),
                                        subtitleOverride =
                                            playlist.subtitle.ifBlank {
                                                if (playlist.songCount > 0) "${playlist.songCount} 首歌曲" else "我的歌单"
                                            },
                                        onClick = { controller.push(AppRoute.PlaylistDetail(playlist)) },
                                    )
                                }
                            }
                        }
                    }
                    if (today.note.isNotBlank() && !hasDaily) {
                        item(key = "note") {
                            Text(
                                text = today.note,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = AppSpacing.md, vertical = AppSpacing.xs),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun List<TrackUi>.toCollectionForTracks(): PlaylistUi? {
    val head = firstOrNull() ?: return null
    return PlaylistUi(
        id = -1001L,
        title = "每日精选",
        subtitle = "$size 首歌曲 · 每日更新",
        coverUrl = head.coverUrl,
        songCount = size,
        kind = PlaylistKindUi.Daily,
        stableKey = "daily:fallback",
        platformId = "wy",
        sourceId = "daily",
    )
}

private fun List<TrackUi>.toHeartCollectionForTracks(): PlaylistUi? {
    val head = firstOrNull() ?: return null
    return PlaylistUi(
        id = -1002L,
        title = "心动模式",
        subtitle = "$size 首为你保留的心动推荐",
        coverUrl = head.coverUrl,
        songCount = size,
        kind = PlaylistKindUi.Heart,
        stableKey = "heart:fallback",
        platformId = "wy",
        sourceId = "heart",
    )
}

private fun LazyListScope.playlistGridRows(
    keyPrefix: String,
    playlists: List<PlaylistUi>,
    columns: Int,
    subtitleFor: (PlaylistUi) -> String?,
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

@Composable
private fun HeroPair(
    dailyPlaylist: PlaylistUi?,
    dailyTracks: List<TrackUi>,
    dailyNote: String,
    heartPlaylist: PlaylistUi?,
    heartTracks: List<TrackUi>,
    loggedIn: Boolean,
    heartModeActive: Boolean,
    stacked: Boolean,
    compact: Boolean,
    onOpenDaily: () -> Unit,
    onPlayDaily: () -> Unit,
    onShuffleDaily: () -> Unit,
    onStartHeart: () -> Unit,
    onOpenHeart: () -> Unit,
    onPlayHeart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (stacked) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            DailyFeatureCard(
                playlist = dailyPlaylist,
                tracks = dailyTracks,
                note = dailyNote,
                compact = true,
                onOpen = onOpenDaily,
                onPlay = onPlayDaily,
                onShuffle = onShuffleDaily,
                modifier = Modifier.fillMaxWidth(),
            )
            HeartModeCard(
                playlist = heartPlaylist,
                tracks = heartTracks,
                loggedIn = loggedIn,
                active = heartModeActive,
                compact = true,
                onStart = onStartHeart,
                onOpen = onOpenHeart,
                onPlay = onPlayHeart,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            DailyFeatureCard(
                playlist = dailyPlaylist,
                tracks = dailyTracks,
                note = dailyNote,
                compact = compact,
                onOpen = onOpenDaily,
                onPlay = onPlayDaily,
                onShuffle = onShuffleDaily,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            HeartModeCard(
                playlist = heartPlaylist,
                tracks = heartTracks,
                loggedIn = loggedIn,
                active = heartModeActive,
                compact = compact,
                onStart = onStartHeart,
                onOpen = onOpenHeart,
                onPlay = onPlayHeart,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun DailyFeatureCard(
    playlist: PlaylistUi?,
    tracks: List<TrackUi>,
    note: String,
    compact: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val artists =
        remember(tracks) {
            tracks
                .map { it.artist }
                .filter { it.isNotBlank() }
                .distinct()
                .take(2)
                .joinToString(" / ")
        }
    val supporting =
        remember(playlist, artists, tracks.size) {
            if (playlist == null) {
                note.ifBlank { "登录后每天更新 30 首为你挑选的歌曲" }
            } else {
                listOf(playlist.subtitle.ifBlank { "${tracks.size} 首歌曲" }, artists)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
            }
        }
    ShapedPanel(
        onClick = { if (playlist != null) onOpen() },
        modifier = modifier,
        shape = ExpressiveShapes.container("home-daily"),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier =
                            Modifier
                                .size(8.dp)
                                .clip(ExpressiveShapes.marker("今日推荐").toExpressiveShape())
                                .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.55f)),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "今日推荐",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                        maxLines = 1,
                    )
                }
                TextButton(
                    onClick = onOpen,
                    enabled = playlist != null,
                    colors =
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("查看歌单", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                text = playlist?.title ?: "每日精选",
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier.fillMaxWidth().height(if (compact) 96.dp else 112.dp),
            ) {
                CoverArt(
                    url = playlist?.coverUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    shape = ExpressiveShapes.heroMediaShape,
                    edgeDp = 512,
                )
                // MaterialShapes stay as a crisp sticker instead of being stretched into the mask.
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(36.dp)
                            .clip(MaterialShapes.Cookie6Sided.toShape())
                            .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(6.dp))
            if (compact) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Button(
                        onClick = onPlay,
                        enabled = tracks.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("播放 ${tracks.size} 首", maxLines = 1)
                    }
                    TextButton(
                        onClick = onShuffle,
                        enabled = tracks.isNotEmpty(),
                        colors =
                            ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("随机", maxLines = 1)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(
                        onClick = onPlay,
                        enabled = tracks.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("播放 ${tracks.size} 首", maxLines = 1)
                    }
                    TextButton(
                        onClick = onShuffle,
                        enabled = tracks.isNotEmpty(),
                        colors =
                            ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("随机", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeartModeCard(
    playlist: PlaylistUi?,
    tracks: List<TrackUi>,
    loggedIn: Boolean,
    active: Boolean,
    compact: Boolean,
    onStart: () -> Unit,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val supporting =
        when {
            playlist != null -> playlist.subtitle.ifBlank { "红心老歌 + 新歌推荐 · ${tracks.size} 首" }
            !loggedIn -> "登录后根据红心歌单和当前播放歌曲生成推荐"
            else -> "红心老歌 + 新歌推荐交替播放"
        }
    val actionLabel =
        when {
            !loggedIn -> "登录开启"
            active -> "心动模式进行中"
            else -> "开启心动"
        }
    ShapedPanel(
        onClick = onStart,
        modifier = modifier.semantics { contentDescription = "开启心动模式" },
        shape = ExpressiveShapes.container("home-heart"),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier =
                            Modifier
                                .size(9.dp)
                                .clip(MaterialShapes.Heart.toShape())
                                .background(MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.6f)),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "官方推荐",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                        maxLines = 1,
                    )
                }
                TextButton(
                    onClick = onOpen,
                    enabled = playlist != null,
                    colors =
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("心动歌单", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                text = "心动模式",
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier.fillMaxWidth().height(if (compact) 96.dp else 112.dp),
            ) {
                CoverArt(
                    url = playlist?.coverUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    shape = ExpressiveShapes.heroMediaShape,
                    edgeDp = 512,
                )
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(38.dp)
                            .clip(MaterialShapes.SoftBurst.toShape())
                            .background(MaterialTheme.colorScheme.secondary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(6.dp))
            if (compact) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Button(
                        onClick = onStart,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(actionLabel, maxLines = 1)
                    }
                    TextButton(
                        onClick = onPlay,
                        enabled = tracks.isNotEmpty(),
                        colors =
                            ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("试听歌单", maxLines = 1)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(
                        onClick = onStart,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(actionLabel, maxLines = 1)
                    }
                    TextButton(
                        onClick = onPlay,
                        enabled = tracks.isNotEmpty(),
                        colors =
                            ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("试听歌单", maxLines = 1)
                    }
                }
            }
        }
    }
}
