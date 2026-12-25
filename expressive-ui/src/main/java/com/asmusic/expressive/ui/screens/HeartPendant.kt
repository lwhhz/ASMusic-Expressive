@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.design.LocalReduceMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val PENDANT_REST_LENGTH_DP = 44f
private const val PENDANT_GRAVITY_DP = 1450f
private const val PENDANT_STIFFNESS = 95f
private const val PENDANT_DAMPING = 1.9f
private const val PENDANT_MAX_LAUNCH_VELOCITY_DP = 2400f
private const val PENDANT_BADGE_SIZE_DP = 34f
private const val PENDANT_BADGE_RADIUS_DP = PENDANT_BADGE_SIZE_DP / 2f
private const val PENDANT_TOUCH_SIZE_DP = 48f
private const val PENDANT_PREVIEW_HOLD_MS = 220L
private const val PENDANT_RETRACT_BASE_MS = 120f
private const val PENDANT_RETRACT_SCALE_MS = 240f

/**
 * A small physical 2D pendant hanging from the top edge of a top-level page, between the page
 * centerline and the left header action. The point mass is pulled by gravity and an elastic rope
 * constraint; dragging directly moves it and adds momentum on release. Pulling the rope beyond
 * half the available page height fires [onPullOpen] with haptic feedback and the pendant's
 * current downward velocity. A short drag never peeks the page; holding the pendant for a moment
 * unlocks [previewContent] with the 0..1 pull progress, and the rope's top endpoint rides on the
 * bottom edge of that peeking page instead of staying pinned to the top edge.
 */
@Composable
internal fun HeartPendantOverlay(
    onPullOpen: (initialVelocityDp: Float, previewProgress: Float) -> Unit,
    modifier: Modifier = Modifier,
    previewBottomInset: Dp = 0.dp,
    previewContent: (@Composable (Float) -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val widthDp = maxWidth.value
        val heightDp = maxHeight.value
        val triggerDistanceDp = (heightDp * 0.5f).coerceAtLeast(PENDANT_REST_LENGTH_DP + 24f)
        val anchorXDp = (widthDp * 0.75f - 50f).coerceIn(widthDp * 0.5f + 24f, (widthDp - 24f).coerceAtLeast(24f))
        val anchorYDp = 0f
        val equilibriumYDp = anchorYDp + PENDANT_REST_LENGTH_DP + PENDANT_GRAVITY_DP / PENDANT_STIFFNESS

        var posX by remember(anchorXDp) { mutableFloatStateOf(anchorXDp) }
        var posY by remember(anchorXDp) { mutableFloatStateOf(equilibriumYDp) }
        var velX by remember(anchorXDp) { mutableFloatStateOf(0f) }
        var velY by remember(anchorXDp) { mutableFloatStateOf(0f) }
        var dragging by remember(anchorXDp) { mutableStateOf(false) }
        var simulationActive by remember(anchorXDp) { mutableStateOf(false) }
        var dragTriggered by remember(anchorXDp) { mutableStateOf(false) }
        var pullProgress by remember(anchorXDp) { mutableFloatStateOf(0f) }
        var previewUnlocked by remember(anchorXDp) { mutableStateOf(false) }
        var retracting by remember(anchorXDp) { mutableStateOf(false) }
        var retractStartFraction by remember(anchorXDp) { mutableFloatStateOf(0f) }
        var retractFraction by remember(anchorXDp) { mutableFloatStateOf(0f) }
        val previewPageHeight = heartModePageHeight(heightDp.dp, previewBottomInset)
        val maxPreviewPeekDp = heartModeMaxPeekDp(previewPageHeight)
        val dragPeekFraction = if (dragging && previewUnlocked) heartPagePeekFraction(pullProgress) else 0f
        val previewPeekFraction =
            when {
                dragging -> dragPeekFraction
                retracting -> retractFraction
                else -> 0f
            }
        val previewBottomYDp = maxPreviewPeekDp.value * previewPeekFraction

        val density = LocalDensity.current
        val densityScale = density.density
        val reduceMotion = LocalReduceMotion.current
        val damping = if (reduceMotion) 12f else PENDANT_DAMPING
        val haptics = LocalHapticFeedback.current
        val currentOnPullOpen by rememberUpdatedState(onPullOpen)
        val ropeIdleColor = MaterialTheme.colorScheme.onSurfaceVariant
        val ropeActiveColor = MaterialTheme.colorScheme.primary
        val badgeContainer = MaterialTheme.colorScheme.primary
        val badgeContent = MaterialTheme.colorScheme.onPrimary
        val badgeShape = MaterialShapes.SoftBurst.toShape()
        val halfTouchPx = with(density) { (PENDANT_TOUCH_SIZE_DP / 2f).dp.toPx() }
        val badgeSize = PENDANT_BADGE_SIZE_DP.dp
        val equilibriumDistanceDp = equilibriumYDp - anchorYDp
        val triggerSpanDp = (triggerDistanceDp - equilibriumDistanceDp).coerceAtLeast(1f)

        fun progressFor(dist: Float): Float = ((dist - equilibriumDistanceDp) / triggerSpanDp).coerceIn(0f, 1f)

        fun resetToRest() {
            posX = anchorXDp
            posY = equilibriumYDp
            velX = 0f
            velY = 0f
        }

        fun startRetract() {
            val startFraction = if (previewUnlocked) heartPagePeekFraction(pullProgress) else 0f
            previewUnlocked = false
            pullProgress = 0f
            if (startFraction > 0.001f) {
                retractStartFraction = startFraction
                retractFraction = startFraction
                retracting = true
            } else {
                retracting = false
                retractFraction = 0f
            }
        }

        fun finishDrag() {
            dragging = false
            if (dragTriggered) {
                previewUnlocked = false
                pullProgress = 0f
                retracting = false
                retractFraction = 0f
                resetToRest()
            } else {
                startRetract()
            }
            simulationActive = true
        }

        LaunchedEffect(dragging, simulationActive, anchorXDp, equilibriumYDp, damping) {
            if (dragging || !simulationActive) return@LaunchedEffect
            var lastNanos = 0L
            while (isActive) {
                var dt = 0f
                withFrameNanos { now ->
                    if (lastNanos != 0L) {
                        dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 1f / 30f)
                    }
                    lastNanos = now
                }
                if (dt > 0f) {
                    val steps = ceil(dt / 0.008f).toInt().coerceAtLeast(1)
                    val stepDt = dt / steps
                    repeat(steps) {
                        val dx = anchorXDp - posX
                        val dy = anchorYDp - posY
                        val dist = hypot(dx, dy)
                        var ax = 0f
                        var ay = PENDANT_GRAVITY_DP
                        if (dist > PENDANT_REST_LENGTH_DP && dist > 0.0001f) {
                            val pull = (dist - PENDANT_REST_LENGTH_DP) * PENDANT_STIFFNESS
                            ax += dx / dist * pull
                            ay += dy / dist * pull
                        }
                        ax -= velX * damping
                        ay -= velY * damping
                        velX += ax * stepDt
                        velY += ay * stepDt
                        posX += velX * stepDt
                        posY += velY * stepDt
                    }
                    val atEquilibrium =
                        abs(posX - anchorXDp) < 0.12f &&
                            abs(posY - equilibriumYDp) < 0.12f &&
                            abs(velX) < 0.8f &&
                            abs(velY) < 0.8f
                    if (atEquilibrium) {
                        resetToRest()
                        simulationActive = false
                    }
                }
            }
        }

        LaunchedEffect(dragging) {
            if (!dragging) {
                previewUnlocked = false
                return@LaunchedEffect
            }
            delay(PENDANT_PREVIEW_HOLD_MS)
            previewUnlocked = true
        }

        LaunchedEffect(retracting, anchorXDp) {
            if (!retracting) return@LaunchedEffect
            val startFraction = retractStartFraction
            val durationMs =
                (PENDANT_RETRACT_BASE_MS + PENDANT_RETRACT_SCALE_MS * startFraction).coerceAtLeast(1f)
            var startNanos = 0L
            withFrameNanos { startNanos = it }
            while (isActive) {
                var nowNanos = 0L
                withFrameNanos { nowNanos = it }
                val elapsedMs = (nowNanos - startNanos) / 1_000_000f
                val t = (elapsedMs / durationMs).coerceIn(0f, 1f)
                // Accelerate from rest back to the top edge: remaining = start * (1 - t^2).
                retractFraction = startFraction * (1f - t * t)
                if (t >= 1f) {
                    retractFraction = 0f
                    retracting = false
                    break
                }
            }
        }

        previewContent?.let { content ->
            if (previewPeekFraction > 0.001f) content(previewPeekFraction)
        }

        Canvas(Modifier.fillMaxSize()) {
            // While the page peeks out from the top edge, the rope is tied to the page's bottom
            // edge; otherwise the anchor sits at the top of the page.
            val anchor = Offset(anchorXDp * densityScale, previewBottomYDp * densityScale)
            val bob = Offset(posX * densityScale, posY * densityScale)
            val dx = bob.x - anchor.x
            val dy = bob.y - anchor.y
            val distPx = hypot(dx, dy)
            val restPx = PENDANT_REST_LENGTH_DP * densityScale
            val triggerPx = triggerDistanceDp * densityScale
            val stretchProgress = ((distPx - restPx) / (triggerPx - restPx).coerceAtLeast(1f)).coerceIn(0f, 1f)
            val slack = (restPx - distPx).coerceAtLeast(0f)
            val dir = if (distPx > 0.001f) Offset(dx / distPx, dy / distPx) else Offset(0f, 1f)
            val perp = Offset(-dir.y, dir.x)
            val curve = (slack * 0.55f).coerceAtMost(20.dp.toPx())
            val mid = Offset((anchor.x + bob.x) / 2f, (anchor.y + bob.y) / 2f)
            val control = Offset(mid.x + perp.x * curve, mid.y + perp.y * curve)
            val path =
                Path().apply {
                    moveTo(anchor.x, anchor.y)
                    quadraticTo(control.x, control.y, bob.x, bob.y)
                }
            val ropeColor = lerp(ropeIdleColor.copy(alpha = 0.55f), ropeActiveColor, stretchProgress)
            val ropeWidth = 2.2.dp.toPx() * (1f - 0.28f * stretchProgress)
            drawPath(
                path = path,
                color = ropeColor,
                style = Stroke(width = ropeWidth, cap = StrokeCap.Round),
            )
        }

        Box(
            modifier =
                Modifier
                    .offset {
                        IntOffset(
                            (posX * densityScale - halfTouchPx).roundToInt(),
                            (posY * densityScale - halfTouchPx).roundToInt(),
                        )
                    }.size(PENDANT_TOUCH_SIZE_DP.dp)
                    .semantics {
                        role = Role.Button
                        contentDescription = "心动模式挂件"
                        onClick(label = "打开心动模式") {
                            currentOnPullOpen(0f, 0f)
                            true
                        }
                    }.pointerInput(anchorXDp, widthDp, heightDp, triggerDistanceDp, densityScale) {
                        var lastDragTimeNanos = 0L
                        detectDragGestures(
                            onDragStart = {
                                lastDragTimeNanos = System.nanoTime()
                                dragTriggered = false
                                dragging = true
                                simulationActive = false
                                velX = 0f
                                velY = 0f
                                pullProgress = 0f
                                previewUnlocked = false
                                retracting = false
                                retractFraction = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val dxDp = dragAmount.x / densityScale
                                val dyDp = dragAmount.y / densityScale
                                val now = System.nanoTime()
                                val dt = ((now - lastDragTimeNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                                lastDragTimeNanos = now
                                val instVx = (dxDp / dt).coerceIn(-1800f, 1800f)
                                val instVy = (dyDp / dt).coerceIn(-1800f, 1800f)
                                velX = velX * 0.35f + instVx * 0.65f
                                velY = velY * 0.35f + instVy * 0.65f
                                val maxXDp = (widthDp - PENDANT_BADGE_RADIUS_DP).coerceAtLeast(PENDANT_BADGE_RADIUS_DP)
                                val maxYDp = (heightDp - PENDANT_BADGE_RADIUS_DP).coerceAtLeast(PENDANT_BADGE_RADIUS_DP)
                                posX = (posX + dxDp).coerceIn(PENDANT_BADGE_RADIUS_DP, maxXDp)
                                posY = (posY + dyDp).coerceIn(PENDANT_BADGE_RADIUS_DP, maxYDp)
                                val dist = hypot(posX - anchorXDp, posY - anchorYDp)
                                val progress = progressFor(dist)
                                if (!dragTriggered && progress != pullProgress) {
                                    pullProgress = progress
                                }
                                if (!dragTriggered && dist >= triggerDistanceDp) {
                                    dragTriggered = true
                                    val launchVelocity = velY.coerceIn(0f, PENDANT_MAX_LAUNCH_VELOCITY_DP)
                                    val startPreview = if (previewUnlocked) progress else 0f
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnPullOpen(launchVelocity, startPreview)
                                }
                            },
                            onDragEnd = {
                                finishDrag()
                            },
                            onDragCancel = {
                                finishDrag()
                            },
                        )
                    },
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier =
                    Modifier.size(badgeSize).graphicsLayer {
                        val dx = posX - anchorXDp
                        val dy = (posY - previewBottomYDp).coerceAtLeast(1f)
                        val swingDegrees = Math.toDegrees(atan2(dx, dy).toDouble()).toFloat()
                        rotationZ = (swingDegrees * 0.28f).coerceIn(-24f, 24f)
                        val ropeLength = hypot(dx, dy)
                        val stretch = progressFor(ropeLength)
                        val badgeScale = 1f + 0.07f * stretch
                        scaleX = badgeScale
                        scaleY = badgeScale
                    },
                shape = badgeShape,
                color = badgeContainer,
                contentColor = badgeContent,
                // SoftBurst is strongly concave; let RenderThread tessellate its elevation shadow
                // here and native Skia can spin for seconds on the real GPU (seen as startup ANR).
                // The badge stays flat like the Material 3 Expressive shape palette.
                shadowElevation = 0.dp,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}
