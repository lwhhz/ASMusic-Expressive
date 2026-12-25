package com.asmusic.expressive.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.asmusic.expressive.ui.design.LocalReduceMotion

/**
 * Official Expressive fast-spatial press response used across the player controls.
 *
 * The pressed state settles to 0.96 scale with the expressive fast spatial spring
 * (damping 0.6, stiffness 800) while Material components keep their built-in 10% pressed state
 * layer. Reduced motion snaps instead of animating.
 */
@Composable
fun Modifier.expressivePressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
): Modifier {
    val reduceMotion = LocalReduceMotion.current
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by
        animateFloatAsState(
            targetValue = if (pressed && enabled) pressedScale else 1f,
            animationSpec =
                if (reduceMotion) {
                    snap()
                } else {
                    spring(dampingRatio = 0.6f, stiffness = 800f)
                },
            label = "expressive-press-scale",
        )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Material [IconButton] with the shared Expressive press scale and its default state layer. */
@Composable
fun ExpressiveIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    IconButton(
        onClick = onClick,
        modifier = modifier.expressivePressScale(interactionSource, enabled),
        enabled = enabled,
        interactionSource = interactionSource,
        content = content,
    )
}
