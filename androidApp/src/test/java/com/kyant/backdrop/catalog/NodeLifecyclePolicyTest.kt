package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.NodeLifecyclePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeLifecyclePolicyTest {
    @Test fun neverStartsReleaseWithoutAUseTimestamp() {
        assertFalse(NodeLifecyclePolicy.isIdle(nowElapsedMs = 10_000_000L, lastUsedElapsedMs = 0L))
    }

    @Test fun staysAliveBeforeFiveMinuteTimeout() {
        val last = 1_000L
        assertFalse(
            NodeLifecyclePolicy.isIdle(
                nowElapsedMs = last + NodeLifecyclePolicy.IDLE_TIMEOUT_MS - 1L,
                lastUsedElapsedMs = last,
            ),
        )
    }

    @Test fun releasesAtAndAfterFiveMinuteTimeout() {
        val last = 1_000L
        assertTrue(
            NodeLifecyclePolicy.isIdle(
                nowElapsedMs = last + NodeLifecyclePolicy.IDLE_TIMEOUT_MS,
                lastUsedElapsedMs = last,
            ),
        )
        assertTrue(
            NodeLifecyclePolicy.isIdle(
                nowElapsedMs = last + NodeLifecyclePolicy.IDLE_TIMEOUT_MS + 30_000L,
                lastUsedElapsedMs = last,
            ),
        )
        assertEquals(300_000L, NodeLifecyclePolicy.IDLE_TIMEOUT_MS)
    }
}
