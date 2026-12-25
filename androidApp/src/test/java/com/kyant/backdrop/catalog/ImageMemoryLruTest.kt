package com.kyant.backdrop.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageMemoryLruTest {
    @Test
    fun evictionAboveEntryLimitKeepsNewestAndDoesNotThrow() {
        val cache =
            ImageMemoryLru<Int>(
                sizeOf = { it.toLong() },
                shouldEvict = { entries, _ -> entries > 3 },
            )
        cache.put("a", 2)
        cache.put("b", 2)
        cache.put("c", 2)
        cache.put("d", 2)

        assertNull(cache.get("a"))
        assertEquals(listOf("b", "c", "d"), cache.keysOldestFirst())
        assertEquals(6L, cache.bytes())

        // Reading b refreshes it; the next insert must evict c (the new eldest), not b.
        assertEquals(2, cache.get("b"))
        cache.put("e", 2)
        assertNull(cache.get("c"))
        assertEquals(listOf("d", "b", "e"), cache.keysOldestFirst())
        assertEquals(6L, cache.bytes())
    }

    @Test
    fun byteLimitEvictsMultipleEntriesAndDropsOversizedValue() {
        val cache =
            ImageMemoryLru<Int>(
                sizeOf = { it.toLong() },
                shouldEvict = { _, bytes -> bytes > 10L },
            )
        cache.put("a", 4)
        cache.put("b", 4)
        cache.put("c", 4)

        assertNull(cache.get("a"))
        assertEquals(listOf("b", "c"), cache.keysOldestFirst())
        assertEquals(8L, cache.bytes())

        // A single value larger than the whole budget must not stay cached or leave stale bytes.
        cache.put("huge", 12)
        assertNull(cache.get("huge"))
        assertEquals(emptyList<String>(), cache.keysOldestFirst())
        assertEquals(0L, cache.bytes())
    }

    @Test
    fun replacingExistingKeyUpdatesBytesWithoutLeaking() {
        val cache =
            ImageMemoryLru<Int>(
                sizeOf = { it.toLong() },
                shouldEvict = { _, bytes -> bytes > 100L },
            )
        cache.put("a", 5)
        cache.put("a", 7)

        assertEquals(7, cache.get("a"))
        assertEquals(1, cache.size())
        assertEquals(7L, cache.bytes())
    }
}
