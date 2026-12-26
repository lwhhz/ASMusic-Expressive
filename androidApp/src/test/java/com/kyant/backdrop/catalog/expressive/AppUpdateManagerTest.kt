package com.kyant.backdrop.catalog.expressive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AppUpdateManagerTest {
    @Test
    fun newerVersionNameComparesSemanticParts() {
        assertTrue(isNewerVersionName("1.4.2", "1.4.1"))
        assertTrue(isNewerVersionName("v1.5.0", "1.4.9"))
        assertTrue(isNewerVersionName("2.0", "1.9.9"))
        assertFalse(isNewerVersionName("1.4.1", "1.4.1"))
        assertFalse(isNewerVersionName("1.4.0", "1.4.1"))
        assertFalse(isNewerVersionName("1.4.1-preview", "1.4.1"))
        assertFalse(isNewerVersionName("preview", "1.4.1"))
    }

    @Test
    fun cleanUpdateDirectoryRemovesPreviousApkPartAndTempEntriesButKeepsDirectory() {
        val directory = Files.createTempDirectory("explayer-updates-test").toFile()
        try {
            File(directory, "Explayer-1.4.2-arm64.apk").writeText("old apk")
            File(directory, "Explayer-1.4.3-arm64.apk.part").writeText("partial download")
            File(directory, "old.tmp").writeText("junk")
            val nested = File(directory, "stale").apply { mkdirs() }
            File(nested, "leftover").writeText("junk")

            cleanUpdateDirectory(directory)

            assertTrue(directory.exists())
            assertEquals(0, directory.listFiles()?.size ?: -1)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun cleanUpdateDirectoryIsNoOpWhenDirectoryDoesNotExist() {
        val directory = File(Files.createTempDirectory("explayer-updates-missing").toFile(), "not-created")
        try {
            assertFalse(directory.exists())
            cleanUpdateDirectory(directory)
            assertFalse(directory.exists())
        } finally {
            directory.parentFile?.deleteRecursively()
        }
    }
}
