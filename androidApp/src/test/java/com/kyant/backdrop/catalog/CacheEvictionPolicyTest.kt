package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.CacheEvictionPolicy
import com.kyant.backdrop.catalog.appstore.music.MemoryImageCachePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CacheEvictionPolicyTest {
    @Test
    fun targetIsNinetyPercentWithHeadroom() {
        assertEquals(900L, CacheEvictionPolicy.targetBytes(1_000L))
        assertEquals(899L, CacheEvictionPolicy.targetBytes(999L))
        assertEquals(0L, CacheEvictionPolicy.targetBytes(0L))
        assertEquals(0L, CacheEvictionPolicy.targetBytes(-10L))
    }

    @Test
    fun evictionOnlyStartsAboveLimit() {
        assertFalse(CacheEvictionPolicy.shouldEvict(1_000L, 1_000L))
        assertTrue(CacheEvictionPolicy.shouldEvict(1_000L, 1_001L))
        assertFalse(CacheEvictionPolicy.shouldEvict(0L, 10L))
    }

    @Test
    fun trackerMovesTouchedKeyToNewestPosition() {
        val tracker = ApproxLruTracker()
        tracker.touch("a", 1L)
        tracker.touch("b", 2L)
        tracker.touch("c", 3L)
        assertEquals(listOf("a", "b", "c"), tracker.snapshotOldestFirst())

        tracker.touch("a", 4L)
        assertEquals(listOf("b", "c", "a"), tracker.snapshotOldestFirst())

        tracker.remove("c")
        assertEquals(listOf("b", "a"), tracker.snapshotOldestFirst())
        assertTrue(tracker.contains("b"))
    }

    @Test
    fun memoryImageCacheEvictsAboveEntryOrByteBoundary() {
        assertFalse(
            MemoryImageCachePolicy.shouldEvict(
                MemoryImageCachePolicy.MAX_ENTRIES,
                MemoryImageCachePolicy.MAX_BYTES,
            ),
        )
        assertTrue(
            MemoryImageCachePolicy.shouldEvict(
                MemoryImageCachePolicy.MAX_ENTRIES + 1,
                MemoryImageCachePolicy.MAX_BYTES,
            ),
        )
        assertTrue(
            MemoryImageCachePolicy.shouldEvict(
                MemoryImageCachePolicy.MAX_ENTRIES,
                MemoryImageCachePolicy.MAX_BYTES + 1L,
            ),
        )
        assertFalse(MemoryImageCachePolicy.shouldEvict(0, 0L))
    }

    @Test
    fun seededEntriesKeepOldestFirstOrderAndDeduplicate() {
        val tracker = ApproxLruTracker()
        tracker.seed(
            listOf(
                "old" to 10L,
                "middle" to 20L,
                "old" to 30L,
                "new" to 40L,
            ),
        )
        assertEquals(listOf("old", "middle", "new"), tracker.snapshotOldestFirst())
    }
}
