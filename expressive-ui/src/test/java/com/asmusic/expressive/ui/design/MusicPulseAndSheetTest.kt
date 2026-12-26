package com.asmusic.expressive.ui.design

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import com.asmusic.expressive.ui.port.AudioEnergyFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
class MusicPulseAndSheetTest {
    @Test
    fun audioOnsetsDriveIrregularRipplesAndSilenceStaysStill() {
        val state = MusicPulseState()
        state.activate()
        // Quiet ambient bed: never spawns decorative ripples without a musical onset.
        repeat(40) { state.advance(1f / 30f, AudioEnergyFrame(level = 0.18f, bass = 0.15f, mid = 0.20f)) }
        assertEquals(0, state.ripples.size)
        assertEquals(0f, state.onset, 0.02f)

        // Two differently-spaced loud hits followed by sustained quiet: count and timing are
        // driven by the energy jumps, not a fixed beat clock.
        state.advance(1f / 30f, AudioEnergyFrame(level = 0.88f, bass = 0.95f, mid = 0.62f))
        val firstCount = state.ripples.size
        assertTrue("first hit should emit a ripple", firstCount >= 1)
        val first = state.ripples.last()
        assertTrue(first.strength > 0.34f)
        assertEquals(0, first.band)

        repeat(4) { state.advance(1f / 30f, AudioEnergyFrame(level = 0.24f, bass = 0.20f, mid = 0.24f)) }
        state.advance(0.16f, AudioEnergyFrame(level = 0.82f, bass = 0.30f, mid = 0.92f, treble = 0.85f))
        state.advance(1f / 30f, AudioEnergyFrame(level = 0.82f, bass = 0.30f, mid = 0.92f, treble = 0.85f))
        assertTrue("second hit should emit another ripple", state.ripples.size > firstCount)
        assertTrue("mid/vocal hit is tagged differently", state.ripples.last().band != 0)
        assertTrue("no ripple aligns to a fixed timer", state.ripples.last().bornAt - first.bornAt > 0.15f)

        state.deactivate()
        assertFalse(state.active)
        assertTrue(state.ripples.isEmpty())
        assertEquals(0f, state.energy, 0.0001f)
    }

    @Test
    fun loweredThresholdsEmitRippleOnModerateOnset() {
        val state = MusicPulseState()
        state.activate()
        repeat(30) { state.advance(1f / 30f, AudioEnergyFrame(level = 0.18f, bass = 0.15f, mid = 0.20f)) }
        assertEquals(0, state.ripples.size)

        // A modest lift around 0.28 was previously ignored by the 0.34 drive gate.
        state.advance(1f / 30f, AudioEnergyFrame(level = 0.28f, bass = 0.22f, mid = 0.27f))
        assertEquals(1, state.ripples.size)
        assertTrue(state.ripples.last().strength in 0.28f..1f)
    }

    @Test
    fun audioEnergySmoothsAndDecaysToZeroWhenPaused() {
        val state = MusicPulseState()
        state.activate()
        state.advance(1f / 30f, AudioEnergyFrame(level = 0.9f, bass = 0.8f, mid = 0.5f, treble = 0.6f))
        state.advance(1f / 30f, AudioEnergyFrame(level = 0.9f, bass = 0.8f, mid = 0.5f, treble = 0.6f))
        val heldEnergy = state.energy
        val heldBass = state.bass
        assertTrue(heldEnergy > 0f)
        assertTrue(heldBass > 0f)
        repeat(3) { state.advance(1f / 30f, AudioEnergyFrame()) }
        assertTrue("silence should lower energy", state.energy < heldEnergy)
        state.deactivate()
        assertEquals(0f, state.bass, 0.0001f)
    }

    @Test
    fun randomBubbleShapeStaysInPoolAndAvoidsRepeatingPrevious() {
        val first = ExpressiveShapes.randomBubbleShape(random = Random(7))
        assertTrue(first in ExpressiveShapes.bubblePool)
        assertSame(first, ExpressiveShapes.randomBubbleShape(random = Random(7)))
        repeat(20) { index ->
            val next = ExpressiveShapes.randomBubbleShape(exclude = first, random = Random(11 + index))
            assertNotEquals(first, next)
            assertTrue(next in ExpressiveShapes.bubblePool)
        }
    }

    @Test
    fun chipPairDrawsDistinctShapesAndAvoidsPreviousPair() {
        val pool = ExpressiveShapes.chipPool
        val random = Random(20261225)
        var pair = ExpressiveShapes.chipPair(random = random)
        assertTrue(pair.first in pool)
        assertTrue(pair.second in pool)
        assertNotEquals(pair.first, pair.second)

        repeat(24) {
            val previous = pair
            pair = ExpressiveShapes.chipPair(exclude = previous, random = random)
            assertNotEquals(previous.first, pair.first)
            assertNotEquals(previous.second, pair.second)
            assertNotEquals(pair.first, pair.second)
        }
    }

    @Test
    fun randomChipShapeAvoidsPreviousShape() {
        val first = ExpressiveShapes.randomChipShape(random = Random(7))
        assertTrue(first in ExpressiveShapes.chipPool)
        assertSame(first, ExpressiveShapes.randomChipShape(random = Random(7)))
        repeat(20) { index ->
            val next = ExpressiveShapes.randomChipShape(exclude = first, random = Random(11 + index))
            assertNotEquals(first, next)
            assertTrue(next in ExpressiveShapes.chipPool)
        }
    }

    @Test
    fun skipPairDrawsDistinctShapesAndAvoidsPreviousPair() {
        val pool = ExpressiveShapes.skipShapePool
        val random = Random(20261224)
        var pair = ExpressiveShapes.skipPair(random = random)
        assertTrue(pair.first in pool)
        assertTrue(pair.second in pool)
        assertNotEquals(pair.first, pair.second)

        repeat(24) {
            val previous = pair
            pair = ExpressiveShapes.skipPair(exclude = previous, random = random)
            assertNotEquals(previous.first, pair.first)
            assertNotEquals(previous.second, pair.second)
            assertNotEquals(pair.first, pair.second)
        }
    }

    @Test
    fun playerCoverShapeOptionsCoverAutoAndExplicitPolygons() {
        val options = PlayerCoverShapeOption.entries
        assertEquals(9, options.size)
        assertEquals(9, options.map { it.id }.toSet().size)
        assertEquals(PlayerCoverShapeOption.Auto, PlayerCoverShapeOption.fromId("unknown"))

        val auto = PlayerCoverShapeOption.Auto.resolve("track-7")
        assertSame(ExpressiveShapes.trackCover("track-7"), auto)

        val diamond = PlayerCoverShapeOption.fromId("puffy_diamond")
        assertNotNull(diamond.polygon)
        assertSame(diamond.polygon, diamond.resolve("track-7"))
        val explicitCount = options.count { it.polygon != null }
        assertEquals(8, explicitCount)
    }

    @Test
    fun playlistCoverShapeOptionsResolveAutoAndExplicitShapes() {
        val options = PlaylistCoverShapeOption.entries
        assertEquals(9, options.size)
        assertEquals(options.size, options.map { it.id }.toSet().size)
        assertEquals(PlaylistCoverShapeOption.Auto, PlaylistCoverShapeOption.fromId("unknown"))
        assertEquals(PlaylistCoverShapeOption.Auto, PlaylistCoverShapeOption.fromId(null))

        val auto = PlaylistCoverShapeOption.resolve("local:9001", null)
        assertSame(ExpressiveShapes.playlistCover("local:9001"), auto)
        assertEquals(auto, PlaylistCoverShapeOption.resolve("local:9001", "auto"))

        val sunny = PlaylistCoverShapeOption.resolve("local:9001", "sunny")
        assertSame(MaterialShapes.Sunny, sunny)
        assertEquals(8, options.count { it.polygon != null })
        assertEquals(
            PlayerCoverShapeOption.entries.map { it.id }.toSet(),
            options.map { it.id }.toSet(),
        )
    }

    @Test
    fun playerSheetStateDragClampsAndReducedMotionSettlesImmediately() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val sheet = PlayerSheetState(scope)
        assertFalse(sheet.overlayActive)
        assertEquals(0f, sheet.progress, 0.0001f)

        sheet.beginDrag()
        assertTrue(sheet.overlayActive)
        sheet.dragTo(0.4f)
        assertEquals(0.4f, sheet.progress, 0.0001f)
        sheet.dragTo(2f)
        assertEquals(1f, sheet.progress, 0.0001f)
        sheet.dragTo(-1f)
        assertEquals(0f, sheet.progress, 0.0001f)

        sheet.settle(1f, reduceMotion = true)
        assertEquals(1f, sheet.progress, 0.0001f)
        assertTrue(sheet.overlayActive)

        sheet.settle(0f, reduceMotion = true)
        assertEquals(0f, sheet.progress, 0.0001f)
        assertFalse(sheet.overlayActive)

        sheet.snap(0.7f)
        assertEquals(0.7f, sheet.progress, 0.0001f)
        assertTrue(sheet.overlayActive)
    }
}
