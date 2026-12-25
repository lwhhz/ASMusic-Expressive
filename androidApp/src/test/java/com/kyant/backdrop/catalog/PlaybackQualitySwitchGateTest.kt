package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.PlaybackQualitySwitchGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackQualitySwitchGateTest {
    @Test
    fun fiveRapidRequestsLeaveOnlyLastGenerationCurrent() {
        val gate = PlaybackQualitySwitchGate()
        val tokens = (1..5).map { gate.begin() }
        assertFalse(gate.isCurrent(tokens[0]))
        assertFalse(gate.isCurrent(tokens[1]))
        assertFalse(gate.isCurrent(tokens[2]))
        assertFalse(gate.isCurrent(tokens[3]))
        assertTrue(gate.isCurrent(tokens[4]))
    }

    @Test
    fun invalidateRejectsInFlightLatestRequest() {
        val gate = PlaybackQualitySwitchGate()
        val token = gate.begin()
        assertTrue(gate.isCurrent(token))
        gate.invalidate()
        assertFalse(gate.isCurrent(token))
    }

    @Test
    fun staleCompletionCannotApplyAfterNewerRequest() {
        val gate = PlaybackQualitySwitchGate()
        val first = gate.begin()
        val second = gate.begin()
        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
    }

    @Test
    fun completedLatestStaysCurrentUntilNextRequest() {
        val gate = PlaybackQualitySwitchGate()
        val token = gate.begin()
        assertTrue(gate.isCurrent(token))
        assertTrue(gate.isCurrent(token))
        val next = gate.begin()
        assertFalse(gate.isCurrent(token))
        assertTrue(gate.isCurrent(next))
    }
}
