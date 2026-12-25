package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.AmllFontFamilyPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class AmllFontFamilyPolicyTest {
    @Test
    fun allEightFontFamiliesAreAllowed() {
        assertEquals(0, AmllFontFamilyPolicy.MIN_INDEX)
        assertEquals(7, AmllFontFamilyPolicy.MAX_INDEX)
        for (index in 0..7) {
            assertEquals(index, AmllFontFamilyPolicy.clamp(index))
        }
    }

    @Test
    fun outOfRangeValuesClampToSupportedBounds() {
        assertEquals(0, AmllFontFamilyPolicy.clamp(-3))
        assertEquals(7, AmllFontFamilyPolicy.clamp(8))
        assertEquals(7, AmllFontFamilyPolicy.clamp(99))
    }
}
