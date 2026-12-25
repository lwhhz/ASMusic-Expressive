package com.asmusic.expressive.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.asmusic.expressive.ui.design.PlayerSheetState
import com.asmusic.expressive.ui.screens.PlayerScreen

/**
 * Full-screen container transform for the phone player. A single progress drives:
 * - the surface geometry: mini-bar rect + asymmetric 28/12dp corners + dock color at 0,
 *   full-screen rect + square corners + player surface color at 1;
 * - the player content clipped to the same growing container, fading/scaling in over the
 *   [0.38, 0.88] stretch so the dock silhouette first grows, then the page materialises.
 */
@Composable
internal fun PlayerSheetOverlay(
    controller: AppController,
    state: AppUiState,
    sheet: PlayerSheetState,
    miniBarBounds: Rect?,
    modifier: Modifier = Modifier,
) {
    val baseSurface = MaterialTheme.colorScheme.surface
    var playerSurfaceColor by remember { mutableStateOf(baseSurface) }
    val darkTheme = baseSurface.luminance() < 0.5f
    val barColor =
        if (darkTheme) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.primary
        }
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                // Keep hit-testing on the top overlay so the app underneath never receives taps,
                // while still letting the player's own controls and swipe gestures see events.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent()
                        }
                    }
                },
    ) {
        val travelPx = with(LocalDensity.current) { maxHeight.toPx() }
        Box(
            Modifier.fillMaxSize().drawBehind {
                val p = sheet.progress.coerceIn(0f, 1f)
                val path = sheetContainerPath(p, miniBarBounds, size)
                drawPath(path, lerp(barColor, playerSurfaceColor, p))
            },
        )
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val p = sheet.progress.coerceIn(0f, 1f)
                        if (p <= 0.001f) return@drawWithContent
                        clipPath(sheetContainerPath(p, miniBarBounds, size)) {
                            this@drawWithContent.drawContent()
                        }
                    }.graphicsLayer {
                        val p = sheet.progress.coerceIn(0f, 1f)
                        val contentP = ((p - 0.38f) / 0.5f).coerceIn(0f, 1f)
                        val eased = contentP * contentP * (3f - 2f * contentP)
                        alpha = eased
                        val s = 0.94f + 0.06f * eased
                        scaleX = s
                        scaleY = s
                    },
        ) {
            PlayerScreen(
                controller = controller,
                state = state,
                sheet = sheet,
                sheetTravelPx = travelPx,
                onSurfaceColorChange = { playerSurfaceColor = it },
            )
        }
    }
}

internal data class SheetCornerRadii(
    val topLeft: Float,
    val topRight: Float,
    val bottomRight: Float,
    val bottomLeft: Float,
)

/**
 * Corner radii of the expanding sheet container, in pixels. Both bottom corners follow the mini
 * player bar's small bottom radius (12dp) so the animation start lines up with the docked bar.
 */
internal fun sheetCornerRadiiPx(
    progress: Float,
    density: Density,
): SheetCornerRadii {
    val p = progress.coerceIn(0f, 1f)
    return with(density) {
        val topCorner = lerp(28.dp.toPx(), 0f, p)
        val bottomCorner = lerp(12.dp.toPx(), 0f, p)
        SheetCornerRadii(
            topLeft = topCorner,
            topRight = topCorner,
            bottomRight = bottomCorner,
            bottomLeft = bottomCorner,
        )
    }
}

private fun Density.sheetContainerPath(
    progress: Float,
    miniBarBounds: Rect?,
    size: Size,
): Path {
    val p = progress.coerceIn(0f, 1f)
    val bounds = miniBarBounds ?: Rect(0f, size.height, size.width, size.height)
    val left = lerp(bounds.left, 0f, p)
    val top = lerp(bounds.top, 0f, p)
    val right = lerp(bounds.right, size.width, p)
    val bottom = lerp(bounds.bottom, size.height, p)
    val radii = sheetCornerRadiiPx(p, this)
    return Path().apply {
        addRoundRect(
            RoundRect(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                topLeftCornerRadius = CornerRadius(radii.topLeft),
                topRightCornerRadius = CornerRadius(radii.topRight),
                bottomRightCornerRadius = CornerRadius(radii.bottomRight),
                bottomLeftCornerRadius = CornerRadius(radii.bottomLeft),
            ),
        )
    }
}
