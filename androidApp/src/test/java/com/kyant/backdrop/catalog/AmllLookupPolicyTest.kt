package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.AmllLookupPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmllLookupPolicyTest {
    @Test
    fun normalizeKeepsLettersDigitsAndLowercases() {
        assertEquals("helloworld晴天", AmllLookupPolicy.normalize("Hello, World! 晴天"))
        assertEquals("", AmllLookupPolicy.normalize(" - / "))
    }

    @Test
    fun bucketIsStableAndAlwaysInRange() {
        val keys = listOf("", "a", "polygenelubricants", "晴天", "12345", "\u0000\uFFFF")
        for (key in keys) {
            val first = AmllLookupPolicy.bucketOf(key)
            assertTrue(first in 0 until AmllLookupPolicy.BUCKET_COUNT)
            assertEquals(first, AmllLookupPolicy.bucketOf(key))
            assertTrue(AmllLookupPolicy.bucketOf(key, 0) == 0)
        }
    }

    @Test
    fun stagesFitInsideFiveToEightSecondBudget() {
        assertTrue(AmllLookupPolicy.TOTAL_BUDGET_MS in 5_000L..8_000L)
        val stages =
            AmllLookupPolicy.DIRECT_STAGE_MS +
                AmllLookupPolicy.INDEX_STAGE_MS +
                AmllLookupPolicy.RAW_STAGE_MS
        assertTrue(stages <= AmllLookupPolicy.TOTAL_BUDGET_MS)
        assertEquals(1_000L, AmllLookupPolicy.stageDeadline(1_000L, 500L, 800L))
        assertEquals(1_300L, AmllLookupPolicy.stageDeadline(5_000L, 500L, 800L))
        assertEquals(0L, AmllLookupPolicy.remaining(1_000L, 2_000L))
    }
}
