package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** QQ / 酷狗音质档位映射与回退顺序（只向下回退，不越级升档）。 */
class PlatformQualityPolicyTest {
    @Test
    fun standardAndHigherOnlyRequest128() {
        assertEquals(listOf("128"), PlatformQualityPolicy.ladder("standard"))
        assertEquals(listOf("128"), PlatformQualityPolicy.ladder("higher"))
    }

    @Test
    fun exhighRequests320Then128() {
        assertEquals(listOf("320", "128"), PlatformQualityPolicy.ladder("exhigh"))
    }

    @Test
    fun losslessAndHigherTargetsRequestFlac320128() {
        listOf("lossless", "hires", "jyeffect", "sky", "jymaster").forEach { level ->
            assertEquals("target=$level", listOf("flac", "320", "128"), PlatformQualityPolicy.ladder(level))
        }
    }

    @Test
    fun effectiveLevelMapsPlatformQualityBackToAppLevel() {
        assertEquals("standard", PlatformQualityPolicy.effectiveLevel("128"))
        assertEquals("exhigh", PlatformQualityPolicy.effectiveLevel("320"))
        assertEquals("lossless", PlatformQualityPolicy.effectiveLevel("flac"))
        assertEquals("standard", PlatformQualityPolicy.effectiveLevel("m4a"))
    }

    @Test
    fun onlyQqAndKugouUsePlatformQualityPolicy() {
        assertTrue(PlatformQualityPolicy.supports(MusicPlatform.QQMusic))
        assertTrue(PlatformQualityPolicy.supports(MusicPlatform.Kugou))
        assertFalse(PlatformQualityPolicy.supports(MusicPlatform.Netease))
        assertFalse(PlatformQualityPolicy.supports(MusicPlatform.Local))
    }
}
