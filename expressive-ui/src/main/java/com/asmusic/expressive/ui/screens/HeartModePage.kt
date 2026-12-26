@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.asmusic.expressive.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.CoverArt
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalPlaylistCoverShapeIds
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.PlaylistUi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val HeartPageShape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)
private val HeartCoverCornerRadius = 24.dp
private val HeartCoverShape = RoundedCornerShape(HeartCoverCornerRadius)
private val HeartVinylCoverSize = 108.dp
private const val HEART_VINYL_EXPOSED_DIAMETER_FRACTION = 1f / 3f
private val HeartVinylDiscColor = Color(0xFF2D3035)
private val HeartVinylSheenColor = Color(0xFF3B3F46)
private val HeartVinylShadeColor = Color(0xFF25282D)
private val HeartArtworkAmbientColor = Color.Black.copy(alpha = 0.18f)
private val HeartArtworkSpotColor = Color.Black.copy(alpha = 0.24f)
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

internal const val HEART_QUICK_HERO_ID = "heart"
internal const val QUICK_HERO_STRIP_TEST_TAG = "quick-hero-strip"
internal const val HEART_PAGE_CAPSULE_TEST_TAG = "heart-page-capsule"
internal const val HEART_HERO_ARTWORK_TEST_TAG = "heart-hero-artwork"

private val QuickHeroHeight = 112.dp
private val QuickHeroShape = RoundedCornerShape(28.dp)
private val QuickHeroHorizontalPadding = 24.dp
private val QuickHeroSpacing = 8.dp
private val QuickHeroSmallWidth = 56.dp
private val QuickHeroMaxLargeWidth = 360.dp
private val QuickHeroMinLargeWidth = 120.dp

/**
 * One selectable module ("hero") shown in the quick page hero strip. The heart-mode page is
 * always the first hero; later modules (for example a personal playlist) plug into the same model
 * so the top capsule and the strip stay driven by the currently selected hero.
 */
internal data class QuickHeroItem(
    val id: String,
    val title: String,
    val supporting: String,
    val icon: ImageVector,
    /** 歌单模块对应的个人歌单；心动模式 hero 为 null。 */
    val playlist: PlaylistUi? = null,
    /** 选中大卡里图标徽章使用的 MaterialShape；心动模式固定为九边曲奇，歌单模块跟随歌单封面形状。 */
    val badgeShape: RoundedPolygon = MaterialShapes.Cookie9Sided,
)

internal fun heartQuickHero(supporting: String): QuickHeroItem =
    QuickHeroItem(
        id = HEART_QUICK_HERO_ID,
        title = "心动模式",
        supporting = supporting,
        icon = Icons.Rounded.Favorite,
        badgeShape = MaterialShapes.Cookie9Sided,
    )

/**
 * Expressive hero strip shown between the top chrome capsule and the current hero content.
 * The selected hero expands to the large item; the remaining heroes collapse into 56dp small
 * preview items (Material 3 hero carousel measurements: 28dp item corners, 8dp gap, 56dp small
 * item, with the strip aligned to the page's 24dp content padding). Selecting a hero drives both
 * the page body and the dynamic top capsule.
 */
@Composable
internal fun QuickHeroStrip(
    heroes: List<QuickHeroItem>,
    selectedId: String,
    onSelect: (QuickHeroItem) -> Unit,
    modifier: Modifier = Modifier,
    onAdd: (() -> Unit)? = null,
    onManage: (() -> Unit)? = null,
) {
    if (heroes.isEmpty()) return
    val reduceMotion = LocalReduceMotion.current
    val listState = rememberLazyListState()
    val selectedIndex = heroes.indexOfFirst { it.id == selectedId }
    LaunchedEffect(selectedId, heroes.size) {
        if (selectedIndex >= 0) {
            if (reduceMotion) {
                listState.scrollToItem(selectedIndex)
            } else {
                listState.animateScrollToItem(selectedIndex)
            }
        }
    }
    BoxWithConstraints(modifier = modifier.fillMaxWidth().testTag(QUICK_HERO_STRIP_TEST_TAG)) {
        val availableWidth = (maxWidth - QuickHeroHorizontalPadding * 2).coerceAtLeast(QuickHeroMinLargeWidth)
        // A following small item exists when another hero or the add-module tile follows the selection.
        val hasFollowingSmallItem = heroes.size > 1 || onAdd != null
        val largeWidth =
            if (hasFollowingSmallItem) {
                (availableWidth - QuickHeroSpacing - QuickHeroSmallWidth).coerceAtLeast(QuickHeroMinLargeWidth)
            } else {
                availableWidth.coerceAtMost(QuickHeroMaxLargeWidth)
            }
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = QuickHeroHorizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(QuickHeroSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(heroes, key = { it.id }) { hero ->
                val selected = hero.id == selectedId
                val cardWidth by animateDpAsState(
                    targetValue = if (selected) largeWidth else QuickHeroSmallWidth,
                    animationSpec =
                        if (reduceMotion) {
                            snap()
                        } else {
                            spring(dampingRatio = 0.78f, stiffness = 380f)
                        },
                    label = "quick-hero-width",
                )
                val index = heroes.indexOf(hero)
                QuickHeroCard(
                    hero = hero,
                    selected = selected,
                    positionDescription = "第 ${index + 1} 项，共 ${heroes.size} 项",
                    onClick = { onSelect(hero) },
                    onLongClick = onManage,
                    modifier = Modifier.width(cardWidth).height(QuickHeroHeight),
                )
            }
            if (onAdd != null) {
                item(key = "quick-hero-add") {
                    QuickHeroAddCard(
                        onClick = onAdd,
                        modifier = Modifier.width(QuickHeroSmallWidth).height(QuickHeroHeight),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickHeroAddCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier =
            modifier
                .semantics { contentDescription = "添加自定义模块" }
                .clip(QuickHeroShape)
                .clickable(role = Role.Button, onClick = onClick),
        shape = QuickHeroShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun QuickHeroCard(
    hero: QuickHeroItem,
    selected: Boolean,
    positionDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val containerColor =
        if (selected) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    val contentColor =
        if (selected) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    Surface(
        modifier =
            modifier
                .semantics {
                    contentDescription = "${hero.title}，$positionDescription"
                    this.selected = selected
                }.clip(QuickHeroShape)
                .combinedClickable(
                    onClickLabel = "选择",
                    onLongClickLabel = if (onLongClick != null) "管理自定义模块" else null,
                    role = Role.Tab,
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
        shape = QuickHeroShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        if (selected) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(48.dp)
                            .clip(hero.badgeShape.toShape())
                            .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = hero.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = hero.title,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hero.supporting.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = hero.supporting,
                            style = MaterialTheme.typography.bodyMedium,
                            color = contentColor.copy(alpha = 0.78f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = hero.icon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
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
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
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
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(heartPageBackgroundBrush()),
            ) {
                HeartPageTopChrome(
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    hero = heartQuickHero(supporting = ""),
                    onClose = null,
                )
            }
        }
    }
}

@Composable
private fun heartPageBackgroundBrush(): Brush {
    val scheme = MaterialTheme.colorScheme
    val bottomTone = lerp(scheme.secondaryContainer, scheme.primaryContainer, 0.32f)
    return Brush.verticalGradient(listOf(scheme.secondaryContainer, bottomTone))
}

@Composable
internal fun HeartPageTopChrome(
    contentColor: Color,
    hero: QuickHeroItem,
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(contentColor.copy(alpha = 0.32f)),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                Surface(
                    modifier =
                        Modifier
                            .testTag(HEART_PAGE_CAPSULE_TEST_TAG)
                            .semantics(mergeDescendants = true) {},
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Row(
                        modifier = Modifier.height(32.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(hero.icon, contentDescription = null, modifier = Modifier.size(15.dp))
                        Text(
                            text = hero.title,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            val closeShape = ExpressiveShapes.chip("heart-page-close").toExpressiveShape()
            if (onClose != null) {
                FilledTonalIconButton(
                    onClick = onClose,
                    shape = closeShape,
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
            } else {
                Box(
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(closeShape)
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
    val heroPlaylistsLoad =
        rememberLoad("heart-hero-playlists", state.refreshToken) {
            coroutineScope {
                val onlinePlaylists = async { controller.ports.library.personalPlaylists() }
                val localPlaylists = async { controller.ports.library.localPlaylists() }
                onlinePlaylists.await() + localPlaylists.await()
            }
        }
    val heroPlaylistChoices =
        when (heroPlaylistsLoad) {
            is LoadState.Success -> heroPlaylistsLoad.value
            else -> emptyList()
        }
    val savedHeroPlaylistKeys = state.preferences.heartPageHeroPlaylistKeys
    val playlistCoverShapeIds = LocalPlaylistCoverShapeIds.current
    val playlistHeroes =
        remember(heroPlaylistChoices, savedHeroPlaylistKeys, playlistCoverShapeIds) {
            val byKey = heroPlaylistChoices.associateBy { it.stableKey }
            savedHeroPlaylistKeys.mapNotNull { key ->
                byKey[key]?.let { playlist -> playlistQuickHero(playlist, playlistCoverShapeIds[key]) }
            }
        }
    // The heart-mode page is always the first hero; added playlist modules follow it, and the
    // trailing add tile opens the personal-playlist picker.
    val heroes = remember(supporting, playlistHeroes) { listOf(heartQuickHero(supporting = supporting)) + playlistHeroes }
    val savedSelectedHeroId = state.preferences.heartPageHeroSelectedId
    var selectedHeroId by rememberSaveable {
        mutableStateOf(savedSelectedHeroId.ifBlank { HEART_QUICK_HERO_ID })
    }
    val selectedHero = heroes.firstOrNull { it.id == selectedHeroId } ?: heroes.first()
    LaunchedEffect(heroes, heroPlaylistsLoad) {
        // Wait for the saved playlist heroes to load before treating a selected playlist hero as
        // stale, otherwise reopening the page would reset the selection back to heart mode.
        if (heroPlaylistsLoad !is LoadState.Success) return@LaunchedEffect
        if (heroes.none { it.id == selectedHeroId }) {
            selectedHeroId = HEART_QUICK_HERO_ID
            controller.selectHeartPageHero(HEART_QUICK_HERO_ID)
        }
    }
    var playlistPickerOpen by rememberSaveable { mutableStateOf(false) }
    var heroManageOpen by rememberSaveable { mutableStateOf(false) }

    fun openAccounts() {
        onClose()
        controller.push(AppRoute.Accounts)
    }

    val toggleHeart = {
        when {
            !loggedIn -> {
                openAccounts()
            }

            active -> {
                controller.ports.player.exitHeartMode()
                controller.showMessage("已退出心动模式")
            }

            else -> {
                controller.ports.player.enterHeartMode(true)
                controller.showMessage("已开启心动模式：红心老歌与新歌交替推荐")
            }
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(heartPageBackgroundBrush()),
    ) {
        Column(Modifier.fillMaxSize()) {
            HeartPageTopChrome(
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                hero = selectedHero,
                onClose = onClose,
            )
            QuickHeroStrip(
                heroes = heroes,
                selectedId = selectedHero.id,
                onSelect = { hero ->
                    selectedHeroId = hero.id
                    controller.selectHeartPageHero(hero.id)
                },
                onAdd = { playlistPickerOpen = true },
                onManage = { heroManageOpen = true },
                modifier = Modifier.padding(top = 12.dp),
            )
            val selectedPlaylist = selectedHero.playlist
            if (selectedPlaylist != null) {
                PlaylistHeroBody(
                    playlist = selectedPlaylist,
                    controller = controller,
                    state = state,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    val compactHeight = maxHeight < 420.dp
                    if (compactHeight) {
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 24.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Spacer(Modifier.height(16.dp))
                            HeartHeroIdentity(
                                heartPlaylist = heartPlaylist,
                                supporting = supporting,
                                coverUrl = coverUrl,
                                active = active,
                            )
                            Spacer(Modifier.height(20.dp))
                            HeartHeroActions(
                                loggedIn = loggedIn,
                                active = active,
                                onToggle = toggleHeart,
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Spacer(Modifier.weight(1f))
                            // Keep the cover clearly separated from the hero strip above.
                            Spacer(Modifier.height(24.dp))
                            HeartHeroIdentity(
                                heartPlaylist = heartPlaylist,
                                supporting = supporting,
                                coverUrl = coverUrl,
                                active = active,
                            )
                            Spacer(Modifier.height(20.dp))
                            HeartHeroActions(
                                loggedIn = loggedIn,
                                active = active,
                                onToggle = toggleHeart,
                            )
                            Spacer(Modifier.height(20.dp))
                        }
                    }
                }
            }
        }
        if (playlistPickerOpen) {
            HeartHeroPlaylistPickerSheet(
                playlists = heroPlaylistChoices,
                loading = heroPlaylistsLoad is LoadState.Loading,
                errorMessage = (heroPlaylistsLoad as? LoadState.Failure)?.message,
                alreadyAddedKeys = savedHeroPlaylistKeys.toSet(),
                onPick = { playlist ->
                    controller.addHeartPageHeroPlaylist(playlist.stableKey)
                    val heroId = quickHeroIdForPlaylist(playlist)
                    selectedHeroId = heroId
                    controller.selectHeartPageHero(heroId)
                    playlistPickerOpen = false
                    controller.showMessage("已添加「${playlist.title}」")
                },
                onDismiss = { playlistPickerOpen = false },
            )
        }
        if (heroManageOpen) {
            HeartHeroManageDialog(
                heroes = playlistHeroes,
                onMoveUp = { hero ->
                    hero.playlist?.let { controller.moveHeartPageHeroPlaylist(it.stableKey, -1) }
                },
                onMoveDown = { hero ->
                    hero.playlist?.let { controller.moveHeartPageHeroPlaylist(it.stableKey, 1) }
                },
                onRemove = { hero ->
                    hero.playlist?.let { playlist ->
                        controller.removeHeartPageHeroPlaylist(playlist.stableKey)
                        controller.showMessage("已移除「${playlist.title}」")
                    }
                },
                onDismiss = { heroManageOpen = false },
            )
        }
    }
}

private class HeartArtworkUnionShape(
    private val cornerRadius: Dp,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val coverSize = size.height
        val cornerPx = with(density) { cornerRadius.toPx() }
        // The circle passes through the two points where the cover's right rounded corners end,
        // while still exposing one third of its diameter past the cover's right edge.
        val halfFlatSide = coverSize / 2f - cornerPx
        val discRadius = halfFlatSide * 3f / sqrt(8f)
        val discCenterX = coverSize - discRadius / 3f
        val path =
            Path().apply {
                addRoundRect(
                    RoundRect(
                        rect = Rect(0f, 0f, coverSize, coverSize),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                    ),
                )
                addOval(
                    Rect(
                        left = discCenterX - discRadius,
                        top = coverSize / 2f - discRadius,
                        right = discCenterX + discRadius,
                        bottom = coverSize / 2f + discRadius,
                    ),
                )
            }
        return Outline.Generic(path)
    }
}

/**
 * Heart Mode cover sleeve with a dark gray vinyl disc peeking one third of its diameter from
 * behind the right edge. The sleeve and disc share one union shadow so they read as a single
 * layered object.
 */
@Composable
private fun HeartHeroArtwork(
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    val coverSize = HeartVinylCoverSize
    val cornerRadius = HeartCoverCornerRadius
    val halfFlatSide = coverSize / 2f - cornerRadius
    val discRadius = halfFlatSide * 3f / sqrt(8f)
    val discDiameter = discRadius * 2f
    val exposedWidth = discDiameter * HEART_VINYL_EXPOSED_DIAMETER_FRACTION
    val discOffsetX = coverSize + exposedWidth - discDiameter
    val discOffsetY = (coverSize - discDiameter) / 2f
    val artworkShape = remember(cornerRadius) { HeartArtworkUnionShape(cornerRadius) }
    Box(
        modifier =
            modifier
                .size(width = coverSize + exposedWidth, height = coverSize)
                .testTag(HEART_HERO_ARTWORK_TEST_TAG)
                .shadow(
                    elevation = 12.dp,
                    shape = artworkShape,
                    clip = false,
                    ambientColor = HeartArtworkAmbientColor,
                    spotColor = HeartArtworkSpotColor,
                ),
    ) {
        // Disc sits behind the sleeve, tucked between the cover's rounded-corner endpoints.
        Box(
            modifier =
                Modifier
                    .offset(x = discOffsetX, y = discOffsetY)
                    .size(discDiameter)
                    .clip(CircleShape)
                    .background(HeartVinylDiscColor),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    brush =
                        Brush.linearGradient(
                            colors = listOf(HeartVinylSheenColor, HeartVinylShadeColor),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height),
                        ),
                    radius = radius,
                    center = center,
                )
                listOf(0.95f, 0.88f, 0.81f, 0.74f, 0.67f).forEachIndexed { index, fraction ->
                    drawCircle(
                        color = Color.White.copy(alpha = 0.055f - index * 0.005f),
                        radius = radius * fraction,
                        center = center,
                        style = Stroke(width = 0.8.dp.toPx()),
                    )
                }
                drawCircle(
                    color = Color.White.copy(alpha = 0.12f),
                    radius = radius - 0.8.dp.toPx(),
                    center = center,
                    style = Stroke(width = 1.dp.toPx()),
                )
                // Soft contact shadow cast by the sleeve onto the exposed part of the disc.
                val exposedStartX = size.width * 2f / 3f
                val contactWidth = 10.dp.toPx()
                drawRect(
                    brush =
                        Brush.horizontalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.38f), Color.Transparent),
                            startX = exposedStartX,
                            endX = exposedStartX + contactWidth,
                        ),
                    topLeft = Offset(exposedStartX, 0f),
                    size = Size(contactWidth, size.height),
                )
            }
        }
        Box(
            modifier = Modifier.size(coverSize).clip(HeartCoverShape),
        ) {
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
                        .clip(MaterialShapes.Cookie9Sided.toShape())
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
    }
}

@Composable
private fun HeartHeroIdentity(
    heartPlaylist: PlaylistUi?,
    supporting: String,
    coverUrl: String?,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HeartHeroArtwork(coverUrl = coverUrl)
        Spacer(Modifier.height(22.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp),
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
        Spacer(Modifier.height(12.dp))
        Text(
            text = heartPlaylist?.title?.takeIf { it.isNotBlank() } ?: "心动模式",
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = contentColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = supporting,
            style = MaterialTheme.typography.bodyMedium,
            color = contentColor.copy(alpha = 0.80f),
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HeartHeroActions(
    loggedIn: Boolean,
    active: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val actionLabel =
        when {
            !loggedIn -> "登录开启"
            active -> "退出心动模式"
            else -> "开启心动"
        }
    val containerColor =
        if (active) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.primary
        }
    val contentColor =
        if (active) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onPrimary
        }
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Button(
            onClick = onToggle,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = containerColor,
                    contentColor = contentColor,
                ),
        ) {
            Icon(
                imageVector = if (active) Icons.Rounded.Favorite else Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}
