package com.asmusic.expressive.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.luminance
import com.asmusic.expressive.ui.design.coverDerivedColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverColorSchemeTest {
    @Test
    fun derivesLightAndDarkSchemesFromCoverPalette() {
        val palette = listOf(0xFFD32F2F.toInt(), 0xFF4CAF50.toInt(), 0xFF1E88E5.toInt())

        val light = lightColorScheme()
        val derivedLight = coverDerivedColorScheme(light, palette)
        assertNotNull(derivedLight)
        derivedLight!!
        assertNotEquals(light.primary, derivedLight.primary)
        assertEquals(light.error, derivedLight.error)
        assertEquals(light.onSurface, derivedLight.onSurface)
        assertTrue("light primary should stay dark on light surfaces", derivedLight.primary.luminance() < 0.5f)

        val dark = darkColorScheme()
        val derivedDark = coverDerivedColorScheme(dark, palette)
        assertNotNull(derivedDark)
        derivedDark!!
        assertNotEquals(dark.primary, derivedDark.primary)
        assertTrue("dark surface should stay dark", derivedDark.surface.luminance() < 0.3f)
        assertTrue("dark primary should stay light", derivedDark.primary.luminance() > 0.4f)
    }

    @Test
    fun emptyPaletteFallsBackToNull() {
        assertNull(coverDerivedColorScheme(lightColorScheme(), emptyList()))
    }

    @Test
    fun grayscaleCoverStillDerivesAUsableAccent() {
        val derived = coverDerivedColorScheme(lightColorScheme(), listOf(0xFF808080.toInt(), 0xFF111111.toInt()))
        assertNotNull(derived)
        assertNotEquals(lightColorScheme().primary, derived!!.primary)
    }
}
