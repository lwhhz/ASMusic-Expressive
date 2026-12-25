package com.asmusic.expressive.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.asmusic.expressive.ui.design.ExpressiveShapes
import org.junit.Assert.assertEquals
import org.junit.Test

class ExpressivePlayerSheetShapeTest {
    @Test
    fun sheetStartCornersMatchMiniPlayerBarShape() {
        val density = Density(3f)
        val outline =
            ExpressiveShapes.playerBarShape.createOutline(
                size = Size(984f, 240f),
                layoutDirection = LayoutDirection.Ltr,
                density = density,
            )
        val bar = (outline as Outline.Rounded).roundRect
        val start = sheetCornerRadiiPx(progress = 0f, density = density)
        assertEquals("topLeft", bar.topLeftCornerRadius.x, start.topLeft, 0.01f)
        assertEquals("topRight", bar.topRightCornerRadius.x, start.topRight, 0.01f)
        assertEquals("bottomRight", bar.bottomRightCornerRadius.x, start.bottomRight, 0.01f)
        assertEquals("bottomLeft", bar.bottomLeftCornerRadius.x, start.bottomLeft, 0.01f)
        assertEquals("bottom corners use the mini player's small radius", 12f * 3f, start.bottomLeft, 0.01f)
        assertEquals("bottom corners stay symmetric", start.bottomLeft, start.bottomRight, 0.01f)
    }

    @Test
    fun sheetCornersFlattenAsTheSheetOpens() {
        val density = Density(3f)
        val half = sheetCornerRadiiPx(progress = 0.5f, density = density)
        assertEquals(14f * 3f, half.topLeft, 0.01f)
        assertEquals(6f * 3f, half.bottomLeft, 0.01f)
        val open = sheetCornerRadiiPx(progress = 1f, density = density)
        assertEquals(0f, open.topLeft, 0.01f)
        assertEquals(0f, open.bottomLeft, 0.01f)
        val clamped = sheetCornerRadiiPx(progress = 2f, density = density)
        assertEquals(0f, clamped.bottomLeft, 0.01f)
    }
}
