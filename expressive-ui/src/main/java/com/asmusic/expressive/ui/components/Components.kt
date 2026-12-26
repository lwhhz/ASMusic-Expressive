package com.asmusic.expressive.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupScope
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalArtwork
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.design.PlaybackShapeGlyph
import com.asmusic.expressive.ui.design.playlistCoverShapeFor
import com.asmusic.expressive.ui.design.rememberMorphShape
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.PlayModeUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.registry.BadgeSpec
import com.asmusic.expressive.ui.registry.LocalExpressiveRegistries
import com.asmusic.expressive.ui.registry.LocalTrackActionLauncher
import com.asmusic.expressive.ui.registry.TrackActionContext
import kotlinx.coroutines.delay

/**
 * Shaped panel that paints a [shape] background without clipping its content or hit-testing.
 *
 * Material3 `Surface(shape = ...)` clips both drawing and pointer input to the outline. That is
 * fine for artwork masks, but on a stretched cookie/hexagon card a button near a corner can fall
 * outside the outline and stop receiving taps (or be visually sliced). This panel keeps the same
 * silhouette as a painted backdrop while leaving children fully interactive and readable.
 */
@Composable
fun ShapedPanel(
    shape: Shape,
    color: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shadowElevation: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val panelModifier =
        modifier
            .then(if (shadowElevation > 0.dp) Modifier.shadow(shadowElevation, shape, clip = false) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            ).background(color, shape)
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(modifier = panelModifier, propagateMinConstraints = true, content = content)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CoverArt(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    edgeDp: Int = 512,
) {
    val artwork = LocalArtwork.current
    var bitmap by remember(url, edgeDp) { mutableStateOf<ImageBitmap?>(null) }
    var palette by remember(url) { mutableStateOf<List<Color>>(emptyList()) }
    LaunchedEffect(url, edgeDp) {
        bitmap = null
        if (url.isNullOrBlank()) return@LaunchedEffect
        bitmap = runCatching { artwork.image(url, edgeDp) }.getOrNull()
        palette =
            runCatching { artwork.palette(url) }
                .getOrNull()
                ?.map { Color(it) }
                ?: emptyList()
    }
    val fallback =
        if (palette.size >= 2) {
            Brush.linearGradient(listOf(palette[0].copy(alpha = 0.75f), palette[1].copy(alpha = 0.65f)))
        } else {
            Brush.linearGradient(
                listOf(
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.secondaryContainer,
                ),
            )
        }
    Box(
        modifier =
            modifier
                .clip(shape)
                .background(fallback)
                .semantics {
                    role = Role.Image
                    contentDescription?.let { this.contentDescription = it }
                },
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(0.36f),
                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.58f),
            )
        }
    }
}

private val SegmentedSqueezeCompression = 8.dp

/**
 * Equal-width single-select group backed by Material3 [ButtonGroup]. Pressing a pill drives the
 * official [ButtonGroupScope.animateWidth] spring: the pressed pill grows while its immediate
 * neighbors compress, then all settle back on release.
 *
 * Each item is a [SegmentedPill] via [ButtonGroupScope.customItem] instead of [ButtonGroupScope.toggleableItem]
 * because the stock item reserves an icon slot and asymmetric 16/24dp padding even when `icon = {}`,
 * which pushes long CJK labels off-centre.
 */
@Composable
fun <T> ExpressiveSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    ButtonGroup(
        overflowIndicator = {},
        modifier = modifier.widthIn(max = 640.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val groupScope = this
        options.forEach { (value, label) ->
            customItem(
                buttonGroupContent = {
                    val interactionSource = remember { MutableInteractionSource() }
                    with(groupScope) {
                        SegmentedPill(
                            label = label,
                            checked = value == selected,
                            onCheckedChange = { checked -> if (checked) onSelect(value) },
                            enabled = enabled,
                            interactionSource = interactionSource,
                            modifier =
                                Modifier
                                    .animateWidth(interactionSource, SegmentedSqueezeCompression)
                                    .weight(1f),
                        )
                    }
                },
                menuContent = {},
            )
        }
    }
}

/**
 * Horizontally scrolling sibling of [ExpressiveSegmentedControl] for long single-select lists such
 * as Discover's playlist categories. Keeps one scrollable row and shares the same pill shape,
 * colours and [ButtonGroupScope.animateWidth] press squeeze as the equal-width groups; fixed-width
 * cells leave enough slack around four-character labels for neighbors to compress without clipping.
 */
@Composable
fun ExpressiveScrollableSegmentedControl(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    itemWidth: Dp = 84.dp,
) {
    val scrollState = rememberScrollState()
    ButtonGroup(
        overflowIndicator = {},
        modifier =
            modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
                .padding(horizontal = AppSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val groupScope = this
        options.forEach { label ->
            customItem(
                buttonGroupContent = {
                    val interactionSource = remember { MutableInteractionSource() }
                    with(groupScope) {
                        SegmentedPill(
                            label = label,
                            checked = label == selected,
                            onCheckedChange = { checked -> if (checked && label != selected) onSelect(label) },
                            interactionSource = interactionSource,
                            modifier =
                                Modifier
                                    .animateWidth(interactionSource, SegmentedSqueezeCompression)
                                    .width(itemWidth),
                        )
                    }
                },
                menuContent = {},
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SegmentedPill(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    // Use ToggleButton directly instead of ButtonGroup.toggleableItem: the latter reserves an icon
    // slot and asymmetric 16/24dp padding, which squeezed longer CJK labels into an off-centre
    // overflow. ToggleButton's default shapes keep the M3 Expressive full/small/medium morph while
    // centring the label cleanly in each equal-width pill.
    ToggleButton(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.height(40.dp),
        enabled = enabled,
        colors =
            ToggleButtonDefaults.colors(
                checkedContainerColor = MaterialTheme.colorScheme.primary,
                checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        contentPadding = PaddingValues(horizontal = 4.dp),
        interactionSource = interactionSource,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
        )
    }
}

@Composable
fun PlaybackWave(
    progress: Float,
    modifier: Modifier = Modifier,
    amplitude: Float = 2.5f,
) {
    LinearWavyProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier,
        amplitude = { amplitude },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressivePlayButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 88.dp,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val reduceMotion = LocalReduceMotion.current
    // Expressive fast spatial press response (0.96 with 0.6/800 spring); state layer stays Material.
    val shapeProgress by
        animateFloatAsState(
            targetValue = if (isPlaying) 1f else 0f,
            animationSpec =
                if (reduceMotion) {
                    tween(0)
                } else {
                    spring(dampingRatio = 0.62f, stiffness = 420f)
                },
            label = "play-shape-morph",
        )
    val shape = rememberMorphShape(shapeProgress, MaterialShapes.Circle, MaterialShapes.Cookie4Sided)
    Surface(
        onClick = onClick,
        modifier = modifier.size(size).expressivePressScale(interactionSource).semantics { role = Role.Button },
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        interactionSource = interactionSource,
        tonalElevation = 1.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = isPlaying,
                label = "play-pause-icon",
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playing) "暂停" else "播放",
                    modifier = Modifier.size(size * 0.46f),
                )
            }
        }
    }
}

/**
 * Icon-only control with a MaterialShape container. Keeps 48dp+ touch targets while making
 * secondary controls read as irregular cut-out pieces instead of uniform circles.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ShapedIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = ExpressiveShapes.chip(contentDescription).toExpressiveShape(),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    iconSize: Dp = 22.dp,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.expressivePressScale(interactionSource, enabled).semantics(mergeDescendants = true) { role = Role.Button },
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        interactionSource = interactionSource,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(13.dp)
                        .clip(ExpressiveShapes.marker(title).toExpressiveShape())
                        .background(MaterialTheme.colorScheme.primary),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
        }
        if (actionLabel != null && onAction != null) {
            FilledTonalButton(
                onClick = onAction,
                contentPadding =
                    androidx.compose.foundation.layout
                        .PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrackRow(
    track: TrackUi,
    modifier: Modifier = Modifier,
    containerModifier: Modifier = Modifier,
    index: Int? = null,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    localPlaylistId: String? = null,
    localTrackOrder: List<String> = emptyList(),
    onlinePlaylistId: Long? = null,
) {
    val clickModifier =
        if (onClick != null) {
            Modifier.clickable(onClick = onClick)
        } else {
            Modifier
        }
    val trackCoverShape = ExpressiveShapes.trackCover(track.key).toExpressiveShape()
    // Adaptive rounded rect for the row highlight: a Slanted polygon stretched to 300–900dp
    // collapses into an ugly skewed band. The MaterialShapes language stays in the morphing
    // playback glyph and the shaped cover thumb inside the row.
    val selectedShape = ExpressiveShapes.selectedRowBackgroundShape
    val titleColor =
        if (isCurrent) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    val supportingColor =
        if (isCurrent) {
            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.74f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .then(containerModifier)
                .then(
                    if (isCurrent) {
                        Modifier.clip(selectedShape).background(MaterialTheme.colorScheme.primaryContainer)
                    } else {
                        Modifier
                    },
                ).heightIn(min = 64.dp)
                .then(clickModifier)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null) {
            Box(Modifier.width(34.dp), contentAlignment = Alignment.CenterStart) {
                if (isCurrent) {
                    PlaybackShapeGlyph(
                        isPlaying = isPlaying,
                        modifier = Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.primary,
                        contentDescription = if (isPlaying) "正在播放" else "当前曲目",
                    )
                } else {
                    Text(
                        text = (index + 1).toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        SongCover(
            url = track.coverUrl,
            platformId = track.platformId,
            modifier = Modifier.size(52.dp),
            shape = trackCoverShape,
            edgeDp = 256,
        )
        Spacer(Modifier.width(AppSpacing.sm))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = titleColor,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text =
                    buildList {
                        // 不可用提示放在最前，避免超长歌手/专辑把它挤出单行省略范围。
                        if (track.unavailable) add("文件不可用")
                        addAll(listOf(track.artist, track.album).filter { it.isNotBlank() }.distinct())
                    }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = supportingColor,
            )
        }
        if (trailing != null) {
            trailing()
        } else {
            Text(
                text = track.durationText,
                style = MaterialTheme.typography.labelMedium,
                color = supportingColor,
                modifier = Modifier.padding(start = AppSpacing.xs),
            )
        }
        // 「更多」按钮完全由 TrackActionRegistry 的贡献决定：没有动作或没有弹层入口时不占位。
        val actionLauncher = LocalTrackActionLauncher.current
        val actionContext =
            TrackActionContext(
                track = track,
                localPlaylistId = localPlaylistId,
                orderedTrackKeys = localTrackOrder,
                onlinePlaylistId = onlinePlaylistId,
            )
        val rowActions =
            if (actionLauncher != null) {
                LocalExpressiveRegistries.current.trackActions.actionsFor(actionContext)
            } else {
                emptyList()
            }
        if (rowActions.isNotEmpty() && actionLauncher != null) {
            IconButton(
                onClick = { actionLauncher(actionContext) },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "更多操作：${track.title}",
                    tint = supportingColor,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlaylistCard(
    playlist: PlaylistUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitleOverride: String? = null,
    badges: List<BadgeSpec> = emptyList(),
) {
    val coverShape = playlistCoverShapeFor(playlist.stableKey).toExpressiveShape()
    Column(
        modifier = modifier.clickable(onClick = onClick).padding(horizontal = 2.dp).padding(bottom = AppSpacing.xs),
    ) {
        CoverArt(
            url = playlist.coverUrl,
            contentDescription = "${playlist.title} 封面",
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            shape = coverShape,
            edgeDp = 512,
        )
        Spacer(Modifier.height(AppSpacing.sm))
        Text(
            text = playlist.title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface,
        )
        val supporting = subtitleOverride ?: playlist.subtitle
        if (supporting.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = supporting,
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.2.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (badges.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            ExpressiveBadgeRow(specs = badges)
        }
    }
}

/** Amount of chroma removed from [PageTitle]'s subtitle so it recedes behind the display title. */
private const val HEADER_SUBTITLE_DESATURATION = 0.65f

/**
 * Blends [this] toward its own neutral channel brightness. Luminance stays almost unchanged, so
 * the subtitle keeps its contrast against the surface while no longer competing with the headline.
 */
private fun Color.desaturated(amount: Float): Color {
    val neutral = 0.2126f * red + 0.7152f * green + 0.0722f * blue
    return Color(
        red = red + (neutral - red) * amount,
        green = green + (neutral - green) * amount,
        blue = blue + (neutral - blue) * amount,
        alpha = alpha,
    )
}

/**
 * Tonal MaterialShape action used at the trailing edge of [PageTitle] across the top-level tabs.
 * Shared here so Home, Discover, Library and Profile keep the same size, spacing and state layer;
 * callers pass a morphing MaterialShape silhouette (rerolled on app entry / track changes).
 */
@Composable
fun PageHeaderAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    shape: Shape = ExpressiveShapes.chip(contentDescription).toExpressiveShape(),
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        colors =
            IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(22.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PageTitle(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = AppSpacing.md, vertical = AppSpacing.xs),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmallEmphasized.copy(letterSpacing = (-0.4).sp),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(letterSpacing = 0.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.desaturated(HEADER_SUBTITLE_DESATURATION),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (actions != null) {
            Spacer(Modifier.width(AppSpacing.xs))
            Row(
                modifier = Modifier.padding(top = 4.dp),
                // FilledTonalIconButton reserves a 48dp touch slot around its 40dp visual. Keep the
                // slots adjacent so the visible shapes sit 8dp apart instead of crowding each
                // other; the right control stays anchored at the same trailing edge.
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailTopBar(
    title: String,
    onBack: () -> Unit,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
            }
        },
        actions = { actions?.invoke(this) },
        // AppShell already applies host safe-drawing insets (including the status bar). Applying
        // TopAppBar's default windowInsets here adds the status bar a second time on devices where
        // the host forwards insets via absolute padding, leaving a blank strip above every detail page.
        windowInsets = WindowInsets(0, 0, 0, 0),
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingBlock(
    label: String = "正在加载",
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(AppSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
    ) {
        Box(
            modifier =
                Modifier
                    .size(76.dp)
                    .clip(ExpressiveShapes.badgeShape.toExpressiveShape())
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
            contentAlignment = Alignment.Center,
        ) {
            ContainedLoadingIndicator(modifier = Modifier.size(48.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ErrorBlock(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "暂时没加载出来",
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(AppSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        Box(
            modifier =
                Modifier
                    .size(72.dp)
                    .clip(MaterialShapes.SoftBurst.toShape())
                    .background(MaterialTheme.colorScheme.errorContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(title, style = MaterialTheme.typography.titleLargeEmphasized, textAlign = TextAlign.Center)
        Text(
            message.ifBlank { "请检查网络后重试。" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(AppSpacing.xs))
        FilledTonalButton(onClick = onRetry) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("重试")
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EmptyBlock(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(AppSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        Box(
            modifier =
                Modifier
                    .size(84.dp)
                    .clip(ExpressiveShapes.badgeShape.toExpressiveShape())
                    .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(Modifier.height(AppSpacing.xs))
        Text(title, style = MaterialTheme.typography.titleLargeEmphasized, textAlign = TextAlign.Center)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(AppSpacing.xs))
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LightPill(
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val shape = ExpressiveShapes.chip(text).toExpressiveShape()
    val base =
        modifier
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = base,
    )
}

fun playModeIcon(mode: PlayModeUi): ImageVector =
    when (mode) {
        PlayModeUi.Sequential -> Icons.Rounded.PlaylistPlay
        PlayModeUi.LoopAll -> Icons.Rounded.Repeat
        PlayModeUi.RepeatOne -> Icons.Rounded.RepeatOne
        PlayModeUi.Shuffle -> Icons.Rounded.Shuffle
    }
