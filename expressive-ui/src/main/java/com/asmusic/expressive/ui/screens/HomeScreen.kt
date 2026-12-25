@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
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
import com.asmusic.expressive.ui.design.LocalAppEntryEpoch
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.design.rememberMorphingRandomChipPair
import com.asmusic.expressive.ui.design.responsiveGridColumns
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Calendar

@Composable
fun HomeScreen(
    controller: AppController,
    state: AppUiState,
) {
    val load = rememberLoad("today", state.refreshToken) { controller.ports.catalog.today() }
    val reduceMotion = LocalReduceMotion.current
    val entryEpoch = LocalAppEntryEpoch.current
    val (searchShape, refreshShape) = rememberMorphingRandomChipPair(entryEpoch, reduceMotion)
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
                    // Heart-mode card is temporarily hidden from Home; the mode itself stays
                    // available through the existing player/controller APIs.
                    item(key = "daily-hero") {
                        DailyFeatureCard(
                            playlist = dailyPlaylist,
                            tracks = today.daily,
                            compact = false,
                            onOpen = { dailyPlaylist?.let { controller.push(AppRoute.PlaylistDetail(it)) } },
                            onPlay = { controller.playAll(today.daily) },
                            onShuffle = { controller.shuffleAll(today.daily) },
                            modifier = Modifier.padding(horizontal = AppSpacing.md).fillMaxWidth(),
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
private val HeroActionHeight = 48.dp
private val HeroActionSpacing = 12.dp
private val HeroRowMinWidth = 148.dp
private val FanCardShape = RoundedCornerShape(14.dp)
private val FanSlotAngles = listOf(-22f, -11f, 0f, 11f, 22f)
private val FanSlotOffsetXDp = listOf(-82f, -41f, 0f, 41f, 82f)
private val FanSlotOffsetYDp = listOf(18f, 9f, 5f, 9f, 18f)
private const val FAN_BASE_WIDTH_DP = 290f
private const val FAN_BASE_HEIGHT_DP = 150f
private const val FAN_CARD_WIDTH_DP = 88f
private const val FAN_CARD_HEIGHT_DP = 114f
private const val DAILY_COVER_ROTATE_MS = 3200L

@Composable
private fun DailyFeatureCard(
    playlist: PlaylistUi?,
    tracks: List<TrackUi>,
    compact: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val covers: List<String?> =
        remember(playlist, tracks) {
            val urls = linkedSetOf<String>()
            val playlistCover = playlist?.coverUrl?.trim().orEmpty()
            if (playlistCover.isNotEmpty()) urls.add(playlistCover)
            tracks.forEach { track ->
                val url = track.coverUrl?.trim().orEmpty()
                if (url.isNotEmpty()) urls.add(url)
            }
            if (urls.isEmpty()) listOf(null) else urls.toList()
        }
    HeroCard(
        title = playlist?.title ?: "每日精选",
        label = "今日",
        labelIcon = Icons.Rounded.StarRate,
        covers = covers,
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
private fun FannedCoverDeck(
    covers: List<String?>,
    modifier: Modifier = Modifier,
) {
    val safeCovers = if (covers.isEmpty()) listOf(null) else covers
    val reduceMotion = LocalReduceMotion.current
    var cycle by remember(safeCovers) { mutableIntStateOf(0) }
    LaunchedEffect(safeCovers, reduceMotion) {
        if (reduceMotion || safeCovers.size <= 1) return@LaunchedEffect
        while (isActive) {
            delay(DAILY_COVER_ROTATE_MS)
            cycle = (cycle + 1) % safeCovers.size
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scale = (maxWidth.value / FAN_BASE_WIDTH_DP).coerceIn(0.82f, 1f)
        val cardWidth = (FAN_CARD_WIDTH_DP * scale).dp
        val cardHeight = (FAN_CARD_HEIGHT_DP * scale).dp
        val deckHeight = (FAN_BASE_HEIGHT_DP * scale).dp
        val borderColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
        val placeholderColor = MaterialTheme.colorScheme.surfaceContainerHighest
        Box(
            modifier = Modifier.fillMaxWidth().height(deckHeight),
            contentAlignment = Alignment.TopCenter,
        ) {
            repeat(FanSlotAngles.size) { slot ->
                val cover = safeCovers[(cycle + slot) % safeCovers.size]
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .offset(
                                x = (FanSlotOffsetXDp[slot] * scale).dp,
                                y = (FanSlotOffsetYDp[slot] * scale).dp,
                            ).size(width = cardWidth, height = cardHeight)
                            .graphicsLayer {
                                rotationZ = FanSlotAngles[slot]
                                shadowElevation = 4.dp.toPx()
                                shape = FanCardShape
                                clip = true
                            }.border(1.dp, borderColor, FanCardShape)
                            .background(placeholderColor),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = cover,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            (
                                fadeIn(animationSpec = tween(340)) +
                                    scaleIn(initialScale = 0.88f, animationSpec = tween(340))
                            ) togetherWith (
                                fadeOut(animationSpec = tween(240)) +
                                    scaleOut(targetScale = 0.92f, animationSpec = tween(240))
                            )
                        },
                        label = "daily-fan-$slot",
                        contentAlignment = Alignment.Center,
                    ) { url ->
                        CoverArt(
                            url = url,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            shape = FanCardShape,
                            edgeDp = 256,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroCard(
    title: String,
    label: String,
    labelIcon: ImageVector,
    covers: List<String?>,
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
) {
    ShapedPanel(
        onClick = onCardClick,
        modifier = modifier,
        shape = HeroCardShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val horizontalPadding = if (compact) 8.dp else 16.dp
            val verticalPadding = if (compact) 12.dp else 16.dp
            val stackActions = maxWidth - horizontalPadding * 2 < HeroRowMinWidth
            val coverMaxWidth = if (compact) 280.dp else 300.dp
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
                FannedCoverDeck(
                    covers = covers,
                    modifier =
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .widthIn(max = coverMaxWidth)
                            .fillMaxWidth(),
                )
                Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
                if (stackActions) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HeroActionSpacing),
                    ) {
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
        modifier = modifier.heightIn(min = HeroActionHeight),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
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
        modifier = modifier.size(HeroActionHeight),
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
            modifier = Modifier.size(22.dp),
        )
    }
}
