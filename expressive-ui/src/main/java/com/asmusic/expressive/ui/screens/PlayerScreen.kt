package com.asmusic.expressive.ui.screens

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.AmllImmersiveLyrics
import com.asmusic.expressive.ui.components.CommentsSheet
import com.asmusic.expressive.ui.components.CoverArt
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.ExpressivePlayButton
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.ShapedIconButton
import com.asmusic.expressive.ui.components.TrackRow
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.design.LyricsIndex
import com.asmusic.expressive.ui.design.MotionPolicy
import com.asmusic.expressive.ui.design.MusicPulseState
import com.asmusic.expressive.ui.design.PlayerCoverShapeOption
import com.asmusic.expressive.ui.design.PlayerSheetState
import com.asmusic.expressive.ui.design.coverDerivedColorScheme
import com.asmusic.expressive.ui.design.expressiveSafeDrawingPadding
import com.asmusic.expressive.ui.design.rememberMorphingRandomChipPair
import com.asmusic.expressive.ui.design.rememberMorphingShape
import com.asmusic.expressive.ui.design.rememberMusicPulse
import com.asmusic.expressive.ui.port.ArtistUi
import com.asmusic.expressive.ui.port.ArtworkPort
import com.asmusic.expressive.ui.port.CoverColorModeUi
import com.asmusic.expressive.ui.port.LyricLineUi
import com.asmusic.expressive.ui.port.LyricsUi
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.registry.LocalExpressiveRegistries
import com.asmusic.expressive.ui.registry.PlayerActionContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.math.abs

@Composable
fun PlayerScreen(
    controller: AppController,
    state: AppUiState,
    dockSidePanel: Boolean = false,
    sheet: PlayerSheetState? = null,
    sheetTravelPx: Float = 0f,
    onSurfaceColorChange: ((Color) -> Unit)? = null,
) {
    val track = state.player.current
    if (track == null) {
        LaunchedEffect(Unit) { controller.closePlayer() }
        return
    }
    val baseScheme = MaterialTheme.colorScheme
    val palette = rememberPalette(track.coverUrl, controller.ports.artwork)
    val playerCoverScheme =
        remember(baseScheme, palette, state.preferences.coverColorMode) {
            if (state.preferences.coverColorMode == CoverColorModeUi.PlayerOnly && palette.isNotEmpty()) {
                coverDerivedColorScheme(baseScheme, palette.map { it.toArgb() })
            } else {
                null
            }
        }
    // Hoisted above the cover-scheme branch so the shapes survive palette/theme switches and
    // morph on every track change through the official MaterialShapes transition.
    val (shapePickerButtonShape, addToPlaylistButtonShape) =
        rememberMorphingRandomChipPair(track.key, LocalReduceMotion.current)
    if (playerCoverScheme != null) {
        MaterialTheme(
            colorScheme = playerCoverScheme,
            shapes = MaterialTheme.shapes,
            typography = MaterialTheme.typography,
        ) {
            PlayerScreenContent(
                controller = controller,
                state = state,
                dockSidePanel = dockSidePanel,
                sheet = sheet,
                sheetTravelPx = sheetTravelPx,
                onSurfaceColorChange = onSurfaceColorChange,
                shapePickerButtonShape = shapePickerButtonShape,
                addToPlaylistButtonShape = addToPlaylistButtonShape,
            )
        }
    } else {
        PlayerScreenContent(
            controller = controller,
            state = state,
            dockSidePanel = dockSidePanel,
            sheet = sheet,
            sheetTravelPx = sheetTravelPx,
            onSurfaceColorChange = onSurfaceColorChange,
            shapePickerButtonShape = shapePickerButtonShape,
            addToPlaylistButtonShape = addToPlaylistButtonShape,
        )
    }
}

@Composable
private fun PlayerScreenContent(
    controller: AppController,
    state: AppUiState,
    dockSidePanel: Boolean,
    sheet: PlayerSheetState?,
    sheetTravelPx: Float,
    onSurfaceColorChange: ((Color) -> Unit)?,
    shapePickerButtonShape: Shape,
    addToPlaylistButtonShape: Shape,
) {
    val player = state.player
    val track = player.current
    if (track == null) {
        LaunchedEffect(Unit) { controller.closePlayer() }
        return
    }
    val prefs = state.preferences
    val coverShapeOption = PlayerCoverShapeOption.fromId(prefs.playerCoverShape)
    val surfaceColor = MaterialTheme.colorScheme.surface
    SideEffect { onSurfaceColorChange?.invoke(surfaceColor) }
    val lyricsLoad = rememberLoad("player-lyrics", track.key) { controller.ports.lyrics.lyrics(track) }
    // Keep the lyrics sheet open when skipping from its own transport controls so the new track
    // loads in place and the previous/next shapes can morph.
    var lyricsOpen by remember { mutableStateOf(false) }
    var shapePickerOpen by remember(track.key) { mutableStateOf(false) }
    var commentsOpen by remember(track.key) { mutableStateOf(false) }
    var sidePanelBackProgress by remember { mutableFloatStateOf(0f) }
    val reduceMotion = LocalReduceMotion.current
    // Swipe down from the top bar to collapse the player, matching the bottom-dock swipe-up open.
    val dismissScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 88.dp.toPx() }
    val maxDismissPx = dismissThresholdPx * 2.4f
    val dismissOffset = remember { Animatable(0f) }
    var dismissDrag by remember { mutableFloatStateOf(0f) }
    val dismissDragModifier =
        Modifier.pointerInput(dismissThresholdPx, reduceMotion) {
            detectVerticalDragGestures(
                onVerticalDrag = { change, dragAmount ->
                    val next = (dismissDrag + dragAmount).coerceIn(0f, maxDismissPx)
                    if (next > 0f) {
                        change.consume()
                        dismissDrag = next
                    }
                },
                onDragEnd = {
                    if (dismissDrag > dismissThresholdPx) {
                        dismissDrag = 0f
                        controller.closePlayer()
                    } else {
                        dismissScope.launch {
                            dismissOffset.snapTo(dismissDrag)
                            dismissDrag = 0f
                            if (reduceMotion) {
                                dismissOffset.snapTo(0f)
                            } else {
                                dismissOffset.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 560f))
                            }
                        }
                    }
                },
                onDragCancel = {
                    dismissScope.launch {
                        dismissOffset.snapTo(dismissDrag)
                        dismissDrag = 0f
                        if (reduceMotion) {
                            dismissOffset.snapTo(0f)
                        } else {
                            dismissOffset.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 560f))
                        }
                    }
                },
            )
        }

    val overlayBlocksPlayerBack = lyricsOpen || state.queueExpanded || commentsOpen || shapePickerOpen
    val platformId = track.platformId.ifBlank { "wy" }
    // 优先平台字符串 ID；旧数据缺字段时回退数字 ID；仍无有效 ID 时控件保持不可点击。
    val artistSourceId =
        track.artistSourceId.ifBlank {
            track.artistId
                .takeIf { it > 0L }
                ?.toString()
                .orEmpty()
        }
    val albumSourceId =
        track.albumSourceId.ifBlank {
            track.albumId
                .takeIf { it > 0L }
                ?.toString()
                .orEmpty()
        }
    val onOpenArtist: (() -> Unit)? =
        if (track.artist.isNotBlank() && !track.isLocal && artistSourceId.isNotBlank()) {
            {
                if (!dockSidePanel) controller.closePlayer()
                controller.push(
                    AppRoute.ArtistDetail(
                        ArtistUi(
                            id = track.artistId,
                            name = track.artist,
                            subtitle = track.platformLabel,
                            platformLabel = track.platformLabel,
                            stableKey = "artist:$platformId:${artistSourceId.ifBlank { track.artist }}",
                            platformId = platformId,
                            sourceId = artistSourceId,
                        ),
                    ),
                )
            }
        } else {
            null
        }
    val onOpenAlbum: (() -> Unit)? =
        if (track.album.isNotBlank() && !track.isLocal && albumSourceId.isNotBlank()) {
            {
                if (!dockSidePanel) controller.closePlayer()
                controller.push(
                    AppRoute.AlbumDetail(
                        PlaylistUi(
                            id = track.albumId,
                            title = track.album,
                            subtitle = track.artist,
                            coverUrl = track.coverUrl,
                            kind = PlaylistKindUi.Album,
                            stableKey = "album:$platformId:${albumSourceId.ifBlank { track.album }}",
                            platformId = platformId,
                            sourceId = albumSourceId,
                            sourceLabels = listOf(track.sourceLabel).filter { it.isNotBlank() },
                            platformLabel = track.platformLabel,
                        ),
                    ),
                )
            }
        } else {
            null
        }
    if (sheet != null) {
        PredictiveBackHandler(enabled = !overlayBlocksPlayerBack) { events ->
            try {
                events.collect { event ->
                    sheet.beginDrag()
                    sheet.dragTo((1f - event.progress).coerceIn(0f, 1f))
                }
                val wasExpanded = state.playerExpanded
                controller.closePlayer()
                if (!wasExpanded) sheet.settle(0f, reduceMotion)
            } catch (cancel: CancellationException) {
                sheet.settle(if (state.playerExpanded) 1f else 0f, reduceMotion)
                throw cancel
            }
        }
    } else {
        PredictiveBackHandler(
            enabled =
                state.playerExpanded &&
                    !overlayBlocksPlayerBack &&
                    !(dockSidePanel && state.queueExpanded),
        ) { events ->
            try {
                events.collect { event ->
                    sidePanelBackProgress = event.progress.coerceIn(0f, 1f)
                }
                controller.closePlayer()
            } catch (cancel: CancellationException) {
                sidePanelBackProgress = 0f
                throw cancel
            }
        }
        if (dockSidePanel && state.queueExpanded) {
            PredictiveBackHandler(enabled = true) { events ->
                try {
                    events.collect { event ->
                        sidePanelBackProgress = event.progress.coerceIn(0f, 1f)
                    }
                    sidePanelBackProgress = 0f
                    controller.setQueueExpanded(false)
                } catch (cancel: CancellationException) {
                    sidePanelBackProgress = 0f
                    throw cancel
                }
            }
        }
    }

    // Docked side panels swap to the queue as a secondary view instead of covering the app with a sheet.
    if (dockSidePanel && state.queueExpanded) {
        QueuePanel(
            controller = controller,
            state = state,
            onBack = { controller.setQueueExpanded(false) },
        )
        return
    }

    val palette = rememberPalette(track.coverUrl, controller.ports.artwork)
    val duration = state.progress.durationMs.takeIf { it > 0L } ?: track.durationMs
    val position = state.progress.positionMs.coerceIn(0L, duration.coerceAtLeast(0L))
    val highlight = palette.getOrNull(0) ?: MaterialTheme.colorScheme.primaryContainer
    // One shared breath + rhythm clock keeps the cover, ripples and giant skip shapes in sync.
    val artworkBreathScale =
        if (MotionPolicy.useBreathingArtwork(player.isPlaying, reduceMotion)) {
            val transition = rememberInfiniteTransition(label = "artwork-breath")
            val value by
                transition.animateFloat(
                    initialValue = 1f,
                    targetValue = 1.018f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 3_400, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                    label = "artwork-scale",
                )
            value
        } else {
            1f
        }
    val musicPulse =
        rememberMusicPulse(
            isPlaying = player.isPlaying,
            reduceMotion = reduceMotion,
            trackKey = track.key,
            audio = controller.ports.audio,
        )
    val sharedSheetDragModifier =
        if (sheet != null) {
            Modifier.pointerInput(sheet, sheetTravelPx, reduceMotion) {
                detectVerticalDragGestures(
                    onDragStart = { sheet.beginDrag() },
                    onVerticalDrag = { change, dragAmount ->
                        val travel = sheetTravelPx.coerceAtLeast(1f)
                        val next = (sheet.progress - dragAmount / travel).coerceIn(0f, 1f)
                        if (next != sheet.progress) {
                            change.consume()
                            sheet.dragTo(next)
                        }
                    },
                    onDragEnd = {
                        if (sheet.progress < 0.82f) {
                            controller.closePlayer()
                        } else {
                            sheet.settle(1f, reduceMotion)
                        }
                    },
                    onDragCancel = {
                        if (sheet.progress < 0.82f) {
                            controller.closePlayer()
                        } else {
                            sheet.settle(1f, reduceMotion)
                        }
                    },
                )
            }
        } else {
            Modifier
        }
    val meteor = remember { CoverMeteorState() }
    LaunchedEffect(track.key) { meteor.reset() }
    val completeCoverLike = {
        if (state.player.isLiked) {
            controller.showMessage("《${track.title}》已在喜欢的音乐中")
        } else {
            controller.toggleLike()
        }
    }
    val openComments = { if (track.supportsComments) commentsOpen = true }
    val openLyrics = { lyricsOpen = true }
    val lyricsValue = (lyricsLoad as? LoadState.Success)?.value
    val playerActions =
        LocalExpressiveRegistries.current.playerActions.visibleActionsFor(
            PlayerActionContext(
                track = track,
                downloaded = player.downloadedKeys.contains(track.key) || track.downloaded,
                hasLyrics = lyricsValue?.lines?.isNotEmpty() == true,
                lyricsMessage = lyricsValue?.message,
                currentLyricText = {
                    currentLyricLine(lyricsLoad, state.progress.positionMs.coerceAtLeast(0L))?.text
                },
                currentLyricTranslation = {
                    currentLyricLine(lyricsLoad, state.progress.positionMs.coerceAtLeast(0L))?.translation
                },
                onOpenComments = openComments,
                onOpenLyrics = openLyrics,
            ),
        )

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (lyricsOpen) Modifier.clearAndSetSemantics {} else Modifier)
                .then(sharedSheetDragModifier)
                .graphicsLayer {
                    if (sheet == null) {
                        val pull = dismissDrag + dismissOffset.value
                        translationX = if (dockSidePanel) size.width * sidePanelBackProgress else 0f
                        translationY = pull
                        alpha = 1f - (pull / (dismissThresholdPx * 6f)).coerceIn(0f, 0.16f)
                    } else {
                        translationY = 0f
                        alpha = 1f
                    }
                }.background(MaterialTheme.colorScheme.surface),
        ) {
            // Cover tint is scoped to the player only; other surfaces stay on the theme scheme.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(highlight.copy(alpha = 0.32f), Color.Transparent),
                        ),
                    ),
            )
            CoverMeteorOverlay(state = meteor, modifier = Modifier.fillMaxSize())
            BoxWithConstraints(Modifier.fillMaxSize().expressiveSafeDrawingPadding()) {
                val wide = maxWidth >= 720.dp
                if (wide) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The cover ripple draws past the artwork bounds; keep the artwork/stage
                        // layer below the chrome column so it never paints over the controls.
                        BoxWithConstraints(
                            modifier = Modifier.weight(1.05f).fillMaxHeight().zIndex(-1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            val artSize = minOf(maxWidth * 0.82f, maxHeight * 0.62f)
                            PlayerArtwork(
                                track = track,
                                coverOption = coverShapeOption,
                                breathScale = artworkBreathScale,
                                pulse = musicPulse,
                                size = artSize,
                                meteor = meteor,
                                onCompleteLike = completeCoverLike,
                            )
                        }
                        Column(
                            modifier =
                                Modifier
                                    .weight(1.15f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 16.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            PlayerTopBar(
                                shapePickerShape = shapePickerButtonShape,
                                addToPlaylistShape = addToPlaylistButtonShape,
                                onOpenShapePicker = { shapePickerOpen = true },
                                onAddToPlaylist = { controller.openAddToPlaylist(track) },
                                onCollapse = controller::closePlayer,
                                dragHandleModifier = if (sheet == null) dismissDragModifier else Modifier,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                            Spacer(Modifier.height(14.dp))
                            PlayerStage(
                                track = track,
                                breathScale = artworkBreathScale,
                                pulse = musicPulse,
                                onPrevious = controller::previous,
                                onNext = controller::next,
                                onOpenArtist = onOpenArtist,
                                onOpenAlbum = onOpenAlbum,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(6.dp))
                            PlaybackCapsule(
                                isPlaying = player.isPlaying,
                                positionMs = position,
                                durationMs = duration,
                                onTogglePlay = controller::togglePlay,
                                onSeekFraction = controller::seekToFraction,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            )
                            Spacer(Modifier.height(16.dp))
                            PlayerBottomDock(
                                controller = controller,
                                state = state,
                                lyricsLoad = lyricsLoad,
                                actions = playerActions,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PlayerTopBar(
                            shapePickerShape = shapePickerButtonShape,
                            addToPlaylistShape = addToPlaylistButtonShape,
                            onOpenShapePicker = { shapePickerOpen = true },
                            onAddToPlaylist = { controller.openAddToPlaylist(track) },
                            onCollapse = controller::closePlayer,
                            dragHandleModifier = if (sheet == null) dismissDragModifier else Modifier,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                        // The cover ripple draws past the artwork bounds; keep the artwork/stage
                        // layer at the bottom so the top bar, capsule and dock stay unaffected.
                        BoxWithConstraints(
                            modifier = Modifier.weight(1f).fillMaxWidth().zIndex(-1f),
                        ) {
                            // The artwork, the giant skip buttons and the song credits share the
                            // space above the playback capsule. Keep the skip + credits group
                            // vertically centered between the cover bottom and the capsule top so
                            // it never hugs the capsule when bubble space is no longer reserved.
                            val horizontalPadding = 20.dp
                            val stageHeight = (maxWidth * 0.42f).coerceIn(124.dp, 196.dp)
                            val topGap = 12.dp
                            val minStageGap = 12.dp
                            val artSize =
                                minOf(
                                    maxWidth - horizontalPadding * 2 - 8.dp,
                                    340.dp,
                                    (maxHeight - topGap - stageHeight - minStageGap * 2)
                                        .coerceAtLeast(64.dp),
                                )
                            val remainingGap =
                                (maxHeight - topGap - artSize - stageHeight).coerceAtLeast(0.dp)
                            val stageGap = remainingGap / 2
                            val stageTop = topGap + artSize + stageGap
                            Box(
                                modifier = Modifier.align(Alignment.TopCenter).offset(y = topGap),
                            ) {
                                PlayerArtwork(
                                    track = track,
                                    coverOption = coverShapeOption,
                                    breathScale = artworkBreathScale,
                                    pulse = musicPulse,
                                    size = artSize,
                                    meteor = meteor,
                                    onCompleteLike = completeCoverLike,
                                )
                            }
                            PlayerStage(
                                track = track,
                                breathScale = artworkBreathScale,
                                pulse = musicPulse,
                                onPrevious = controller::previous,
                                onNext = controller::next,
                                onOpenArtist = onOpenArtist,
                                onOpenAlbum = onOpenAlbum,
                                modifier =
                                    Modifier
                                        .align(Alignment.TopCenter)
                                        .offset(y = stageTop)
                                        .fillMaxWidth(),
                            )
                        }
                        PlaybackCapsule(
                            isPlaying = player.isPlaying,
                            positionMs = position,
                            durationMs = duration,
                            onTogglePlay = controller::togglePlay,
                            onSeekFraction = controller::seekToFraction,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        )
                        Spacer(Modifier.height(16.dp))
                        PlayerBottomDock(
                            controller = controller,
                            state = state,
                            lyricsLoad = lyricsLoad,
                            actions = playerActions,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
            if (state.queueExpanded) {
                QueueBottomSheet(controller = controller, state = state)
            }
            if (commentsOpen && track.supportsComments) {
                CommentsSheet(
                    track = track,
                    comments = controller.ports.comments,
                    onDismiss = { commentsOpen = false },
                    onLogin = {
                        commentsOpen = false
                        controller.push(AppRoute.Accounts)
                    },
                    onMessage = controller::showMessage,
                )
            }
            if (shapePickerOpen) {
                PlayerCoverShapeSheet(
                    currentId = coverShapeOption.id,
                    autoPolygon = ExpressiveShapes.trackCover(track.key),
                    onSelect = { option ->
                        controller.setPlayerCoverShape(option.id)
                        shapePickerOpen = false
                    },
                    onDismiss = { shapePickerOpen = false },
                )
            }
        }
        LyricsSlideHost(
            open = lyricsOpen,
            onClosed = { lyricsOpen = false },
            reduceMotion = reduceMotion,
            swipeBackEnabled = !state.queueExpanded && !commentsOpen && !shapePickerOpen,
        ) { requestClose ->
            LyricsPage(
                track = track,
                lyricsLoad = lyricsLoad,
                state = state,
                controller = controller,
                onClose = requestClose,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerArtwork(
    track: TrackUi,
    coverOption: PlayerCoverShapeOption,
    breathScale: Float,
    pulse: MusicPulseState?,
    size: Dp,
    meteor: CoverMeteorState,
    onCompleteLike: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val latestCompleteLike by rememberUpdatedState(onCompleteLike)
    var holding by remember(track.key) { mutableStateOf(false) }
    val coverShape = rememberMorphingShape(coverOption.resolve(track.key), reduceMotion)
    val holdModifier =
        Modifier
            .onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInRoot()
                meteor.updateCoverBounds(
                    centerInRoot = bounds.center,
                    radiusPx = minOf(bounds.width, bounds.height) / 2f,
                )
            }.pointerInput(track.key, reduceMotion) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var releasedEarly = false
                    var abandoned = false
                    val timedOut =
                        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    abandoned = true
                                    break
                                }
                                if (!change.pressed) {
                                    releasedEarly = true
                                    break
                                }
                                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                    abandoned = true
                                    break
                                }
                            }
                            true
                        } == null
                    if (timedOut && !releasedEarly && !abandoned) {
                        holding = true
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                change.consume()
                                if (!change.pressed) break
                            }
                        } finally {
                            holding = false
                        }
                    }
                }
            }
    LaunchedEffect(holding, track.key, reduceMotion) {
        if (!holding) return@LaunchedEffect
        if (reduceMotion) {
            latestCompleteLike()
            return@LaunchedEffect
        }
        meteor.beginCharge()
        var completed = false
        try {
            var elapsed = 0f
            var last = withFrameNanos { it }
            while (isActive) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                elapsed += dt
                val progress = (elapsed / COVER_LIKE_CHARGE_SECONDS).coerceIn(0f, 1f)
                meteor.setCharge(progress)
                if (progress >= 1f) {
                    completed = true
                    meteor.triggerBurst()
                    latestCompleteLike()
                    scope.launch {
                        meteor.charge.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
                        )
                    }
                    scope.launch {
                        meteor.punch.snapTo(0f)
                        meteor.punch.animateTo(1f, tween(durationMillis = 70))
                        meteor.punch.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 340f))
                    }
                    break
                }
            }
        } finally {
            if (!completed && meteor.active) {
                meteor.stopEmission()
                scope.launch {
                    meteor.charge.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.56f, stiffness = 440f),
                    )
                }
            }
        }
    }
    Box(modifier = Modifier.size(size).then(holdModifier), contentAlignment = Alignment.Center) {
        CoverRipple(shape = coverShape, pulse = pulse, modifier = Modifier.fillMaxSize())
        CoverArt(
            url = track.coverUrl,
            contentDescription = "${track.title} 封面",
            modifier =
                Modifier.fillMaxSize().graphicsLayer {
                    val energy = pulse?.energy ?: 0f
                    val onset = pulse?.onset ?: 0f
                    val scale =
                        breathScale *
                            (1f + 0.012f * energy + 0.022f * onset) *
                            (1f + 0.12f * meteor.charge.value + 0.06f * meteor.punch.value)
                    scaleX = scale
                    scaleY = scale
                },
            shape = coverShape,
            edgeDp = 1024,
        )
    }
}

private const val COVER_LIKE_CHARGE_SECONDS = 1.5f

@Composable
internal fun ExpressiveSeekBar(
    fraction: Float,
    isPlaying: Boolean,
    enabled: Boolean,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    progressColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    var widthPx by remember { mutableIntStateOf(1) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val shown = (dragFraction ?: fraction).coerceIn(0f, 1f)
    val reduceMotion = LocalReduceMotion.current
    val gestureModifier =
        Modifier
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(enabled, widthPx) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    onSeek((offset.x / widthPx).coerceIn(0f, 1f))
                }
            }.pointerInput(enabled, widthPx) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        dragFraction?.let(onSeek)
                        dragFraction = null
                    },
                    onDragCancel = { dragFraction = null },
                ) { change, dragAmount ->
                    change.consume()
                    dragFraction = ((dragFraction ?: fraction) + dragAmount / widthPx).coerceIn(0f, 1f)
                }
            }
    val semanticsModifier =
        Modifier.semantics {
            contentDescription = "播放进度"
            progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
            customActions =
                listOf(
                    CustomAccessibilityAction("快进百分之十") {
                        if (enabled) {
                            onSeek((shown + 0.1f).coerceIn(0f, 1f))
                            true
                        } else {
                            false
                        }
                    },
                    CustomAccessibilityAction("快退百分之十") {
                        if (enabled) {
                            onSeek((shown - 0.1f).coerceIn(0f, 1f))
                            true
                        } else {
                            false
                        }
                    },
                )
        }
    Box(
        modifier = modifier.then(gestureModifier).then(semanticsModifier).height(42.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (MotionPolicy.useWavyProgress(isPlaying, reduceMotion)) {
            LinearWavyProgressIndicator(
                progress = { shown },
                modifier = Modifier.fillMaxWidth(),
                color = progressColor,
                trackColor = trackColor,
                amplitude = { 4f },
            )
        } else {
            LinearProgressIndicator(
                progress = { shown },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = progressColor,
                trackColor = trackColor,
            )
        }
    }
}

@Composable
private fun QueuePanel(
    controller: AppController,
    state: AppUiState,
    onBack: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        QueueContent(
            controller = controller,
            state = state,
            onBack = onBack,
            fillHeight = true,
            modifier =
                Modifier
                    .fillMaxSize()
                    .expressiveSafeDrawingPadding()
                    .padding(horizontal = AppSpacing.md, vertical = AppSpacing.xs),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueBottomSheet(
    controller: AppController,
    state: AppUiState,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { controller.setQueueExpanded(false) },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        QueueContent(
            controller = controller,
            state = state,
            modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md).padding(bottom = 24.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QueueContent(
    controller: AppController,
    state: AppUiState,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,
    onBack: (() -> Unit)? = null,
) {
    val queue = state.player.queue
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragPointerY by remember { mutableFloatStateOf(-1f) }
    var handleTop by remember { mutableFloatStateOf(0f) }
    var listTop by remember { mutableFloatStateOf(0f) }
    var listBottom by remember { mutableFloatStateOf(0f) }
    val listState = rememberLazyListState()
    val dragStepPx = with(LocalDensity.current) { 56.dp.toPx() }
    val edgeZonePx = with(LocalDensity.current) { 72.dp.toPx() }
    val stableKeys =
        remember(queue) {
            val seen = mutableMapOf<String, Int>()
            queue.map { track ->
                val occurrence = seen.getOrDefault(track.key, 0)
                seen[track.key] = occurrence + 1
                "${track.key}#$occurrence"
            }
        }
    // Holding the drag handle near the list's visible edge scrolls the viewport and pulls the
    // dragged row across the items scrolled past it.
    LaunchedEffect(draggingKey, listTop, listBottom) {
        if (draggingKey == null) return@LaunchedEffect
        while (isActive) {
            val index = draggingIndex
            if (index < 0 || index >= queue.size || dragPointerY < 0f) break
            val nearTop = dragPointerY < listTop + edgeZonePx
            val nearBottom = dragPointerY > listBottom - edgeZonePx
            if (nearTop && index > 0) {
                val scrolled = listState.scrollBy(-dragStepPx)
                if (scrolled < 0f) {
                    draggingIndex = index - 1
                    controller.moveQueueItem(index, index - 1)
                }
            } else if (nearBottom && index < queue.lastIndex) {
                val scrolled = listState.scrollBy(dragStepPx)
                if (scrolled > 0f) {
                    draggingIndex = index + 1
                    controller.moveQueueItem(index, index + 1)
                }
            }
            delay(110)
        }
    }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "关闭播放队列")
                }
            }
            Column(Modifier.weight(1f)) {
                Text("播放队列", style = MaterialTheme.typography.titleLargeEmphasized)
                Text(
                    "${queue.size} 首 · ${state.player.playMode.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = controller::cyclePlayMode) { Text("切换播放模式") }
        }
        LazyColumn(
            state = listState,
            modifier =
                if (fillHeight) {
                    Modifier.fillMaxWidth().weight(1f)
                } else {
                    Modifier.fillMaxWidth().heightIn(max = 480.dp)
                }.onGloballyPositioned { coordinates ->
                    val top = coordinates.positionInWindow().y
                    listTop = top
                    listBottom = top + coordinates.size.height
                },
            contentPadding = if (fillHeight) PaddingValues(bottom = 24.dp) else PaddingValues(0.dp),
        ) {
            itemsIndexed(queue, key = { index, _ -> stableKeys.getOrElse(index) { "queue-$index" } }) { index, track ->
                val current = index == state.player.queueIndex
                val latestIndex = rememberUpdatedState(index)
                TrackRow(
                    track = track,
                    index = index,
                    isCurrent = current,
                    isPlaying = current && state.player.isPlaying,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .then(
                                if (draggingKey == track.key) {
                                    Modifier.background(
                                        MaterialTheme.colorScheme.secondaryContainer,
                                        MaterialShapes.Cookie4Sided.toShape(),
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                    onClick = { controller.playQueueIndex(index) },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = { controller.moveQueueItem(index, index - 1) },
                                    enabled = index > 0,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = "上移《${track.title}》",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { controller.moveQueueItem(index, index + 1) },
                                    enabled = index < queue.lastIndex,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "下移《${track.title}》",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Box(
                                modifier =
                                    Modifier
                                        .size(36.dp)
                                        .onGloballyPositioned { coordinates ->
                                            handleTop = coordinates.positionInWindow().y
                                        }.semantics { contentDescription = "拖动《${track.title}》调整顺序" }
                                        .pointerInput(track.key, queue.size) {
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = false)
                                                // Claim the pointer before the queue LazyColumn can scroll.
                                                down.consume()
                                                var accumulated = 0f
                                                draggingKey = track.key
                                                draggingIndex = latestIndex.value
                                                dragPointerY = handleTop + down.position.y
                                                try {
                                                    while (true) {
                                                        val event = awaitPointerEvent()
                                                        val change = event.changes.firstOrNull { it.id == down.id }
                                                        if (change == null || !change.pressed) {
                                                            change?.consume()
                                                            break
                                                        }
                                                        accumulated += change.positionChange().y
                                                        dragPointerY = handleTop + change.position.y
                                                        change.consume()
                                                        while (accumulated > dragStepPx && draggingIndex < queue.lastIndex) {
                                                            val from = draggingIndex
                                                            controller.moveQueueItem(from, from + 1)
                                                            draggingIndex = from + 1
                                                            accumulated -= dragStepPx
                                                        }
                                                        while (accumulated < -dragStepPx && draggingIndex > 0) {
                                                            val from = draggingIndex
                                                            controller.moveQueueItem(from, from - 1)
                                                            draggingIndex = from - 1
                                                            accumulated += dragStepPx
                                                        }
                                                    }
                                                } finally {
                                                    draggingKey = null
                                                    draggingIndex = -1
                                                    dragPointerY = -1f
                                                }
                                            }
                                        },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.DragHandle,
                                    contentDescription = null,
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

internal fun currentLyricLine(
    load: LoadState<LyricsUi>,
    positionMs: Long,
): LyricLineUi? {
    val lines = (load as? LoadState.Success)?.value?.lines ?: return null
    return lines.lastOrNull { it.timeMs <= positionMs } ?: lines.firstOrNull()
}

@Composable
private fun rememberPalette(
    url: String?,
    artwork: ArtworkPort,
): List<Color> {
    var palette by remember(url) { mutableStateOf<List<Color>>(emptyList()) }
    LaunchedEffect(url) {
        palette =
            if (url.isNullOrBlank()) {
                emptyList()
            } else {
                runCatching { artwork.palette(url) }.getOrNull()?.map { Color(it) } ?: emptyList()
            }
    }
    return palette
}

internal fun formatTime(ms: Long): String {
    val totalSeconds = (abs(ms) / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
