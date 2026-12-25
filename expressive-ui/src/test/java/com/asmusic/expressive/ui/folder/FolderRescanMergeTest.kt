package com.asmusic.expressive.ui.folder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderRescanMergeTest {
    private val isFolderDocument: (String) -> Boolean = { it.startsWith("local:content://tree/") }

    @Test
    fun mergeKeepsExistingOrderPreservesForeignKeysAndAppendsNewFiles() {
        val existing =
            listOf(
                "wy:1",
                "local:content://tree/A",
                "wy:2",
                "local:content://tree/B",
                "local:content://tree/C",
            )
        // 扫描顺序：C、D、A；B 已消失。
        val scanned =
            listOf(
                "local:content://tree/C",
                "local:content://tree/D",
                "local:content://tree/A",
            )
        val merged = FolderRescanMergePlanner.merge(existing, scanned, isFolderDocument)

        assertEquals(
            listOf(
                "wy:1",
                "local:content://tree/A",
                "wy:2",
                "local:content://tree/C",
                "local:content://tree/D",
            ),
            merged.orderedKeys,
        )
        assertEquals(listOf("local:content://tree/A", "local:content://tree/C"), merged.keptKeys)
        assertEquals(listOf("local:content://tree/D"), merged.addedKeys)
        assertEquals(listOf("local:content://tree/B"), merged.removedKeys)
    }

    @Test
    fun mergeHandlesAllRemovedAndAllNewFiles() {
        val merged =
            FolderRescanMergePlanner.merge(
                existingKeys = listOf("local:content://tree/A", "local:content://tree/B"),
                scannedKeys = listOf("local:content://tree/C", "local:content://tree/D"),
                isManaged = isFolderDocument,
            )
        assertEquals(listOf("local:content://tree/C", "local:content://tree/D"), merged.orderedKeys)
        assertEquals(emptyList<String>(), merged.keptKeys)
        assertEquals(listOf("local:content://tree/C", "local:content://tree/D"), merged.addedKeys)
        assertEquals(listOf("local:content://tree/A", "local:content://tree/B"), merged.removedKeys)
    }

    @Test
    fun mergeLeavesUnmanagedLocalSongsInPlaceAndDedupesScan() {
        val existing =
            listOf(
                "local:content://media/42",
                "local:content://other-tree/X",
                "local:content://tree/A",
            )
        val scanned =
            listOf(
                "local:content://tree/A",
                "local:content://tree/A",
                "local:content://tree/B",
            )
        val merged = FolderRescanMergePlanner.merge(existing, scanned, isFolderDocument)

        assertEquals(
            listOf(
                "local:content://media/42",
                "local:content://other-tree/X",
                "local:content://tree/A",
                "local:content://tree/B",
            ),
            merged.orderedKeys,
        )
        assertEquals(listOf("local:content://tree/A"), merged.keptKeys)
        assertEquals(listOf("local:content://tree/B"), merged.addedKeys)
        assertTrue(merged.removedKeys.isEmpty())
    }

    @Test
    fun mergeWithEmptyScanRemovesManagedSongsButKeepsForeignOnes() {
        val merged =
            FolderRescanMergePlanner.merge(
                existingKeys = listOf("wy:1", "local:content://tree/A"),
                scannedKeys = emptyList(),
                isManaged = isFolderDocument,
            )
        assertEquals(listOf("wy:1"), merged.orderedKeys)
        assertTrue(merged.keptKeys.isEmpty())
        assertTrue(merged.addedKeys.isEmpty())
        assertEquals(listOf("local:content://tree/A"), merged.removedKeys)
    }
}
