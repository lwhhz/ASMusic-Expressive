@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.CoverArt
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.SectionHeader
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.components.TrackRow
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val HeartPageShape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)
private val HeartHeroShape = RoundedCornerShape(30.dp)
private val HeartCoverShape = RoundedCornerShape(24.dp)
private val HeartPagePeekCap = 132.dp
private val HeartPageShadowElevation = 12.dp
private const val HEART_PAGE_PEEK_FRACTION = 0.22f
private const val HEART_PAGE_FALL_GRAVITY_DP = 4800f
private const val HEART_PAGE_MAX_LAUNCH_VELOCITY_DP = 2400f

internal fun heartModePageHeight(
    maxHeight: Dp,
    bottomInset: Dp,
): Dp = (maxHeight - bottomInset - 14.dp).coerceAtLeast(220.dp)

internal fun heartModeMaxPeekDp(pageHeight: Dp): Dp = (pageHeight * HEART_PAGE_PEEK_FRACTION).coerceAtMost(HeartPagePeekCap)

internal fun heartPagePeekFraction(progress: Float): Float {
    val clamped = progress.coerceIn(0f, 1f)
    return clamped * clamped * (3f - 2f * clamped)
}

internal fun heartModePeekDp(
    pageHeight: Dp,
    progress: Float,
): Dp = heartModeMaxPeekDp(pageHeight) * heartPagePeekFraction(progress)

private fun heartPageShadowReveal(
    pageHeight: Dp,
    visibleHeight: Dp,
): Float {
    if (pageHeight.value <= 0.01f) return 0f
    return (visibleHeight.value / pageHeight.value).coerceIn(0f, 1f)
}

/**
 * Top-edge drop page for Heart Mode. Starting at the bottom edge of the peek position (or fully
 * above the content bounds) it free-falls under constant gravity; [initialVelocityDp] carries the
 * downward velocity of the pendant that triggered the page so a fast flick throws the page down
 * faster. It then settles above the floating bottom player with a small damped rebound. The page
 * height excludes [bottomInset] so the mini player and navigation stay visible.
 */
@Composable
internal fun HeartModePageOverlay(
    controller: AppController,
    state: AppUiState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    closing: Boolean = false,
    onCloseFinished: () -> Unit = onClose,
    bottomInset: Dp = 0.dp,
    startPreviewProgress: Float = 0f,
    initialVelocityDp: Float = 0f,
) {
    val density = LocalDensity.current
    val reduceMotion = LocalReduceMotion.current
    val currentOnCloseFinished = rememberUpdatedState(onCloseFinished)
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val pageHeight = heartModePageHeight(maxHeight, bottomInset)
        val startPeek = heartModePeekDp(pageHeight, startPreviewProgress)
        val startOffsetPx = with(density) { (-pageHeight + startPeek).toPx() }
        val pageHeightPx = with(density) { pageHeight.toPx() }
        val maxShadowPx = with(density) { HeartPageShadowElevation.toPx() }
        val densityScale = density.density
        val dropOffset = remember { Animatable(startOffsetPx) }
        LaunchedEffect(Unit) {
            if (reduceMotion) {
                dropOffset.snapTo(0f)
            } else {
                val remainingDp = (pageHeight - startPeek).value
                if (remainingDp <= 0f) {
                    dropOffset.snapTo(0f)
                    return@LaunchedEffect
                }
                val startVelocityDp = initialVelocityDp.coerceIn(0f, HEART_PAGE_MAX_LAUNCH_VELOCITY_DP)
                val gravity = HEART_PAGE_FALL_GRAVITY_DP
                val fallSeconds =
                    (
                        -startVelocityDp +
                            sqrt(
                                startVelocityDp * startVelocityDp +
                                    2f * gravity * remainingDp,
                            )
                    ) / gravity
                val fallDurationMs = (fallSeconds * 1000f).roundToInt().coerceIn(120, 1200)
                dropOffset.animateTo(
                    targetValue = 0f,
                    animationSpec =
                        tween(
                            durationMillis = fallDurationMs,
                            easing =
                                Easing { fraction ->
                                    val elapsed = fraction * fallSeconds
                                    val travelled =
                                        startVelocityDp * elapsed +
                                            0.5f * gravity * elapsed * elapsed
                                    (travelled / remainingDp).coerceIn(0f, 1f)
                                },
                        ),
                )
                // Landing speed scales the small rebound; keep it subtle so the page stops just
                // above the floating bottom player without a large overshoot.
                val landingSpeedDp = startVelocityDp + gravity * fallSeconds
                val bounceDp = (90f + landingSpeedDp * 0.06f).coerceIn(90f, 280f)
                dropOffset.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.58f, stiffness = 430f),
                    initialVelocity = with(density) { bounceDp.dp.toPx() },
                )
            }
        }
        LaunchedEffect(closing) {
            if (!closing) return@LaunchedEffect
            if (reduceMotion) {
                dropOffset.snapTo(-pageHeightPx)
                currentOnCloseFinished.value()
                return@LaunchedEffect
            }
            val remainingPx = (pageHeightPx + dropOffset.value).coerceAtLeast(0f)
            if (remainingPx <= 0.5f) {
                currentOnCloseFinished.value()
                return@LaunchedEffect
            }
            val visibleFraction = (remainingPx / pageHeightPx).coerceIn(0f, 1f)
            val durationMs = (180f + 160f * visibleFraction).roundToInt()
            dropOffset.animateTo(
                targetValue = -pageHeightPx,
                animationSpec =
                    tween(
                        durationMillis = durationMs,
                        // Start from rest and accelerate upward into the top edge.
                        easing = Easing { fraction -> fraction * fraction },
                    ),
            )
            currentOnCloseFinished.value()
        }
        Surface(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(pageHeight)
                    .graphicsLayer {
                        val offset = dropOffset.value
                        translationY = offset
                        shape = HeartPageShape
                        // Grow the shadow with the exposed page height so it fades in while the
                        // page falls down, instead of snapping to full strength at the top edge.
                        val visibleHeightDp = pageHeight.value + offset / densityScale
                        val reveal = (visibleHeightDp / pageHeight.value).coerceIn(0f, 1f)
                        shadowElevation = maxShadowPx * reveal
                    },
            shape = HeartPageShape,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 2.dp,
        ) {
            HeartModePageContent(controller = controller, state = state, onClose = onClose)
        }
    }
}

/**
 * Lightweight peek of the Heart Mode page that slides out from the top edge while the pendant is
 * pulled toward its trigger distance. Uses the same top chrome as [HeartModePageContent] so the
 * hand-off to [HeartModePageOverlay] at the trigger point looks continuous.
 */
@Composable
internal fun HeartModePreviewOverlay(
    peekFraction: Float,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val pageHeight = heartModePageHeight(maxHeight, bottomInset)
        val peek = heartModeMaxPeekDp(pageHeight) * peekFraction.coerceIn(0f, 1f)
        val offsetPx = with(density) { (-pageHeight + peek).toPx() }
        val shadowReveal = heartPageShadowReveal(pageHeight, peek)
        val shadowElevationPx = with(density) { HeartPageShadowElevation.toPx() } * shadowReveal
        Surface(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(pageHeight)
                    .graphicsLayer {
                        translationY = offsetPx
                        shape = HeartPageShape
                        shadowElevation = shadowElevationPx
                    },
            shape = HeartPageShape,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 2.dp,
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                    MaterialTheme.colorScheme.surface,
                                ),
                            ),
                        ),
            ) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .size(width = 36.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ) {
                            Row(
                                modifier = Modifier.height(32.dp).padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Rounded.Favorite, contentDescription = null, modifier = Modifier.size(15.dp))
                                Text("心动模式", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Box(
                            modifier =
                                Modifier
                                    .size(40.dp)
                                    .clip(ExpressiveShapes.chip("heart-page-close").toExpressiveShape())
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        Text(
                            text = "心动模式",
                            style = MaterialTheme.typography.displaySmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "把红心老歌和新鲜推荐混在一起，每次打开都有不一样的心动。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeartModePageContent(
    controller: AppController,
    state: AppUiState,
    onClose: () -> Unit,
) {
    val load = rememberLoad("heart-today", state.refreshToken) { controller.ports.catalog.today() }
    val player = state.player
    val loggedIn = player.loggedIn
    val active = player.heartMode
    val today = (load as? LoadState.Success)?.value
    val heartTracks = remember(today) { today?.heartPool.orEmpty().distinctBy { it.key } }
    val heartPlaylist = today?.heartPlaylist
    val supporting =
        remember(heartPlaylist, heartTracks.size) {
            heartPlaylist?.subtitle?.takeIf { it.isNotBlank() }
                ?: if (heartTracks.isNotEmpty()) {
                    "红心老歌 + 新歌推荐 · ${heartTracks.size} 首"
                } else {
                    "红心老歌 + 新歌推荐，交替出现的心动"
                }
        }
    val coverUrl = heartPlaylist?.coverUrl ?: heartTracks.firstOrNull()?.coverUrl

    fun openAccounts() {
        onClose()
        controller.push(AppRoute.Accounts)
    }

    val enableHeart = {
        if (!loggedIn) {
            openAccounts()
        } else {
            controller.ports.player.enterHeartMode(true)
            controller.showMessage("已开启心动模式：红心老歌与新歌交替推荐")
        }
    }
    val playHeart = {
        if (heartTracks.isNotEmpty()) {
            controller.playAll(heartTracks)
        } else {
            controller.showMessage(if (!loggedIn) "登录网易云后即可播放心动歌单" else "还没有可播放的心动候选")
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            MaterialTheme.colorScheme.surface,
                        ),
                    ),
                ),
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Row(
                        modifier = Modifier.height(32.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Rounded.Favorite, contentDescription = null, modifier = Modifier.size(15.dp))
                        Text("心动模式", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Spacer(Modifier.weight(1f))
                FilledTonalIconButton(
                    onClick = onClose,
                    shape = ExpressiveShapes.chip("heart-page-close").toExpressiveShape(),
                    colors =
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "收起心动模式",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item(key = "heart-intro") {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        Text(
                            text = "心动模式",
                            style = MaterialTheme.typography.displaySmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "把红心老歌和新鲜推荐混在一起，每次打开都有不一样的心动。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item(key = "heart-hero") {
                    HeartHeroCard(
                        heartPlaylist = heartPlaylist,
                        heartTracks = heartTracks,
                        supporting = supporting,
                        coverUrl = coverUrl,
                        loggedIn = loggedIn,
                        active = active,
                        onPrimary = enableHeart,
                        onPlay = playHeart,
                        onExit = {
                            controller.ports.player.exitHeartMode()
                            controller.showMessage("已退出心动模式")
                        },
                    )
                }
                when (load) {
                    LoadState.Loading -> {
                        item(key = "heart-loading") { LoadingBlock("正在准备心动候选") }
                    }

                    is LoadState.Failure -> {
                        item(key = "heart-failure") {
                            ErrorBlock(message = load.message, onRetry = controller::refresh)
                        }
                    }

                    is LoadState.Success -> {
                        if (!loggedIn) {
                            item(key = "heart-login") {
                                EmptyBlock(
                                    title = "登录网易云后开启心动",
                                    body = "心动模式会结合你的红心歌曲与每日推荐，生成一份不断变化的私人歌单。",
                                    actionLabel = "去登录",
                                    onAction = ::openAccounts,
                                )
                            }
                        } else if (heartTracks.isEmpty()) {
                            item(key = "heart-empty") {
                                EmptyBlock(
                                    title = "还没有心动候选",
                                    body = "开启心动模式后，多播放几首歌，我们会慢慢认识你的口味。",
                                    actionLabel = if (!active) "开启心动" else null,
                                    onAction = if (!active) ({ enableHeart() }) else null,
                                )
                            }
                        } else {
                            item(key = "heart-candidates-header") {
                                SectionHeader(
                                    title = "心动候选",
                                    actionLabel = "随机播放",
                                    onAction = { controller.shuffleAll(heartTracks) },
                                )
                            }
                            itemsIndexed(
                                items = heartTracks.take(20),
                                key = { _, track -> "heart-track-${track.key}" },
                            ) { index, track ->
                                TrackRow(
                                    track = track,
                                    index = index,
                                    isCurrent = state.player.current?.key == track.key,
                                    isPlaying = state.player.isPlaying,
                                    onClick = { controller.playFrom(heartTracks, track) },
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                )
                            }
                            item(key = "heart-hint") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shuffle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = "红心老歌与新歌交替推荐 · 每次开启都会重新搭配",
                                        style = MaterialTheme.typography.bodySmall,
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
}

@Composable
private fun HeartHeroCard(
    heartPlaylist: PlaylistUi?,
    heartTracks: List<TrackUi>,
    supporting: String,
    coverUrl: String?,
    loggedIn: Boolean,
    active: Boolean,
    onPrimary: () -> Unit,
    onPlay: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = MaterialTheme.colorScheme.secondaryContainer
    val contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    val shadowColor = Color.Black.copy(alpha = if (containerColor.luminance() < 0.5f) 0.55f else 0.82f)
    val actionLabel =
        when {
            !loggedIn -> "登录开启"
            active -> "心动模式进行中"
            else -> "开启心动"
        }
    ShapedPanel(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = HeartHeroShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(108.dp)) {
                    Box(
                        modifier =
                            Modifier
                                .matchParentSize()
                                .offset(6.dp, 6.dp)
                                .clip(HeartCoverShape)
                                .background(shadowColor),
                    )
                    CoverArt(
                        url = coverUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        shape = HeartCoverShape,
                        edgeDp = 384,
                    )
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(34.dp)
                                .clip(MaterialShapes.SoftBurst.toShape())
                                .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = contentColor.copy(alpha = 0.10f),
                            contentColor = contentColor,
                        ) {
                            Row(
                                modifier = Modifier.height(28.dp).padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Rounded.StarRate, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text("官方", style = MaterialTheme.typography.labelMediumEmphasized)
                            }
                        }
                        if (active) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                contentColor = MaterialTheme.colorScheme.primary,
                            ) {
                                Row(
                                    modifier = Modifier.height(28.dp).padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(
                                        Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                    Text("进行中", style = MaterialTheme.typography.labelMediumEmphasized)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = heartPlaylist?.title?.takeIf { it.isNotBlank() } ?: "心动模式",
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = 0.80f),
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onPrimary,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                ) {
                    Icon(
                        imageVector = if (actionLabel.length > 6) Icons.Rounded.Favorite else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = actionLabel,
                        style =
                            if (actionLabel.length > 6) {
                                MaterialTheme.typography.labelMediumEmphasized
                            } else {
                                MaterialTheme.typography.labelLarge
                            },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                FilledTonalIconButton(
                    onClick = onPlay,
                    enabled = heartTracks.isNotEmpty(),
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
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "播放心动歌单",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (active) {
                TextButton(
                    onClick = onExit,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                ) {
                    Text("退出心动模式", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
