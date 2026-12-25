package com.asmusic.expressive.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.min

class CoverMeteorStateTest {
    @Test
    fun chargingEmitsMoreParticlesAsChargeGrows() =
        runBlocking {
            val state = CoverMeteorState()
            state.updateCoverBounds(centerInRoot = Offset(500f, 500f), radiusPx = 300f)
            state.updateOverlayOrigin(Offset.Zero)

            state.beginCharge()
            state.setCharge(0f)
            state.step(0.05f)
            val earlyCount = state.particles.size

            state.setCharge(1f)
            repeat(20) { state.step(0.05f) }

            assertTrue("expected charge to emit particles", state.particles.isNotEmpty())
            assertTrue("expected more particles at full charge, early=$earlyCount", state.particles.size > earlyCount)
            assertTrue("particles should stay capped", state.particles.size <= 220)
            assertTrue(state.simulationRunning)
        }

    @Test
    fun burstCreatesShockwavesAndStopsAfterParticlesFade() =
        runBlocking {
            val state = CoverMeteorState()
            state.updateCoverBounds(centerInRoot = Offset(600f, 400f), radiusPx = 240f)
            state.updateOverlayOrigin(Offset.Zero)
            state.beginCharge()
            state.setCharge(1f)

            state.triggerBurst()

            assertFalse(state.active)
            assertEquals(2, state.shockwaves.size)
            assertEquals(88, state.particles.count { it.isBurst })
            assertTrue(state.simulationRunning)

            repeat(80) { state.step(0.05f) }
            assertTrue("particles should expire", state.particles.isEmpty())
            assertTrue("shockwaves should expire", state.shockwaves.isEmpty())
            assertFalse("simulation should stop once all effects fade", state.simulationRunning)
        }

    @Test
    fun resetClearsChargeAndParticles() =
        runBlocking {
            val state = CoverMeteorState()
            state.updateCoverBounds(centerInRoot = Offset(100f, 100f), radiusPx = 80f)
            state.beginCharge()
            state.setCharge(0.8f)
            state.step(0.05f)
            state.triggerBurst()

            state.reset()

            assertFalse(state.active)
            assertFalse(state.simulationRunning)
            assertEquals(0f, state.charge.value, 0.0001f)
            assertEquals(0f, state.punch.value, 0.0001f)
            assertTrue(state.particles.isEmpty())
            assertTrue(state.shockwaves.isEmpty())
        }

    @Test
    fun burstWithoutCoverBoundsDoesNotSpawnEffects() =
        runBlocking {
            val state = CoverMeteorState()
            state.triggerBurst()

            assertTrue(state.particles.isEmpty())
            assertTrue(state.shockwaves.isEmpty())
        }

    @Test
    fun meteorColorsFollowThemeHuesWithBrightAndDarkTones() {
        val colors =
            meteorColors(
                primary = Color(0xFF3B5A9A),
                secondary = Color(0xFF5B6B7A),
                tertiary = Color(0xFF6B5B7B),
            )

        assertTrue("expected theme primary/secondary/tertiary tones, got $colors", colors.size >= 9)
        assertEquals(colors.size, colors.toSet().size)
        assertTrue(colors.all { it.alpha == 1f })
        val vividCount = colors.count { maxOf(it.red, it.green, it.blue) - minOf(it.red, it.green, it.blue) > 0.12f }
        assertTrue("expected most meteor colors to carry theme saturation, got $colors", vividCount >= colors.size - 1)
        val luminances = colors.map { it.luminance() }
        assertTrue(
            "expected clear bright/dark range, got ${luminances.min()}..${luminances.max()}",
            luminances.max() - luminances.min() > 0.35f,
        )
        val primaryHue = Color(0xFF3B5A9A).testHue()
        val themeHues = listOf(primaryHue, Color(0xFF5B6B7A).testHue(), Color(0xFF6B5B7B).testHue())
        assertTrue(
            "meteor hues should stay on theme roles",
            colors.all { color -> themeHues.any { themeHue -> hueDistance(color.testHue(), themeHue) < 8f } },
        )
    }

    private fun Color.testHue(): Float {
        val max = maxOf(red, green, blue)
        val min = minOf(red, green, blue)
        val delta = max - min
        if (delta == 0f) return 0f
        val hue =
            when (max) {
                red -> 60f * (((green - blue) / delta) % 6f)
                green -> 60f * (((blue - red) / delta) + 2f)
                else -> 60f * (((red - green) / delta) + 4f)
            }
        return if (hue < 0f) hue + 360f else hue
    }

    private fun hueDistance(
        a: Float,
        b: Float,
    ): Float {
        val diff = abs(a - b) % 360f
        return min(diff, 360f - diff)
    }
}
