package com.asmusic.expressive.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon

/**
 * Experiment: role-based MaterialShapes curation for the Expressive front end.
 *
 * The pools deliberately mix scalloped cookies, arches, slanted slabs and puffy diamonds so
 * adjacent covers/widgets feel irregular and hand-cut while staying readable as photo masks.
 * Every pick is deterministic on a stable key, so a song keeps the same silhouette in the
 * track list, the mini player and the full player.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
object ExpressiveShapes {
    /** Medium-concavity shapes that crop cover artwork without swallowing its subject. */
    val coverPool: List<RoundedPolygon> =
        listOf(
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Cookie12Sided,
            MaterialShapes.Puffy,
            MaterialShapes.PuffyDiamond,
            MaterialShapes.Slanted,
            MaterialShapes.Bun,
            MaterialShapes.Arch,
        )

    /** Slightly gentler set used for small covers where deep cut-outs would erase detail. */
    val smallCoverPool: List<RoundedPolygon> =
        listOf(
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Cookie12Sided,
            MaterialShapes.PuffyDiamond,
            MaterialShapes.Slanted,
        )

    /** Soft scalloped shapes for people/avatars; close enough to a circle to keep faces legible. */
    val avatarPool: List<RoundedPolygon> =
        listOf(
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Cookie12Sided,
            MaterialShapes.Cookie7Sided,
            MaterialShapes.Cookie6Sided,
        )

    /** Small punctuation marks used next to headings and labels. */
    val markerPool: List<RoundedPolygon> =
        listOf(
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.SoftBurst,
            MaterialShapes.Sunny,
            MaterialShapes.Slanted,
            MaterialShapes.Flower,
        )

    /** Irregular container silhouettes for cards and panel widgets. */
    val cardPool: List<RoundedPolygon> =
        listOf(
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Cookie12Sided,
            MaterialShapes.Puffy,
            MaterialShapes.Bun,
            MaterialShapes.Cookie6Sided,
        )

    /** Chips, tags and compact icon buttons. */
    val chipPool: List<RoundedPolygon> =
        listOf(
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Puffy,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.Slanted,
            MaterialShapes.Cookie9Sided,
        )

    /** Shapes for the player's giant previous/next buttons; rerolled randomly on each track change. */
    val skipShapePool: List<RoundedPolygon> =
        listOf(
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.Cookie7Sided,
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Cookie12Sided,
            MaterialShapes.PuffyDiamond,
            MaterialShapes.Slanted,
            MaterialShapes.Sunny,
        )

    /** Pickable silhouettes for the full-player cover (auto uses [trackCover]). */
    val playerCoverPool: List<RoundedPolygon> =
        listOf(
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.Cookie7Sided,
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Cookie12Sided,
            MaterialShapes.PuffyDiamond,
            MaterialShapes.Slanted,
            MaterialShapes.Sunny,
        )

    /** Pickable silhouettes for the scrubbing time bubbles (static per long press, never morphed). */
    val bubblePool: List<RoundedPolygon> =
        listOf(
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.Cookie7Sided,
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Cookie12Sided,
            MaterialShapes.PuffyDiamond,
            MaterialShapes.Slanted,
            MaterialShapes.Sunny,
        )

    /** Decorative halos placed behind hero artwork. */
    val haloPool: List<RoundedPolygon> =
        listOf(
            MaterialShapes.SoftBurst,
            MaterialShapes.Clover4Leaf,
            MaterialShapes.Flower,
            MaterialShapes.Sunny,
        )

    val selectedRowShape: RoundedPolygon = MaterialShapes.Slanted

    val badgeShape: RoundedPolygon = MaterialShapes.Cookie9Sided

    /**
     * Asymmetric rounded containers for text-heavy or interactive cards.
     *
     * MaterialShapes polygons cut their corners deeply; when stretched across wide cards they
     * also clip hit-testing for controls that sit near an edge (a play button in a bottom-left
     * corner stops receiving taps). These asymmetric squircles keep the bold, uneven silhouette
     * while guaranteeing a safe rectangle for text and controls at every window size.
     */
    private val containerShapes: List<Shape> =
        listOf(
            RoundedCornerShape(topStart = 32.dp, topEnd = 12.dp, bottomEnd = 32.dp, bottomStart = 12.dp),
            RoundedCornerShape(topStart = 12.dp, topEnd = 32.dp, bottomEnd = 12.dp, bottomStart = 32.dp),
            RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomEnd = 10.dp, bottomStart = 24.dp),
            RoundedCornerShape(topStart = 18.dp, topEnd = 10.dp, bottomEnd = 32.dp, bottomStart = 32.dp),
        )

    /** Dock bar silhouette: large top shoulders with both lower corners tucked in. */
    val playerBarShape: Shape =
        RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomEnd = 12.dp, bottomStart = 12.dp)

    /**
     * Floating navigation bar silhouette: the inverse of [playerBarShape], with restrained top
     * shoulders and the familiar large rounded base so it reads as a floating sibling of the dock.
     */
    val floatingNavigationBarShape: Shape =
        RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomEnd = 28.dp, bottomStart = 28.dp)

    /**
     * Adaptive rounded rectangles for wide, size-varying surfaces where a MaterialShape polygon
     * would get stretched out of proportion:
     * - hero cover bands on the home cards (aspect ratio varies from phone to wide window)
     * - the selected track row (one row can be 300dp or 900dp wide)
     *
     * Radius follows the shorter edge, then clamps into a readable band. Wide surfaces settle
     * on a calm rounded rectangle while square/tall ones keep softer corners. MaterialShapes
     * stay in the composition as small stickers, glyphs and artwork masks instead of being
     * stretched across the whole surface.
     */
    val heroMediaShape: Shape =
        AdaptiveRoundedRectShape(fraction = 0.24f, minRadius = 18.dp, maxRadius = 28.dp)

    val selectedRowBackgroundShape: Shape =
        AdaptiveRoundedRectShape(fraction = 0.24f, minRadius = 14.dp, maxRadius = 22.dp)

    fun container(key: String): Shape {
        val hash = "container::$key".hashCode()
        return containerShapes[((hash % containerShapes.size) + containerShapes.size) % containerShapes.size]
    }

    fun trackCover(key: String): RoundedPolygon = pick(smallCoverPool, key, "track-cover")

    fun playlistCover(key: String): RoundedPolygon = pick(coverPool, key, "playlist-cover")

    fun avatar(key: String): RoundedPolygon = pick(avatarPool, key, "avatar")

    fun marker(key: String): RoundedPolygon = pick(markerPool, key, "marker")

    fun card(key: String): RoundedPolygon = pick(cardPool, key, "card")

    fun chip(key: String): RoundedPolygon = pick(chipPool, key, "chip")

    fun halo(key: String): RoundedPolygon = pick(haloPool, key, "halo")

    fun randomBubbleShape(
        exclude: RoundedPolygon? = null,
        random: kotlin.random.Random = kotlin.random.Random.Default,
    ): RoundedPolygon = randomFrom(bubblePool, exclude, random)

    fun randomChipShape(
        exclude: RoundedPolygon? = null,
        random: kotlin.random.Random = kotlin.random.Random.Default,
    ): RoundedPolygon = randomFrom(chipPool, exclude, random)

    fun chipPair(
        exclude: Pair<RoundedPolygon, RoundedPolygon>? = null,
        random: kotlin.random.Random = kotlin.random.Random.Default,
    ): Pair<RoundedPolygon, RoundedPolygon> = randomPairFrom(chipPool, exclude, random)

    fun skipPair(
        exclude: Pair<RoundedPolygon, RoundedPolygon>? = null,
        random: kotlin.random.Random = kotlin.random.Random.Default,
    ): Pair<RoundedPolygon, RoundedPolygon> = randomPairFrom(skipShapePool, exclude, random)

    private fun randomFrom(
        pool: List<RoundedPolygon>,
        exclude: RoundedPolygon?,
        random: kotlin.random.Random,
    ): RoundedPolygon {
        val candidates = pool.filter { it != exclude }.ifEmpty { pool }
        return candidates[random.nextInt(candidates.size)]
    }

    private fun randomPairFrom(
        pool: List<RoundedPolygon>,
        exclude: Pair<RoundedPolygon, RoundedPolygon>?,
        random: kotlin.random.Random,
    ): Pair<RoundedPolygon, RoundedPolygon> {
        val firstCandidates = pool.filter { it != exclude?.first }.ifEmpty { pool }
        val first = firstCandidates[random.nextInt(firstCandidates.size)]
        val secondCandidates =
            pool.filter { it != first && it != exclude?.second }.ifEmpty { pool.filter { it != first } }
        val second = secondCandidates[random.nextInt(secondCandidates.size)]
        return first to second
    }

    private fun pick(
        pool: List<RoundedPolygon>,
        key: String,
        salt: String,
    ): RoundedPolygon {
        val hash = "$salt::$key".hashCode()
        val index = ((hash % pool.size) + pool.size) % pool.size
        return pool[index]
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RoundedPolygon.toExpressiveShape(): Shape = this.toShape()

/**
 * Rounded rectangle whose corner radius adapts to the laid-out size instead of stretching
 * with the container. The radius is `min(width, height) * fraction`, clamped between
 * [minRadius] and [maxRadius], so a wide band stays a rounded rectangle rather than turning
 * into a squashed arch or slab.
 */
class AdaptiveRoundedRectShape(
    private val fraction: Float,
    private val minRadius: Dp,
    private val maxRadius: Dp,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val minPx = density.run { minRadius.toPx() }
        val maxPx = density.run { maxRadius.toPx() }
        val radius =
            (minOf(size.width, size.height) * fraction.coerceIn(0f, 0.5f))
                .coerceIn(minPx, maxPx)
                .coerceAtMost(minOf(size.width, size.height) / 2f)
        return Outline.Rounded(
            RoundRect(
                rect = Rect(0f, 0f, size.width, size.height),
                cornerRadius = CornerRadius(radius, radius),
            ),
        )
    }
}

/**
 * Compose [Shape] that follows a [Morph] at [progress] (0 = first polygon, 1 = second).
 * Used for play/pause state changes and other small widgets where shape communicates state.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
class MorphShape(
    private val morph: Morph,
    private val progress: Float,
) : Shape {
    private var cachedSize: Size? = null
    private var cachedPath: Path? = null

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val cached = cachedPath
        if (cached != null && cachedSize == size) return Outline.Generic(cached)
        val path = Path()
        morph.toPath(progress.coerceIn(0f, 1f), path)
        path.transform(Matrix().apply { scale(size.width, size.height) })
        cachedSize = size
        cachedPath = path
        return Outline.Generic(path)
    }
}

@Composable
fun rememberMorphShape(
    progress: Float,
    from: RoundedPolygon,
    to: RoundedPolygon,
): Shape {
    val morph = remember(from, to) { Morph(from, to) }
    return remember(morph, progress) { MorphShape(morph, progress) }
}

/**
 * Shapes a target polygon with the native AndroidX [Morph] + Compose spring animation whenever
 * [target] changes. Passing a different polygon morphs from the previous target to the new one;
 * reduce-motion jumps straight to the target. The spring comes from the active Material motion
 * scheme (Expressive spatial spring by default, Standard when motion is reduced).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberMorphingShape(
    target: RoundedPolygon,
    reduceMotion: Boolean,
): Shape {
    val from = remember { mutableStateOf(target) }
    val to = remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(target, reduceMotion) {
        if (target == to.value) return@LaunchedEffect
        if (reduceMotion) {
            from.value = target
            to.value = target
            progress.snapTo(1f)
        } else {
            from.value = to.value
            to.value = target
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spatialSpec,
            )
        }
    }
    // At rest use the same cached-outline Shape that MaterialShapes.toShape produces; building
    // a Morph and re-evaluating its path on every draw is wasted work for the common case.
    val settledShape = target.toExpressiveShape()
    val settled = to.value == target && progress.value >= 1f
    if (settled) return settledShape
    val morph = remember(from.value, to.value) { Morph(from.value, to.value) }
    return remember(morph, progress.value) { MorphShape(morph, progress.value) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun rememberMorphingRandomPair(
    trigger: Any?,
    reduceMotion: Boolean,
    initial: () -> Pair<RoundedPolygon, RoundedPolygon>,
    reroll: (Pair<RoundedPolygon, RoundedPolygon>) -> Pair<RoundedPolygon, RoundedPolygon>,
): Pair<Shape, Shape> {
    var shapes by remember { mutableStateOf(initial()) }
    var lastTrigger by remember { mutableStateOf(trigger) }
    LaunchedEffect(trigger) {
        if (trigger != lastTrigger) {
            lastTrigger = trigger
            shapes = reroll(shapes)
        }
    }
    return rememberMorphingShape(shapes.first, reduceMotion) to
        rememberMorphingShape(shapes.second, reduceMotion)
}

/**
 * A single compact MaterialShape that picks a new random silhouette whenever [trigger] changes
 * (for example the app foreground-entry epoch) and morphs between them via the framework
 * [Morph] + Material motion scheme spring. Reduce-motion jumps straight to the new silhouette.
 */
@Composable
fun rememberMorphingRandomChipShape(
    trigger: Any?,
    reduceMotion: Boolean,
): Shape {
    var shape by remember { mutableStateOf(ExpressiveShapes.randomChipShape()) }
    var lastTrigger by remember { mutableStateOf(trigger) }
    LaunchedEffect(trigger) {
        if (trigger != lastTrigger) {
            lastTrigger = trigger
            shape = ExpressiveShapes.randomChipShape(exclude = shape)
        }
    }
    return rememberMorphingShape(shape, reduceMotion)
}

/**
 * A pair of distinct compact MaterialShapes that rerolls to another distinct pair whenever
 * [trigger] changes (app foreground entry or track changes), morphing through the official
 * [Morph] path and Material spatial spring. Each slot avoids repeating its own previous shape.
 */
@Composable
fun rememberMorphingRandomChipPair(
    trigger: Any?,
    reduceMotion: Boolean,
): Pair<Shape, Shape> =
    rememberMorphingRandomPair(
        trigger = trigger,
        reduceMotion = reduceMotion,
        initial = { ExpressiveShapes.chipPair() },
        reroll = { ExpressiveShapes.chipPair(exclude = it) },
    )

/**
 * Random previous/next MaterialShapes pair that rerolls whenever [trackKey] changes, while
 * morphing from the previous pair through [rememberMorphingShape]. Skips the outgoing pair so a
 * skip never lands on the exact same silhouette twice in a row.
 */
@Composable
fun rememberMorphingSkipPair(
    trackKey: String,
    reduceMotion: Boolean,
): Pair<Shape, Shape> =
    rememberMorphingRandomPair(
        trigger = trackKey,
        reduceMotion = reduceMotion,
        initial = { ExpressiveShapes.skipPair() },
        reroll = { ExpressiveShapes.skipPair(exclude = it) },
    )

/**
 * Animated "now playing" glyph: a small MaterialShape that morphs between a circle and a cookie
 * while the track is playing, and rests as a static shape when paused or motion is reduced.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlaybackShapeGlyph(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    color: Color = Color.Unspecified,
    contentDescription: String? = null,
) {
    val reduceMotion = LocalReduceMotion.current
    val animate = isPlaying && !reduceMotion
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie4Sided) }
    val transition = rememberInfiniteTransition(label = "playback-shape-glyph")
    val loopProgress by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 1_650, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "glyph-morph",
        )
    val spin by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 6_400, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "glyph-spin",
        )
    val progress =
        when {
            animate -> loopProgress
            isPlaying -> 1f
            else -> 0.35f
        }
    val rotation = if (animate) spin else 0f
    val tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.primary else color
    val path = remember { Path() }
    Canvas(
        modifier =
            modifier
                .size(size)
                .graphicsLayer { rotationZ = rotation }
                .semantics { contentDescription?.let { this.contentDescription = it } },
    ) {
        path.rewind()
        morph.toPath(progress, path)
        scale(scaleX = this.size.width, scaleY = this.size.height, pivot = Offset.Zero) {
            drawPath(path = path, color = tint)
        }
    }
}
