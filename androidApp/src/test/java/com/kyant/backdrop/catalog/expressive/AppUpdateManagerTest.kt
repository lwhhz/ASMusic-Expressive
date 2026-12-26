package com.kyant.backdrop.catalog.expressive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
