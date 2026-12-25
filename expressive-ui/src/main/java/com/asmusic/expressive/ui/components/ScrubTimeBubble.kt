package com.asmusic.expressive.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.screens.formatTime

/**
 * Shared scrubbing time bubble used by the mini dock and the player page's playback capsule.
 *
 * The shape is a static MaterialShape picked once per long press (callers reroll it before the
 * bubble appears) so it never morphs while the finger drags. MaterialShapes are authored on a
 * 1:1 square grid, so the bubble surface is always square: the silhouette is only ever scaled
 * uniformly, never stretched or squashed to fit a wide/tall box. The elapsed time is the hero
 * line with the total duration underneath, both centred inside the carved silhouette.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScrubTimeBubble(
    positionMs: Long,
    durationMs: Long,
    shape: Shape,
    modifier: Modifier = Modifier,
    size: Dp = 112.dp,
) {
    // Follow the theme's primary role, matching the shadowless dock/capsule family: a deep
    // theme colour in light themes and its dark tonal container counterpart in dark themes.
    val darkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val containerColor =
        if (darkTheme) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.primary
    val contentColor =
        if (darkTheme) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onPrimary
    // Bright theme accent stroke so the floating shape stays legible over covers and page
    // content without needing any shadow or opaque backing.
    val outlineColor =
        if (darkTheme) {
            MaterialTheme.colorScheme.primary
        } else {
            lerp(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, 0.36f)
        }
    Surface(
        // Keep the 1:1 MaterialShape exact inside height-constrained parents such as the 80dp
        // dock or the playback capsule. Callers that animate the bubble also measure its
        // AnimatedVisibility layer with full size so scale/fade layers never clip the silhouette.
        modifier = modifier.requiredSize(size).testTag("scrub-time-bubble"),
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(2.dp, outlineColor),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = formatTime(positionMs),
                style = MaterialTheme.typography.titleLargeEmphasized.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = "总长 ${formatTime(durationMs)}",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = LocalContentColor.current.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
    }
}
