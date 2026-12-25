@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.StarRate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppTab
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.CoverArt
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.PageHeaderAction
import com.asmusic.expressive.ui.components.PageTitle
import com.asmusic.expressive.ui.components.PlaylistCard
import com.asmusic.expressive.ui.components.SectionHeader
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.responsiveGridColumns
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
                        PageHeaderAction(
                            icon = Icons.Rounded.Search,
                            contentDescription = "搜索",
                            onClick = { controller.push(AppRoute.Search) },
                        )
                        PageHeaderAction(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "刷新",
                            onClick = controller::refresh,
                        )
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
                            modifier = Modifier.padding(horizontal = AppSpacing.md),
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

private val HeroCardShape = RoundedCornerShape(32.dp)
private val HeroCoverShape = RoundedCornerShape(22.dp)
private val HeroShadowOffset = 8.dp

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
            modifier = modifier.fillMaxWidth(),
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
                modifier = Modifier.weight(1f),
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
                modifier = Modifier.weight(1f),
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
    HeroCard(
        title = playlist?.title ?: "每日精选",
        label = "今日",
        labelIcon = Icons.Rounded.StarRate,
        supporting = supporting,
        coverUrl = playlist?.coverUrl,
        coverBadgeShape = MaterialShapes.Cookie6Sided.toShape(),
        coverBadgeIcon = Icons.Rounded.MusicNote,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        primaryLabel = "播放 ${tracks.size} 首",
        primaryIcon = Icons.Rounded.PlayArrow,
        primaryEnabled = tracks.isNotEmpty(),
        secondaryIcon = Icons.Rounded.Shuffle,
        secondaryDescription = "随机",
        secondaryEnabled = tracks.isNotEmpty(),
        openDescription = "查看歌单",
        openEnabled = playlist != null,
        compact = compact,
        onCardClick = if (playlist != null) onOpen else null,
        onOpen = onOpen,
        onPrimaryAction = onPlay,
        onSecondaryAction = onShuffle,
        modifier = modifier,
    )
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
    HeroCard(
        title = "心动模式",
        label = "官方",
        labelIcon = Icons.Rounded.Favorite,
        supporting = supporting,
        coverUrl = playlist?.coverUrl,
        coverBadgeShape = MaterialShapes.SoftBurst.toShape(),
        coverBadgeIcon = Icons.Rounded.Favorite,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        primaryLabel = actionLabel,
        // Keep the long "进行中" status readable in the narrow half-width card.
        primaryIcon = if (actionLabel.length > 6) null else Icons.Rounded.PlayArrow,
        primaryEnabled = true,
        secondaryIcon = Icons.Rounded.Headphones,
        secondaryDescription = "试听歌单",
        secondaryEnabled = tracks.isNotEmpty(),
        openDescription = "查看心动歌单",
        openEnabled = playlist != null,
        compact = compact,
        onCardClick = onStart,
        onOpen = onOpen,
        onPrimaryAction = onStart,
        onSecondaryAction = onPlay,
        modifier = modifier,
        cardDescription = "开启心动模式",
    )
}

@Composable
private fun HeroCard(
    title: String,
    label: String,
    labelIcon: ImageVector,
    supporting: String,
    coverUrl: String?,
    coverBadgeShape: Shape,
    coverBadgeIcon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    primaryLabel: String,
    primaryIcon: ImageVector?,
    primaryEnabled: Boolean,
    secondaryIcon: ImageVector,
    secondaryDescription: String,
    secondaryEnabled: Boolean,
    openDescription: String,
    openEnabled: Boolean,
    compact: Boolean,
    onCardClick: (() -> Unit)?,
    onOpen: () -> Unit,
    onPrimaryAction: () -> Unit,
    onSecondaryAction: () -> Unit,
    modifier: Modifier = Modifier,
    cardDescription: String? = null,
) {
    val semanticsModifier =
        if (cardDescription != null) {
            modifier.semantics { contentDescription = cardDescription }
        } else {
            modifier
        }
    val shadowColor = Color.Black.copy(alpha = if (containerColor.luminance() < 0.5f) 0.55f else 0.82f)
    ShapedPanel(
        onClick = onCardClick,
        modifier = semanticsModifier,
        shape = HeroCardShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val horizontalPadding = if (compact) 8.dp else 16.dp
            val verticalPadding = if (compact) 12.dp else 16.dp
            val stackActions = maxWidth - horizontalPadding * 2 < 120.dp
            val coverMaxWidth = if (compact) 240.dp else 200.dp
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    HeroTagPill(label = label, icon = labelIcon, contentColor = contentColor)
                    Spacer(Modifier.weight(1f))
                    FilledTonalIconButton(
                        onClick = onOpen,
                        enabled = openEnabled,
                        shape = CircleShape,
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                contentColor = contentColor,
                                disabledContainerColor = contentColor.copy(alpha = 0.06f),
                                disabledContentColor = contentColor.copy(alpha = 0.38f),
                            ),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = openDescription,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .widthIn(max = coverMaxWidth)
                            .fillMaxWidth(),
                ) {
                    Box(Modifier.fillMaxWidth().padding(end = HeroShadowOffset, bottom = HeroShadowOffset)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                            Box(
                                modifier =
                                    Modifier
                                        .matchParentSize()
                                        .offset(HeroShadowOffset, HeroShadowOffset)
                                        .clip(HeroCoverShape)
                                        .background(shadowColor),
                            )
                            CoverArt(
                                url = coverUrl,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                shape = HeroCoverShape,
                                edgeDp = 512,
                            )
                            Box(
                                modifier =
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(8.dp)
                                        .size(34.dp)
                                        .clip(coverBadgeShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = coverBadgeIcon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.80f),
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
                if (stackActions) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroPrimaryButton(
                            label = primaryLabel,
                            icon = primaryIcon,
                            enabled = primaryEnabled,
                            onClick = onPrimaryAction,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        HeroSecondaryButton(
                            icon = secondaryIcon,
                            contentDescription = secondaryDescription,
                            enabled = secondaryEnabled,
                            contentColor = contentColor,
                            onClick = onSecondaryAction,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroPrimaryButton(
                            label = primaryLabel,
                            icon = primaryIcon,
                            enabled = primaryEnabled,
                            onClick = onPrimaryAction,
                            modifier = Modifier.weight(1f),
                        )
                        HeroSecondaryButton(
                            icon = secondaryIcon,
                            contentDescription = secondaryDescription,
                            enabled = secondaryEnabled,
                            contentColor = contentColor,
                            onClick = onSecondaryAction,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroTagPill(
    label: String,
    icon: ImageVector,
    contentColor: Color,
) {
    Surface(
        shape = CircleShape,
        color = contentColor.copy(alpha = 0.10f),
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.height(30.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMediumEmphasized,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun HeroPrimaryButton(
    label: String,
    icon: ImageVector?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(2.dp))
        }
        val compactLabel = label.length > 6
        Text(
            text = label,
            style =
                if (compactLabel) {
                    MaterialTheme.typography.labelMediumEmphasized
                } else {
                    MaterialTheme.typography.labelLarge
                },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun HeroSecondaryButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = CircleShape,
        colors =
            IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = contentColor.copy(alpha = 0.12f),
                contentColor = contentColor,
                disabledContainerColor = contentColor.copy(alpha = 0.05f),
                disabledContentColor = contentColor.copy(alpha = 0.38f),
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp),
        )
    }
}
