@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NextPlan
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.components.ExpressivePlayButton
import com.asmusic.expressive.ui.components.MiniLyricTicker
import com.asmusic.expressive.ui.components.PlaylistCreationDialog
import com.asmusic.expressive.ui.components.ScrubTimeBubble
import com.asmusic.expressive.ui.components.ShapedIconButton
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.components.SongCover
import com.asmusic.expressive.ui.components.TextInputDialog
import com.asmusic.expressive.ui.design.ExpressiveSafeDrawingInsets
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.ExpressiveTheme
import com.asmusic.expressive.ui.design.LocalAppEntryEpoch
import com.asmusic.expressive.ui.design.LocalArtwork
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.LocalExpressiveSafeDrawingInsets
import com.asmusic.expressive.ui.design.LocalPlaylistCoverShapeIds
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.design.LyricsIndex
import com.asmusic.expressive.ui.design.PlaybackShapeGlyph
import com.asmusic.expressive.ui.design.PlayerSheetState
import com.asmusic.expressive.ui.design.PlaylistCoverShapeOption
import com.asmusic.expressive.ui.design.coverDerivedColorScheme
import com.asmusic.expressive.ui.design.expressiveSafeDrawingPadding
import com.asmusic.expressive.ui.design.rememberExpressiveScheme
import com.asmusic.expressive.ui.design.rememberMorphingSkipPair
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.CoverColorModeUi
import com.asmusic.expressive.ui.port.LyricsUi
import com.asmusic.expressive.ui.port.MotionModeUi
import com.asmusic.expressive.ui.port.MusicPorts
import com.asmusic.expressive.ui.registry.ExpressiveRegistries
import com.asmusic.expressive.ui.registry.LocalExpressiveRegistries
import com.asmusic.expressive.ui.registry.LocalTrackActionLauncher
import com.asmusic.expressive.ui.registry.TrackActionContext
import com.asmusic.expressive.ui.screens.DiscoverScreen
import com.asmusic.expressive.ui.screens.DownloadQualitySheet
import com.asmusic.expressive.ui.screens.HeartModePageOverlay
import com.asmusic.expressive.ui.screens.HeartModePreviewOverlay
import com.asmusic.expressive.ui.screens.HeartPendantOverlay
import com.asmusic.expressive.ui.screens.HomeScreen
import com.asmusic.expressive.ui.screens.LibraryScreen
import com.asmusic.expressive.ui.screens.LoadState
import com.asmusic.expressive.ui.screens.PlayerScreen
import com.asmusic.expressive.ui.screens.PlaylistCoverShapeSheet
import com.asmusic.expressive.ui.screens.ProfileScreen
import com.asmusic.expressive.ui.screens.TrackActionSheet
import com.asmusic.expressive.ui.screens.TrackPlaylistPickerSheet
import com.asmusic.expressive.ui.screens.rememberLoad
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * Entry point of the Expressive front end. It only knows the [MusicPorts] contract and never imports
 * the legacy runtime, theme, backdrop or navigation code.
 */
@Composable
fun ExpressiveApp(
    ports: MusicPorts,
    systemMotionReduced: Boolean = false,
    initialTab: AppTab = AppTab.Home,
    onDarkThemeChange: (Boolean) -> Unit = {},
    safeDrawingInsets: ExpressiveSafeDrawingInsets? = null,
    registries: ExpressiveRegistries? = null,
    appEntryEpoch: Int = 0,
) {
    val scope = rememberCoroutineScope()
    val controller = remember(ports) { AppController(ports, scope) }
    val resolvedRegistries = remember(registries, controller) { registries ?: buildExpressiveRegistries(controller) }
    val state by controller.state.collectAsState()
    LaunchedEffect(ports) {
        ports.messages.collect { controller.showMessage(it) }
    }
    val reduceMotion =
        systemMotionReduced ||
            state.player.motionReduced ||
            state.preferences.motionMode == MotionModeUi.Reduced
    val (baseScheme, darkTheme) =
        rememberExpressiveScheme(state.preferences.themeMode, state.preferences.dynamicColor)
    val coverColorMode = state.preferences.coverColorMode
    val coverUrl = state.player.current?.coverUrl
    var coverPalette by remember { mutableStateOf<List<Int>>(emptyList()) }
    LaunchedEffect(coverUrl, coverColorMode) {
        coverPalette =
            if (coverColorMode == CoverColorModeUi.Global && !coverUrl.isNullOrBlank()) {
                runCatching { ports.artwork.palette(coverUrl) }.getOrNull().orEmpty()
            } else {
                emptyList()
            }
    }
    val globalCoverScheme =
        remember(baseScheme, coverPalette, coverColorMode) {
            if (coverColorMode == CoverColorModeUi.Global && coverPalette.isNotEmpty()) {
                coverDerivedColorScheme(baseScheme, coverPalette)
            } else {
                null
            }
        }

    LaunchedEffect(darkTheme) { onDarkThemeChange(darkTheme) }

    LaunchedEffect(Unit) {
        if (initialTab != AppTab.Home) controller.selectTab(initialTab)
    }

    // 稳定入口：歌曲行只触发上下文，由组合根统一打开动作弹层。
    val trackActionLauncher = remember(controller) { { context: TrackActionContext -> controller.openTrackActions(context) } }

    ExpressiveTheme(
        preferences = state.preferences,
        systemMotionReduced = systemMotionReduced || state.player.motionReduced,
        colorSchemeOverride = globalCoverScheme,
    ) {
        CompositionLocalProvider(
            LocalPlaylistCoverShapeIds provides state.preferences.playlistCoverShapes,
            LocalArtwork provides ports.artwork,
            LocalReduceMotion provides reduceMotion,
            LocalAppEntryEpoch provides appEntryEpoch,
            LocalExpressiveSafeDrawingInsets provides safeDrawingInsets,
            LocalExpressiveRegistries provides resolvedRegistries,
            LocalTrackActionLauncher provides trackActionLauncher,
        ) {
            AppShell(controller = controller, state = state, reduceMotion = reduceMotion)
        }
    }
}

@Composable
private fun AppShell(
    controller: AppController,
    state: AppUiState,
    reduceMotion: Boolean,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val message = state.message
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            controller.consumeMessage()
        }
    }
    val activeRoute = state.backStack.lastOrNull()
    // 瞬时提示的清理在 AppController 的导航方法里完成（切换页面会清空上一屏的提示），
    // 这里只负责把当前提示展示为 Snackbar。
    val sheetScope = rememberCoroutineScope()
    val sheet = remember(sheetScope) { PlayerSheetState(sheetScope) }
    var miniBarBounds by remember { mutableStateOf<Rect?>(null) }
    var heartPageVisible by remember { mutableStateOf(false) }
    var heartPageClosing by remember { mutableStateOf(false) }
    var heartPageLaunchPreview by remember { mutableFloatStateOf(0f) }
    var heartPageLaunchVelocity by remember { mutableFloatStateOf(0f) }

    fun openHeartPage(
        velocityDp: Float,
        previewProgress: Float,
    ) {
        heartPageClosing = false
        heartPageLaunchVelocity = velocityDp
        heartPageLaunchPreview = previewProgress
        heartPageVisible = true
    }

    fun requestCloseHeartPage() {
        if (heartPageVisible) heartPageClosing = true
    }

    fun finishCloseHeartPage() {
        heartPageVisible = false
        heartPageClosing = false
        heartPageLaunchPreview = 0f
        heartPageLaunchVelocity = 0f
    }

    LaunchedEffect(state.tab, activeRoute) {
        if (heartPageVisible) requestCloseHeartPage()
    }
    val topLevelOverlayVisible = activeRoute == null && !state.playerExpanded && !sheet.overlayActive

    // One progress drives open and close for every entry point (dock swipe, page swipe, arrow, back).
    LaunchedEffect(state.playerExpanded) {
        if (state.playerExpanded) {
            sheet.settle(1f, reduceMotion)
        } else if (sheet.overlayActive || sheet.progress > 0f) {
            sheet.settle(0f, reduceMotion)
        }
    }
    LaunchedEffect(state.player.current == null) {
        if (state.player.current == null) sheet.snap(0f)
    }

    var backProgress by remember { mutableFloatStateOf(0f) }
    // 文本输入弹窗绘制在应用窗口内，打开时先由弹窗自己拦截返回键关闭，避免误触发页面回退。
    PredictiveBackHandler(enabled = !state.playerExpanded && state.textInputDialog == null) { progressFlow ->
        try {
            progressFlow.collect { event ->
                backProgress = event.progress.coerceIn(0f, 1f)
            }
            // An interrupted drag can leave the shared overlay active while the player is not
            // expanded; back must first clear the transient sheet instead of leaving/popping.
            if (heartPageVisible && !state.playerExpanded) {
                requestCloseHeartPage()
            } else if (sheet.overlayActive && !state.playerExpanded) {
                sheet.settle(0f, reduceMotion)
            } else if (state.backStack.isNotEmpty()) {
                controller.back()
            } else {
                controller.ports.player.sendAppToBack()
            }
        } finally {
            backProgress = 0f
        }
    }

    Surface(
        modifier =
            Modifier.fillMaxSize().graphicsLayer {
                val progress = if (reduceMotion) 0f else backProgress
                scaleX = 1f - 0.04f * progress
                scaleY = 1f - 0.04f * progress
                alpha = 1f - 0.06f * progress
            },
        color = MaterialTheme.colorScheme.background,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 600.dp
            val panelWidth =
                if (maxWidth >= 840.dp) {
                    420.dp
                } else {
                    (maxWidth * 0.42f).coerceAtLeast(280.dp)
                }
            // Floating bottom stack is taller than the old docked bar: keep transient messages
            // above both the mini dock and the inset navigation bar so they never cover controls.
            val floatingNavInset = if (activeRoute == null) 92.dp else 0.dp
            val miniDockInset = if (state.player.current != null) 88.dp else 0.dp
            val baseSnackbarPadding =
                if (state.playerExpanded) {
                    20.dp
                } else if (!wide) {
                    (floatingNavInset + miniDockInset + 12.dp).coerceAtLeast(16.dp)
                } else {
                    96.dp
                }

            if (wide) {
                // Medium/expanded windows keep the list visible and dock the player as a side panel.
                Box(Modifier.fillMaxSize().expressiveSafeDrawingPadding()) {
                    Row(Modifier.fillMaxSize()) {
                        AppNavigationRail(
                            selectedTab = state.tab,
                            onSelect = controller::selectTab,
                        )
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                AppContent(
                                    controller = controller,
                                    state = state,
                                    activeRoute = activeRoute,
                                    reduceMotion = reduceMotion,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (heartPageVisible) {
                                    HeartModePageOverlay(
                                        controller = controller,
                                        state = state,
                                        onClose = ::requestCloseHeartPage,
                                        onCloseFinished = ::finishCloseHeartPage,
                                        closing = heartPageClosing,
                                        modifier = Modifier.fillMaxSize(),
                                        startPreviewProgress = heartPageLaunchPreview,
                                        initialVelocityDp = heartPageLaunchVelocity,
                                    )
                                } else if (topLevelOverlayVisible) {
                                    HeartPendantOverlay(
                                        onPullOpen = ::openHeartPage,
                                        modifier = Modifier.fillMaxSize(),
                                        previewContent = { peekFraction ->
                                            HeartModePreviewOverlay(
                                                peekFraction = peekFraction,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        },
                                    )
                                }
                            }
                            if (state.player.current != null && !state.playerExpanded) {
                                MiniPlayerBar(
                                    controller = controller,
                                    state = state,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                        AnimatedVisibility(
                            visible = state.playerExpanded,
                            enter =
                                if (reduceMotion) {
                                    fadeIn(tween(0))
                                } else {
                                    slideInVertically(tween(320)) { it } + fadeIn(tween(220))
                                },
                            exit =
                                if (reduceMotion) {
                                    fadeOut(tween(0))
                                } else {
                                    slideOutVertically(tween(260)) { it } + fadeOut(tween(180))
                                },
                        ) {
                            Surface(
                                modifier = Modifier.width(panelWidth).fillMaxHeight(),
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 2.dp,
                                shadowElevation = 3.dp,
                            ) {
                                PlayerScreen(controller = controller, state = state, dockSidePanel = true)
                            }
                        }
                    }
                }
            } else {
                val sheetUpTravelPx = with(LocalDensity.current) { (maxHeight * 0.5f).toPx() }
                val baseSemanticsModifier =
                    if (sheet.overlayActive) Modifier.clearAndSetSemantics {} else Modifier
                // The app, dock and navigation bar stay composed underneath the player sheet so the
                // dock can grow continuously into the full-screen player and collapse back into place.
                // Phone layout: page content fills the whole window and scrolls behind the floating
                // dock/navigation surfaces (no opaque backing strip); the bars are drawn on top in
                // a bottom-aligned overlay column.
                Box(Modifier.fillMaxSize().expressiveSafeDrawingPadding().then(baseSemanticsModifier)) {
                    val bottomOverlayInset =
                        (if (state.player.current != null) 88.dp else 0.dp) +
                            (if (activeRoute == null) 92.dp else 0.dp)
                    AppContent(
                        controller = controller,
                        state = state,
                        activeRoute = activeRoute,
                        reduceMotion = reduceMotion,
                        bottomOverlayInset = bottomOverlayInset,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        if (state.player.current != null) {
                            MiniPlayerBar(
                                controller = controller,
                                state = state,
                                sheet = sheet,
                                sheetTravelPx = sheetUpTravelPx,
                                onBarBounds = { miniBarBounds = it },
                                // Same 16dp side margins and 80dp height as the floating navigation
                                // bar so the dock and tab bar read as one aligned bottom stack.
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                            )
                        }
                        if (activeRoute == null) {
                            AppNavigationBar(selectedTab = state.tab, onSelect = controller::selectTab)
                        }
                    }
                    if (heartPageVisible) {
                        HeartModePageOverlay(
                            controller = controller,
                            state = state,
                            bottomInset = bottomOverlayInset,
                            onClose = ::requestCloseHeartPage,
                            onCloseFinished = ::finishCloseHeartPage,
                            closing = heartPageClosing,
                            modifier = Modifier.fillMaxSize(),
                            startPreviewProgress = heartPageLaunchPreview,
                            initialVelocityDp = heartPageLaunchVelocity,
                        )
                    } else if (topLevelOverlayVisible) {
                        HeartPendantOverlay(
                            onPullOpen = ::openHeartPage,
                            modifier = Modifier.fillMaxSize(),
                            previewBottomInset = bottomOverlayInset,
                            previewContent = { peekFraction ->
                                HeartModePreviewOverlay(
                                    peekFraction = peekFraction,
                                    bottomInset = bottomOverlayInset,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            },
                        )
                    }
                }
                if (sheet.overlayActive && state.player.current != null) {
                    PlayerSheetOverlay(
                        controller = controller,
                        state = state,
                        sheet = sheet,
                        miniBarBounds = miniBarBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = baseSnackbarPadding),
            )
            val downloadDialog = state.downloadDialog
            if (downloadDialog != null) {
                DownloadQualitySheet(
                    dialog = downloadDialog,
                    preferredLevel = state.preferences.wifiQuality,
                    onConfirm = { option -> controller.confirmDownload(option.level, option.label) },
                    onDismiss = controller::dismissDownloadDialog,
                )
            }
            val confirmDialog = state.confirmDialog
            if (confirmDialog != null) {
                AlertDialog(
                    onDismissRequest = controller::dismissConfirmDialog,
                    title = { Text(confirmDialog.title) },
                    text = { Text(confirmDialog.message) },
                    confirmButton = {
                        TextButton(
                            onClick = controller::confirmConfirmDialog,
                            colors =
                                ButtonDefaults.textButtonColors(
                                    contentColor =
                                        if (confirmDialog.destructive) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                ),
                        ) {
                            Text(confirmDialog.confirmLabel)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = controller::dismissConfirmDialog) { Text(confirmDialog.dismissLabel) }
                    },
                )
            }
            val playlistCreation = state.playlistCreation
            if (playlistCreation != null) {
                PlaylistCreationDialog(
                    dialog = playlistCreation,
                    registry = LocalExpressiveRegistries.current.playlistCreation,
                    onDismiss = controller::dismissPlaylistCreation,
                )
            }
            val textInputDialog = state.textInputDialog
            if (textInputDialog != null) {
                TextInputDialog(
                    dialog = textInputDialog,
                    onDismiss = controller::dismissTextInput,
                    onSubmit = controller::submitTextInput,
                )
            }
            val trackActionSheet = state.trackActionSheet
            if (trackActionSheet != null) {
                TrackActionSheet(
                    sheet = trackActionSheet,
                    registry = LocalExpressiveRegistries.current.trackActions,
                    onDismiss = controller::dismissTrackActions,
                )
            }
            val trackPlaylistPicker = state.trackPlaylistPicker
            if (trackPlaylistPicker != null) {
                TrackPlaylistPickerSheet(
                    picker = trackPlaylistPicker,
                    controller = controller,
                    onDismiss = controller::dismissTrackPlaylistPicker,
                )
            }
            val playlistCoverShapeTarget = state.playlistCoverShapeTarget
            if (playlistCoverShapeTarget != null) {
                PlaylistCoverShapeSheet(
                    targetTitle = playlistCoverShapeTarget.title,
                    currentId =
                        PlaylistCoverShapeOption
                            .fromId(state.preferences.playlistCoverShapes[playlistCoverShapeTarget.stableKey])
                            .id,
                    autoPolygon = ExpressiveShapes.playlistCover(playlistCoverShapeTarget.stableKey),
                    onSelect = { option ->
                        controller.setPlaylistCoverShape(playlistCoverShapeTarget.stableKey, option)
                        controller.dismissPlaylistCoverShape()
                    },
                    onDismiss = controller::dismissPlaylistCoverShape,
                )
            }
        }
    }
}

@Composable
private fun AppContent(
    controller: AppController,
    state: AppUiState,
    activeRoute: AppRoute?,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    bottomOverlayInset: Dp = 0.dp,
) {
    CompositionLocalProvider(LocalBottomOverlayInset provides bottomOverlayInset) {
        Crossfade(
            targetState = activeRoute ?: state.tab,
            animationSpec = tween(durationMillis = if (reduceMotion) 0 else 220),
            label = "app-content",
            modifier = modifier,
        ) { target ->
            when (target) {
                AppTab.Home -> {
                    HomeScreen(controller, state)
                }

                AppTab.Discover -> {
                    DiscoverScreen(controller, state)
                }

                AppTab.Library -> {
                    LibraryScreen(controller, state)
                }

                AppTab.Profile -> {
                    ProfileScreen(controller, state)
                }

                is AppRoute -> {
                    // 所有二级路由由 DestinationRegistry 注册的页面构建器渲染，这里不再维护中央 when 分支。
                    val handled = LocalExpressiveRegistries.current.destinations.Render(target, controller, state)
                    if (!handled) HomeScreen(controller, state)
                }

                else -> {
                    HomeScreen(controller, state)
                }
            }
        }
    }
}

@Composable
private fun AppNavigationBar(
    selectedTab: AppTab,
    onSelect: (AppTab) -> Unit,
) {
    // Floating dock sibling: inset from the edges, shadowless tonal surface, restrained top
    // shoulders and the large rounded base matching the system shape scale (12dp / 28dp).
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
        shape = ExpressiveShapes.floatingNavigationBarShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        NavigationBar(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets(0, 0, 0, 0),
        ) {
            AppTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(tab) },
                    icon = {
                        Icon(
                            imageVector = tabIcon(tab, selected),
                            contentDescription = null,
                        )
                    },
                    label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                )
            }
        }
    }
}

@Composable
private fun AppNavigationRail(
    selectedTab: AppTab,
    onSelect: (AppTab) -> Unit,
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        header = { Spacer(Modifier.height(12.dp)) },
    ) {
        AppTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            NavigationRailItem(
                selected = selected,
                onClick = { onSelect(tab) },
                icon = {
                    Icon(
                        imageVector = tabIcon(tab, selected),
                        contentDescription = tab.label,
                    )
                },
                label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
            )
        }
    }
}

private fun tabIcon(
    tab: AppTab,
    selected: Boolean,
): ImageVector =
    when (tab) {
        AppTab.Home -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
        AppTab.Discover -> if (selected) Icons.Rounded.Explore else Icons.Outlined.Explore
        AppTab.Library -> if (selected) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic
        AppTab.Profile -> if (selected) Icons.Rounded.Person else Icons.Outlined.Person
    }

@Composable
private fun MiniPlayerBar(
    controller: AppController,
    state: AppUiState,
    sheet: PlayerSheetState? = null,
    sheetTravelPx: Float = 0f,
    onBarBounds: ((Rect) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val track = state.player.current ?: return
    val prefs = state.preferences
    val reduceMotion = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val openThresholdPx = with(density) { 60.dp.toPx() }
    var upwardDrag by remember { mutableFloatStateOf(0f) }
    val settleLift = remember { Animatable(0f) }
    val wideDragUpModifier =
        Modifier
            .graphicsLayer {
                val lift = if (reduceMotion) 0f else upwardDrag + settleLift.value
                translationY = -lift * 0.42f
                val growth = 1f + (lift / (openThresholdPx * 4f)).coerceIn(0f, 0.03f)
                scaleX = growth
                scaleY = growth
            }.pointerInput(openThresholdPx, reduceMotion) {
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        val next = (upwardDrag - dragAmount).coerceAtLeast(0f)
                        if (next > 0f) {
                            change.consume()
                            upwardDrag = next
                        }
                    },
                    onDragEnd = {
                        if (upwardDrag > openThresholdPx) {
                            upwardDrag = 0f
                            controller.openPlayer()
                        } else {
                            scope.launch {
                                settleLift.snapTo(upwardDrag)
                                upwardDrag = 0f
                                if (reduceMotion) {
                                    settleLift.snapTo(0f)
                                } else {
                                    settleLift.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 520f))
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            settleLift.snapTo(upwardDrag)
                            upwardDrag = 0f
                            if (reduceMotion) {
                                settleLift.snapTo(0f)
                            } else {
                                settleLift.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 520f))
                            }
                        }
                    },
                )
            }
    val sharedSheetDragModifier =
        if (sheet != null) {
            Modifier.graphicsLayer {
                val p = sheet.progress.coerceIn(0f, 1f)
                alpha = (1f - p / 0.16f).coerceIn(0f, 1f)
            }
        } else {
            wideDragUpModifier
        }
    val duration = state.progress.durationMs.takeIf { it > 0L } ?: track.durationMs
    val trackCoverShape = ExpressiveShapes.trackCover(track.key).toExpressiveShape()
    val (previousSkipShape, nextSkipShape) = rememberMorphingSkipPair(track.key, reduceMotion)
    val barShape = ExpressiveShapes.playerBarShape
    val artist = track.artist.ifBlank { "未知歌手" }
    val showMiniLyrics = prefs.showMiniLyrics
    val lyricsLoad =
        rememberLoad("mini-player-lyrics", track.key, showMiniLyrics) {
            if (showMiniLyrics) controller.ports.lyrics.lyrics(track) else LyricsUi(track.key)
        }
    val lines = (lyricsLoad as? LoadState.Success)?.value?.lines.orEmpty()
    val lyricIndex = if (showMiniLyrics) LyricsIndex.currentLine(lines, state.progress.positionMs) else -1
    val currentLine = lines.getOrNull(lyricIndex)
    val fallbackLyric =
        when (lyricsLoad) {
            LoadState.Loading -> "歌词加载中…"
            is LoadState.Failure -> "暂无歌词"
            is LoadState.Success -> "暂无歌词"
        }
    // Shadowless dock in a deeper theme role instead of pure black: light themes use primary
    // (tone 40), dark themes use primaryContainer (tone 30), each paired with its on-* role.
    val darkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val barColor =
        if (darkTheme) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.primary
    val onBar =
        if (darkTheme) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onPrimary
    val playContainer =
        if (darkTheme) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary
    val playContent =
        if (darkTheme) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
    val playedColor = lerp(barColor, onBar, 0.24f)
    val boundsModifier =
        if (onBarBounds != null) {
            Modifier.onGloballyPositioned { onBarBounds(it.boundsInRoot()) }
        } else {
            Modifier
        }
    val liveFraction =
        if (duration > 0L) {
            state.progress.positionMs
                .coerceIn(0L, duration)
                .toFloat() / duration
        } else {
            0f
        }
    // Do not key these by track: the long-lived pointerInput(Unit) gesture coroutine below captures
    // the state objects, so re-keying them on track change would leave it writing stale state.
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var bubbleShape by remember { mutableStateOf(ExpressiveShapes.randomBubbleShape()) }
    LaunchedEffect(track.key) {
        scrubbing = false
        scrubFraction = 0f
        bubbleShape = ExpressiveShapes.randomBubbleShape(exclude = bubbleShape)
    }
    var barWidthPx by remember { mutableIntStateOf(1) }
    val shownFraction = (if (scrubbing) scrubFraction else liveFraction).coerceIn(0f, 1f)
    val fillFraction by
        animateFloatAsState(
            targetValue = shownFraction,
            animationSpec =
                if (scrubbing || reduceMotion) {
                    tween(0)
                } else {
                    spring(dampingRatio = 1f, stiffness = 120f)
                },
            label = "mini-progress-fill",
        )
    val layerThreeAlpha by
        animateFloatAsState(
            targetValue = if (scrubbing) 0f else 1f,
            animationSpec = tween(if (reduceMotion) 0 else 110),
            label = "mini-layer3-alpha",
        )
    val latestFraction = rememberUpdatedState(liveFraction)
    val latestDuration = rememberUpdatedState(duration)
    val latestSheet = rememberUpdatedState(sheet)
    val latestTravel = rememberUpdatedState(sheetTravelPx)
    val latestReduceMotion = rememberUpdatedState(reduceMotion)
    val latestOnSeek = rememberUpdatedState<(Float) -> Unit> { controller.seekToFraction(it) }
    val latestOpenPlayer = rememberUpdatedState<() -> Unit> { controller.openPlayer() }
    val haptic = LocalHapticFeedback.current
    val barDensity = LocalDensity.current
    val bubbleSize = 112.dp
    val bubbleGap = 10.dp
    val barGestureModifier =
        Modifier
            .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dragChange: PointerInputChange? = null
                    var releasedEarly = false
                    var releasedConsumed = false
                    var abandoned = false
                    var movedBeyondTapSlop = false
                    var lastX = down.position.x
                    // The timeout only guards the pre-drag detection loop. Once a vertical drag
                    // starts we leave the timeout scope before tracking it, otherwise any slow
                    // swipe longer than longPressTimeout gets cancelled mid-drag and leaves the
                    // shared sheet stuck at a half-open progress forever.
                    val timedOut =
                        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    abandoned = true
                                    break
                                }
                                lastX = change.position.x
                                if (!change.pressed) {
                                    releasedEarly = true
                                    releasedConsumed = change.isConsumed
                                    break
                                }
                                val dx = change.position.x - down.position.x
                                val dy = change.position.y - down.position.y
                                if (abs(dx) > viewConfiguration.touchSlop || abs(dy) > viewConfiguration.touchSlop) {
                                    movedBeyondTapSlop = true
                                }
                                if (dy < 0f && -dy > viewConfiguration.touchSlop && -dy > abs(dx)) {
                                    dragChange = change
                                    break
                                }
                                // Real thumbs roll while holding; do not cancel the long press on
                                // sideways or downward movement. If the finger is released before the
                                // timeout after moving, treat it as neither a tap nor a scrub.
                            }
                            true
                        } == null
                    val startChange = dragChange
                    if (!timedOut && startChange != null) {
                        val activeSheet = latestSheet.value
                        if (activeSheet != null) {
                            startChange.consume()
                            activeSheet.beginDrag()
                            val travel = latestTravel.value.coerceAtLeast(1f)
                            val initialLift = (down.position.y - startChange.position.y).coerceAtLeast(0f)
                            if (initialLift > 0f) activeSheet.dragTo(initialLift / travel)
                            var lastY = startChange.position.y
                            while (true) {
                                val dragEvent = awaitPointerEvent()
                                val change = dragEvent.changes.firstOrNull { it.id == down.id } ?: break
                                val deltaY = change.position.y - lastY
                                lastY = change.position.y
                                val next = (activeSheet.progress - deltaY / travel).coerceIn(0f, 1f)
                                if (next != activeSheet.progress) {
                                    change.consume()
                                    activeSheet.dragTo(next)
                                }
                                if (!change.pressed) break
                            }
                            if (activeSheet.progress >= 0.24f) {
                                latestOpenPlayer.value()
                            } else {
                                activeSheet.settle(0f, latestReduceMotion.value)
                            }
                        }
                        // With no shared sheet (wide rail layout), the separate vertical drag
                        // modifier above owns this gesture; activeSheet == null simply lets it run.
                        return@awaitEachGesture
                    }
                    when {
                        timedOut && !releasedEarly && !abandoned -> {
                            if (latestDuration.value > 0L) {
                                val baseFraction = latestFraction.value
                                val dragOriginX = lastX
                                bubbleShape = ExpressiveShapes.randomBubbleShape(exclude = bubbleShape)
                                scrubbing = true
                                scrubFraction = baseFraction
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        change.consume()
                                        if (!change.pressed) break
                                        scrubFraction =
                                            (baseFraction + (change.position.x - dragOriginX) / barWidthPx)
                                                .coerceIn(0f, 1f)
                                    }
                                    latestOnSeek.value(scrubFraction)
                                } finally {
                                    // Always restore layer three, even if the gesture coroutine is cancelled.
                                    scrubbing = false
                                }
                            }
                        }

                        releasedEarly && !abandoned && !releasedConsumed && !movedBeyondTapSlop -> {
                            latestOpenPlayer.value()
                        }
                    }
                }
            }
    val barSemanticsModifier =
        Modifier.semantics(mergeDescendants = true) {
            contentDescription = "迷你播放器"
            role = Role.Button
            progressBarRangeInfo = ProgressBarRangeInfo(shownFraction, 0f..1f)
            onClick(label = "打开播放页") {
                controller.openPlayer()
                true
            }
            customActions =
                listOf(
                    CustomAccessibilityAction("快进百分之十") {
                        if (duration > 0L) {
                            controller.seekToFraction((liveFraction + 0.1f).coerceIn(0f, 1f))
                            true
                        } else {
                            false
                        }
                    },
                    CustomAccessibilityAction("快退百分之十") {
                        if (duration > 0L) {
                            controller.seekToFraction((liveFraction - 0.1f).coerceIn(0f, 1f))
                            true
                        } else {
                            false
                        }
                    },
                )
        }
    val layerThreeSemantics = if (scrubbing) Modifier.clearAndSetSemantics {} else Modifier
    ShapedPanel(
        modifier =
            modifier
                .then(boundsModifier)
                .then(sharedSheetDragModifier)
                .then(barGestureModifier)
                .then(barSemanticsModifier)
                .fillMaxWidth()
                .height(80.dp),
        shape = barShape,
        color = barColor,
        contentColor = onBar,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wideBar = maxWidth >= 560.dp
            val bubbleX =
                (maxWidth * shownFraction - bubbleSize / 2f).coerceIn(
                    0.dp,
                    (maxWidth - bubbleSize).coerceAtLeast(0.dp),
                )
            val bubbleOffset =
                with(barDensity) {
                    IntOffset(
                        bubbleX.roundToPx(),
                        -(bubbleSize + bubbleGap).roundToPx(),
                    )
                }
            // Layer 2: played progress fills the entire dock shape and is clipped to that same shape.
            Box(Modifier.matchParentSize().clip(barShape)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fillFraction).background(playedColor))
            }
            // Layer 3: artwork, metadata, lyrics and controls; hidden while scrubbing.
            Box(Modifier.fillMaxWidth().graphicsLayer { alpha = layerThreeAlpha }.then(layerThreeSemantics)) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(80.dp)
                                .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SongCover(
                            url = track.coverUrl,
                            platformId = track.platformId,
                            modifier = Modifier.size(if (wideBar) 46.dp else 44.dp),
                            shape = trackCoverShape,
                            edgeDp = 256,
                        )
                        Spacer(Modifier.width(if (wideBar) 10.dp else 8.dp))
                        if (wideBar) {
                            Column(Modifier.widthIn(max = 220.dp)) {
                                MiniTrackTitleRow(
                                    title = track.title,
                                    playing = state.player.isPlaying,
                                    glyphColor = onBar,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = artist,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = onBar.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (showMiniLyrics) {
                                Spacer(Modifier.width(16.dp))
                                MiniLyricTicker(
                                    line = currentLine,
                                    fallback = fallbackLyric,
                                    showTranslation = prefs.showTranslation,
                                    alignEnd = true,
                                    modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        } else {
                            // Compact dock: lyrics live in the open span between the title block and
                            // the control group, right-aligned against the controls rather than
                            // stacking under the title.
                            Column(Modifier.widthIn(max = 112.dp)) {
                                MiniTrackTitleRow(
                                    title = track.title,
                                    playing = state.player.isPlaying,
                                    glyphColor = onBar,
                                    showGlyph = false,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = artist,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = onBar.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (showMiniLyrics) {
                                Spacer(Modifier.width(8.dp))
                                MiniLyricTicker(
                                    line = currentLine,
                                    fallback = fallbackLyric,
                                    showTranslation = prefs.showTranslation,
                                    alignEnd = true,
                                    modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        // Controls group: previous / play-pause / next, always kept together.
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val sideSize = if (wideBar) 44.dp else 40.dp
                            val sideIcon = if (wideBar) 24.dp else 22.dp
                            val gap = if (wideBar) 4.dp else 2.dp
                            ShapedIconButton(
                                icon = Icons.Rounded.SkipPrevious,
                                contentDescription = "上一首",
                                onClick = controller::previous,
                                modifier = Modifier.size(sideSize),
                                shape = previousSkipShape,
                                containerColor = onBar.copy(alpha = 0.14f),
                                contentColor = onBar,
                                iconSize = sideIcon,
                            )
                            Spacer(Modifier.width(gap))
                            ExpressivePlayButton(
                                isPlaying = state.player.isPlaying,
                                onClick = controller::togglePlay,
                                size = if (wideBar) 48.dp else 44.dp,
                                containerColor = playContainer,
                                contentColor = playContent,
                            )
                            Spacer(Modifier.width(gap))
                            ShapedIconButton(
                                icon = Icons.Rounded.SkipNext,
                                contentDescription = "下一首",
                                onClick = controller::next,
                                modifier = Modifier.size(sideSize),
                                shape = nextSkipShape,
                                containerColor = onBar.copy(alpha = 0.14f),
                                contentColor = onBar,
                                iconSize = sideIcon,
                            )
                        }
                    }
                }
            }
            // Long-press bubble: larger than the old capsule bubble and floats outside the dock.
            AnimatedVisibility(
                visible = scrubbing,
                // Let the scale/fade layer measure the full 112dp square while the dock stays 80dp.
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .offset { bubbleOffset }
                        .wrapContentHeight(unbounded = true, align = Alignment.Top),
                enter =
                    fadeIn(tween(if (reduceMotion) 0 else 120)) +
                        scaleIn(tween(if (reduceMotion) 0 else 150), initialScale = 0.86f),
                exit =
                    fadeOut(tween(if (reduceMotion) 0 else 90)) +
                        scaleOut(tween(if (reduceMotion) 0 else 110), targetScale = 0.9f),
            ) {
                ScrubTimeBubble(
                    positionMs = (duration * shownFraction).toLong(),
                    durationMs = duration,
                    shape = bubbleShape.toExpressiveShape(),
                    size = bubbleSize,
                )
            }
        }
    }
}

@Composable
private fun MiniTrackTitleRow(
    title: String,
    playing: Boolean,
    glyphColor: Color,
    showGlyph: Boolean = true,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (showGlyph && playing) {
            PlaybackShapeGlyph(
                isPlaying = true,
                modifier = Modifier.size(14.dp),
                color = glyphColor,
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
