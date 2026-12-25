package com.asmusic.expressive.ui.design

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity

/**
 * Safe-drawing insets (in pixels) supplied by the host Activity.
 *
 * Compose's own [WindowInsets.safeDrawing] is backed by an insets holder cached on the ComposeView.
 * On some devices (observed on ColorOS / Android 17) that cache stops receiving updates after a
 * configuration-change rotation while the Activity handles `orientation|screenSize` itself: the
 * previous orientation's display-cutout inset stays applied, squeezing the UI after rotating from
 * landscape back to portrait. The host listens to the content view's window insets directly and
 * forwards fresh values through [LocalExpressiveSafeDrawingInsets]; `null` keeps the Compose default
 * so previews and tests keep working unchanged.
 */
data class ExpressiveSafeDrawingInsets(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    companion object {
        val None = ExpressiveSafeDrawingInsets(left = 0, top = 0, right = 0, bottom = 0)
    }
}

val LocalExpressiveSafeDrawingInsets = compositionLocalOf<ExpressiveSafeDrawingInsets?> { null }

/**
 * Applies the host-provided safe-drawing insets (physical left/top/right/bottom, not mirrored in
 * RTL) or falls back to Compose's [WindowInsets.safeDrawing] when no host value is available.
 */
@Composable
fun Modifier.expressiveSafeDrawingPadding(): Modifier {
    val insets = LocalExpressiveSafeDrawingInsets.current
    if (insets == null) return windowInsetsPadding(WindowInsets.safeDrawing)
    val density = LocalDensity.current
    return absolutePadding(
        left = with(density) { insets.left.toDp() },
        top = with(density) { insets.top.toDp() },
        right = with(density) { insets.right.toDp() },
        bottom = with(density) { insets.bottom.toDp() },
    )
}
