package com.asmusic.expressive.ui.screens

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.AmllImmersiveLyrics
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.ExpressiveIconButton
import com.asmusic.expressive.ui.components.ExpressivePlayButton
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.ShapedIconButton
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.design.LyricsIndex
import com.asmusic.expressive.ui.design.expressiveSafeDrawingPadding
import com.asmusic.expressive.ui.design.rememberMorphingSkipPair
import com.asmusic.expressive.ui.port.LyricLineUi
import com.asmusic.expressive.ui.port.LyricsUi
import com.asmusic.expressive.ui.port.TrackUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Full-screen lyrics sheet with a shared bottom-up entrance and Android predictive back support.
 *
 * The host owns the reveal offset so both the close button and system back gesture animate the
 * same way. While a predictive back gesture is in progress the page tracks the finger 1:1 from the
 * top edge; cancelling springs it back and committing finishes the slide down.
 */
@Composable
internal fun LyricsSlideHost(
    open: Boolean,
    onClosed: () -> Unit,
    reduceMotion: Boolean,
    swipeBackEnabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (requestClose: () -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val latestOnClosed by rememberUpdatedState(onClosed)
    var closing by remember { mutableStateOf(false) }

    LaunchedEffect(open) {
        if (open) {
            closing = false
            if (reduceMotion) {
                progress.snapTo(1f)
            } else {
                progress.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 420f))
            }
        }
    }

    val requestClose: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                if (reduceMotion) {
                    progress.snapTo(0f)
                } else {
                    progress.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 520f))
                }
                closing = false
                latestOnClosed()
            }
        }
    }

    PredictiveBackHandler(enabled = open && swipeBackEnabled) { events ->
        closing = true
        try {
            events.collect { event ->
                progress.snapTo((1f - event.progress).coerceIn(0f, 1f))
            }
            if (reduceMotion) {
                progress.snapTo(0f)
            } else {
                progress.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 520f))
            }
            closing = false
            latestOnClosed()
        } catch (cancel: CancellationException) {
            closing = false
            scope.launch {
                if (reduceMotion) {
                    progress.snapTo(1f)
                } else {
                    progress.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 420f))
                }
            }
            throw cancel
        }
    }

    if (!open && progress.value <= 0.001f) return

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = size.height * (1f - progress.value)
                    // Keep the page fully opaque while it slides so the player underneath does not
                    // bleed through the lyrics text; only the reveal edge shows it.
                    alpha = if (progress.value > 0f) 1f else 0f
                }
                // Register a pointer target across the whole page so taps on non-interactive
                // lyrics whitespace never fall through to the player beneath.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent()
                        }
                    }
                },
    ) {
        content(requestClose)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LyricsPage(
    track: TrackUi,
    lyricsLoad: LoadState<LyricsUi>,
    state: AppUiState,
    controller: AppController,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val prefs = state.preferences
    val player = state.player
    val reduceMotion = LocalReduceMotion.current
    val duration = state.progress.durationMs.takeIf { it > 0L } ?: track.durationMs
    val position = state.progress.positionMs.coerceIn(0L, duration.coerceAtLeast(0L))
    val fraction = if (duration > 0L) position.toFloat() / duration else 0f
    val lines = (lyricsLoad as? LoadState.Success)?.value?.lines ?: emptyList()
    val currentLineIndex = LyricsIndex.currentLine(lines, position)
    val immersive = prefs.lyricsImmersive
    val listState = rememberLazyListState()
    // AMLL hides the system bars once the immersive WebView is attached, which zeroes live
    // WindowInsets. Capture the real bar heights first (falling back to common phone heights)
    // so the gradient top bar and monochrome transport controls stay clear of cutouts/gesture area.
    val density = LocalDensity.current
    val liveTopInset = WindowInsets.statusBars.getTop(density)
    val liveBottomInset = WindowInsets.navigationBars.getBottom(density)
    val immersiveTopInset =
        remember {
            if (liveTopInset > 0) {
                with(density) { liveTopInset.toDp() }
            } else {
                36.dp
            }
        }
    val immersiveBottomInset =
        remember {
            if (liveBottomInset > 0) {
                with(density) { liveBottomInset.toDp() }
            } else {
                20.dp
            }
        }

    LaunchedEffect(currentLineIndex, lines.size, immersive) {
        if (!immersive && lines.isNotEmpty()) {
            val target = currentLineIndex.coerceIn(0, lines.lastIndex)
            if (reduceMotion) listState.scrollToItem(target) else listState.animateScrollToItem(target)
        }
    }

    if (immersive) {
        ImmersiveLyricsLayout(
            track = track,
            lyricsLoad = lyricsLoad,
            lines = lines,
            positionMs = position,
            playing = player.isPlaying,
            durationMs = duration,
            fraction = fraction,
            showTranslation = prefs.showTranslation,
            lyricFont = prefs.lyricFont,
            reduceMotion = reduceMotion,
            onClose = onClose,
            onSetImmersive = controller::setLyricsImmersive,
            onOpenQueue = { controller.setQueueExpanded(true) },
            onSeek = controller::seekToFraction,
            onSeekMs = { controller.ports.player.seekTo(it) },
            onPrevious = controller::previous,
            onTogglePlay = controller::togglePlay,
            onNext = controller::next,
            onRetry = controller::refresh,
            topInset = immersiveTopInset,
            bottomInset = immersiveBottomInset,
            modifier = modifier,
        )
    } else {
        NormalLyricsLayout(
            track = track,
            lyricsLoad = lyricsLoad,
            lines = lines,
            positionMs = position,
            durationMs = duration,
            fraction = fraction,
            isPlaying = player.isPlaying,
            currentLineIndex = currentLineIndex,
            listState = listState,
            prefs = prefs,
            onClose = onClose,
            onSetImmersive = controller::setLyricsImmersive,
            onOpenQueue = { controller.setQueueExpanded(true) },
            onSeek = controller::seekToFraction,
            onSeekMs = { controller.ports.player.seekTo(it) },
            onPrevious = controller::previous,
            onTogglePlay = controller::togglePlay,
            onNext = controller::next,
            onRetry = controller::refresh,
            modifier = modifier,
        )
    }
}

@Composable
private fun NormalLyricsLayout(
    track: TrackUi,
    lyricsLoad: LoadState<LyricsUi>,
    lines: List<LyricLineUi>,
    positionMs: Long,
    durationMs: Long,
    fraction: Float,
    isPlaying: Boolean,
    currentLineIndex: Int,
    listState: LazyListState,
    prefs: com.asmusic.expressive.ui.port.UiPreferences,
    onClose: () -> Unit,
    onSetImmersive: (Boolean) -> Unit,
    onOpenQueue: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekMs: (Long) -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().expressiveSafeDrawingPadding()) {
            LyricsTopBar(
                track = track,
                immersive = false,
                onClose = onClose,
                onSetImmersive = onSetImmersive,
                onOpenQueue = onOpenQueue,
                modifier = Modifier.fillMaxWidth(),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LyricsBody(
                    lyricsLoad = lyricsLoad,
                    lines = lines,
                    positionMs = positionMs,
                    currentLineIndex = currentLineIndex,
                    listState = listState,
                    prefs = prefs,
                    onSeekMs = onSeekMs,
                    onRetry = onRetry,
                )
            }
            LyricsTransportControls(
                trackKey = track.key,
                positionMs = positionMs,
                durationMs = durationMs,
                fraction = fraction,
                isPlaying = isPlaying,
                monochrome = false,
                onSeek = onSeek,
                onPrevious = onPrevious,
                onTogglePlay = onTogglePlay,
                onNext = onNext,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 10.dp),
            )
        }
    }
}

@Composable
private fun ImmersiveLyricsLayout(
    track: TrackUi,
    lyricsLoad: LoadState<LyricsUi>,
    lines: List<LyricLineUi>,
    positionMs: Long,
    playing: Boolean,
    durationMs: Long,
    fraction: Float,
    showTranslation: Boolean,
    lyricFont: Float,
    reduceMotion: Boolean,
    onClose: () -> Unit,
    onSetImmersive: (Boolean) -> Unit,
    onOpenQueue: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekMs: (Long) -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit,
    topInset: androidx.compose.ui.unit.Dp,
    bottomInset: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (lines.isNotEmpty() && lyricsLoad is LoadState.Success) {
            val renderedLines =
                if (showTranslation) {
                    lines
                } else {
                    lines.map { it.copy(translation = null) }
                }
            AmllImmersiveLyrics(
                trackKey = track.key,
                coverUrl = track.coverUrl,
                lines = renderedLines,
                positionMs = positionMs,
                playing = playing,
                fontSizeSp = (lyricFont * 1.45f).coerceIn(24f, 56f),
                maskProfanity = false,
                resumeDelaySec = 1.5f,
                reduceMotion = reduceMotion,
                onSeek = onSeekMs,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            ImmersiveLyricsFallback(
                lyricsLoad = lyricsLoad,
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize(),
            )
        }
        LyricsTopBar(
            track = track,
            immersive = true,
            onClose = onClose,
            onSetImmersive = onSetImmersive,
            onOpenQueue = onOpenQueue,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.86f),
                            0.58f to Color.Black.copy(alpha = 0.56f),
                            1f to Color.Transparent,
                        ),
                    ).padding(top = topInset),
        )
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.34f to Color.Black.copy(alpha = 0.66f),
                            1f to Color.Black.copy(alpha = 0.94f),
                        ),
                    ).padding(bottom = bottomInset)
                    .padding(top = 26.dp, bottom = 8.dp),
        ) {
            LyricsTransportControls(
                trackKey = track.key,
                positionMs = positionMs,
                durationMs = durationMs,
                fraction = fraction,
                isPlaying = playing,
                monochrome = true,
                onSeek = onSeek,
                onPrevious = onPrevious,
                onTogglePlay = onTogglePlay,
                onNext = onNext,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp),
            )
        }
    }
}

@Composable
private fun ImmersiveLyricsFallback(
    lyricsLoad: LoadState<LyricsUi>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        when (lyricsLoad) {
            LoadState.Loading -> {
                Text(
                    "正在加载歌词",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                )
            }

            is LoadState.Failure -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 32.dp),
                ) {
                    Text(
                        "歌词加载失败：${lyricsLoad.message}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        "重试",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.clickable(onClick = onRetry).padding(8.dp),
                    )
                }
            }

            is LoadState.Success -> {
                Text(
                    "暂无歌词",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.82f),
                )
            }
        }
    }
}

@Composable
private fun LyricsTopBar(
    track: TrackUi,
    immersive: Boolean,
    onClose: () -> Unit,
    onSetImmersive: (Boolean) -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val foreground = if (immersive) Color.White else MaterialTheme.colorScheme.onSurface
    val secondary = if (immersive) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExpressiveIconButton(onClick = onClose) {
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = "退出歌词页面",
                tint = foreground,
            )
        }
        Column(Modifier.weight(1f)) {
            Text("歌词", style = MaterialTheme.typography.titleMedium, color = foreground)
            Text(
                track.title,
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LyricsModeSwitch(
            immersive = immersive,
            onSetImmersive = onSetImmersive,
        )
        ExpressiveIconButton(onClick = onOpenQueue) {
            Icon(
                Icons.Rounded.QueueMusic,
                contentDescription = "播放队列",
                tint = foreground,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsModeSwitch(
    immersive: Boolean,
    onSetImmersive: (Boolean) -> Unit,
) {
    val colors =
        if (immersive) {
            SegmentedButtonDefaults.colors(
                activeContainerColor = Color.White,
                activeContentColor = Color.Black,
                inactiveContainerColor = Color.White.copy(alpha = 0.08f),
                inactiveContentColor = Color.White,
                activeBorderColor = Color.White,
                inactiveBorderColor = Color.White.copy(alpha = 0.38f),
            )
        } else {
            SegmentedButtonDefaults.colors(
                activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                inactiveContainerColor = Color.Transparent,
                inactiveContentColor = MaterialTheme.colorScheme.onSurface,
                activeBorderColor = MaterialTheme.colorScheme.primaryContainer,
                inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    SingleChoiceSegmentedButtonRow {
        SegmentedButton(
            selected = !immersive,
            onClick = { onSetImmersive(false) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            colors = colors,
            icon = {},
            label = { Text("普通", style = MaterialTheme.typography.labelMedium, maxLines = 1) },
        )
        SegmentedButton(
            selected = immersive,
            onClick = { onSetImmersive(true) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            colors = colors,
            icon = {},
            label = { Text("沉浸", style = MaterialTheme.typography.labelMedium, maxLines = 1) },
        )
    }
}

@Composable
private fun LyricsBody(
    lyricsLoad: LoadState<LyricsUi>,
    lines: List<LyricLineUi>,
    positionMs: Long,
    currentLineIndex: Int,
    listState: LazyListState,
    prefs: com.asmusic.expressive.ui.port.UiPreferences,
    onSeekMs: (Long) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (lyricsLoad) {
            LoadState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingBlock("正在加载歌词") }
            }

            is LoadState.Failure -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ErrorBlock(message = lyricsLoad.message, onRetry = onRetry)
                }
            }

            is LoadState.Success -> {
                if (lines.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyBlock(
                            title = "暂无歌词",
                            body = lyricsLoad.value.message ?: "这首歌暂时没有可显示的歌词。",
                        )
                    }
                } else {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val verticalPadding = maxHeight * 0.32f
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = verticalPadding, bottom = verticalPadding),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            itemsIndexed(lines, key = { index, line -> "$index-${line.timeMs}" }) { index, line ->
                                val active = index == currentLineIndex
                                val karaoke = active && prefs.wordByWord && LyricsIndex.hasUsableWords(line)
                                val lineText: AnnotatedString =
                                    if (karaoke) {
                                        val reached = LyricsIndex.activeWordIndex(line, positionMs)
                                        val accent = MaterialTheme.colorScheme.primary
                                        buildAnnotatedString {
                                            var cursor = 0
                                            line.words.forEachIndexed { wordIndex, word ->
                                                append(word.text)
                                                if (wordIndex <= reached) {
                                                    addStyle(SpanStyle(color = accent), cursor, cursor + word.text.length)
                                                }
                                                cursor += word.text.length
                                            }
                                        }
                                    } else {
                                        AnnotatedString(line.text.ifBlank { "···" })
                                    }
                                val fontSize =
                                    if (active) {
                                        prefs.lyricFont.coerceIn(14f, 40f).sp
                                    } else {
                                        (prefs.lyricFont - 4f).coerceIn(13f, 34f).sp
                                    }
                                Column(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { onSeekMs(line.timeMs) }
                                            .padding(horizontal = 24.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = lineText,
                                        fontSize = fontSize,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        color =
                                            when {
                                                active && karaoke -> {
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
                                                }

                                                active -> {
                                                    MaterialTheme.colorScheme.primary
                                                }

                                                else -> {
                                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                                }
                                            },
                                        textAlign = TextAlign.Center,
                                        lineHeight = (fontSize.value * 1.35f).sp,
                                    )
                                    if (prefs.showTranslation && !line.translation.isNullOrBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = line.translation,
                                            fontSize =
                                                if (active) {
                                                    (prefs.lyricFont * 0.66f).coerceIn(12f, 26f).sp
                                                } else {
                                                    (prefs.lyricFont * 0.58f).coerceIn(11f, 22f).sp
                                                },
                                            color =
                                                if (active) {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                },
                                            textAlign = TextAlign.Center,
                                            lineHeight = (prefs.lyricFont * 0.9f).sp,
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
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LyricsTransportControls(
    trackKey: String,
    positionMs: Long,
    durationMs: Long,
    fraction: Float,
    isPlaying: Boolean,
    monochrome: Boolean,
    onSeek: (Float) -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalReduceMotion.current
    val (previousSkipShape, nextSkipShape) = rememberMorphingSkipPair(trackKey, reduceMotion)
    val timeColor = if (monochrome) Color.White.copy(alpha = 0.76f) else MaterialTheme.colorScheme.onSurfaceVariant
    val progressColor = if (monochrome) Color.White else MaterialTheme.colorScheme.primary
    val trackColor = if (monochrome) Color.White.copy(alpha = 0.26f) else MaterialTheme.colorScheme.surfaceContainerHighest
    val buttonContainer =
        if (monochrome) {
            Color.White.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    val buttonContent = if (monochrome) Color.White else MaterialTheme.colorScheme.onSurface
    val playContainer = if (monochrome) Color.White else MaterialTheme.colorScheme.primary
    val playContent = if (monochrome) Color.Black else MaterialTheme.colorScheme.onPrimary
    Column(modifier = modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(positionMs), style = MaterialTheme.typography.labelMedium, color = timeColor)
            Text(formatTime(durationMs), style = MaterialTheme.typography.labelMedium, color = timeColor)
        }
        ExpressiveSeekBar(
            fraction = fraction,
            isPlaying = isPlaying,
            enabled = durationMs > 0L,
            onSeek = onSeek,
            progressColor = progressColor,
            trackColor = trackColor,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShapedIconButton(
                icon = Icons.Rounded.SkipPrevious,
                contentDescription = "上一首",
                onClick = onPrevious,
                modifier = Modifier.size(52.dp),
                shape = previousSkipShape,
                containerColor = buttonContainer,
                contentColor = buttonContent,
                iconSize = 28.dp,
            )
            ExpressivePlayButton(
                isPlaying = isPlaying,
                onClick = onTogglePlay,
                size = 64.dp,
                containerColor = playContainer,
                contentColor = playContent,
            )
            ShapedIconButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = "下一首",
                onClick = onNext,
                modifier = Modifier.size(52.dp),
                shape = nextSkipShape,
                containerColor = buttonContainer,
                contentColor = buttonContent,
                iconSize = 28.dp,
            )
        }
    }
}
