package com.asmusic.expressive.ui.design

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveRoundedRectShapeTest {
    private val density = Density(density = 3f, fontScale = 1f)
    private val shape = AdaptiveRoundedRectShape(fraction = 0.24f, minRadius = 18.dp, maxRadius = 28.dp)

    private fun radiusFor(
        widthPx: Float,
        heightPx: Float,
    ): Float {
        val outline =
            shape.createOutline(
                size = Size(widthPx, heightPx),
                layoutDirection = LayoutDirection.Ltr,
                density = density,
            )
        return (outline as Outline.Rounded).roundRect.topLeftCornerRadius.x
    }

    @Test
    fun wideBandRadiusDependsOnHeightInsteadOfStretching() {
        // 112dp tall card band at two window widths: the radius must stay identical.
        val narrow = radiusFor(widthPx = 900f, heightPx = 336f)
        val wide = radiusFor(widthPx = 1800f, heightPx = 336f)
        assertEquals(narrow, wide, 0.01f)
        // 336px * 0.24 = 80.64px, below the 28dp (84px) clamp.
        assertEquals(80.64f, narrow, 0.01f)
    }

    @Test
    fun radiusIsClampedIntoReadableBand() {
        val tall = radiusFor(widthPx = 900f, heightPx = 900f)
        // 900px * 0.24 = 216px gets clamped to 28dp * 3 = 84px.
        assertEquals(84f, tall, 0.01f)

        val squat = radiusFor(widthPx = 800f, heightPx = 120f)
        // 120px * 0.24 = 28.8px gets raised to 18dp * 3 = 54px.
        assertEquals(54f, squat, 0.01f)
    }

    @Test
    fun radiusNeverExceedsHalfTheShorterEdge() {
        val tiny = radiusFor(widthPx = 60f, heightPx = 60f)
        assertTrue(tiny <= 30f)
        assertEquals(30f, tiny, 0.01f)
    }
}
