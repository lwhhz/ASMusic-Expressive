package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.design.MusicPulseState
import kotlin.math.pow

/**
 * Theme-colored ripples that follow the cover's silhouette. Each ring is tied to an audio onset
 * emitted by [MusicPulseState]: loud hits spawn larger, brighter, longer-lived ripples; quiet
 * passages stay still instead of pulsing on a fixed beat.
 */
@Composable
internal fun CoverRipple(
    shape: Shape,
    pulse: MusicPulseState?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val primary = scheme.primary
    val tertiary = scheme.tertiary
    Canvas(modifier = modifier) {
        val state = pulse ?: return@Canvas
        if (!state.active) return@Canvas
        val clock = state.clockSeconds
        val ripples = state.ripples
        if (ripples.isEmpty()) return@Canvas
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = Path().apply { addOutline(outline) }
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseStroke = 2.4.dp.toPx()
        for (ripple in ripples) {
            val age = clock - ripple.bornAt
            val phase = (age / ripple.lifetime).coerceIn(0f, 1f)
            if (age < 0f || phase >= 1f) continue
            val eased = 1f - (1f - phase) * (1f - phase)
            val maxScale = 1.28f + 0.30f * ripple.strength
            val scale = 1.015f + (maxScale - 1.015f) * eased
            val alpha =
                ((1f - phase).pow(1.4f) * (0.30f + 0.42f * ripple.strength)).coerceIn(0f, 0.76f)
            if (alpha <= 0.008f) continue
            val color =
                when (ripple.band) {
                    0 -> primary.copy(alpha = alpha)
                    1 -> tertiary.copy(alpha = alpha * 0.9f)
                    else -> tertiary.copy(alpha = alpha * 0.78f)
                }
            val stroke = baseStroke * (0.72f + 0.55f * ripple.strength)
            withTransform({ scale(scaleX = scale, scaleY = scale, pivot = center) }) {
                drawPath(
                    path = path,
                    color = color,
                    style =
                        Stroke(
                            width = stroke / scale,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                )
            }
        }
    }
}
