package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.AudioQuality
import com.kyant.backdrop.catalog.appstore.music.SongQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 音质选择策略：网络默认档位、手动覆盖优先级、请求档位不可播时的降级与权限提示。
 */
class QualityPolicyTest {
    private fun q(
        quality: AudioQuality,
        playable: Boolean = true,
    ) = SongQuality(quality = quality, playable = playable)

    @Test
    fun defaultLevelFollowsNetwork() {
        assertEquals("lossless", QualityPolicy.defaultLevel(true, "lossless", "exhigh"))
        assertEquals("exhigh", QualityPolicy.defaultLevel(false, "lossless", "exhigh"))
    }

    @Test
    fun targetLevelOverrideBeatsNetworkDefault() {
        assertEquals("hires", QualityPolicy.targetLevel("hires", true, "lossless", "exhigh"))
        assertEquals("lossless", QualityPolicy.targetLevel(null, true, "lossless", "exhigh"))
        assertEquals("standard", QualityPolicy.targetLevel(null, false, "lossless", "standard"))
    }

    @Test
    fun emptyQualitiesReturnsNullWithoutAlert() {
        assertEquals(null to false, QualityPolicy.choose(emptyList(), "lossless"))
    }

    @Test
    fun playableTargetIsChosenDirectly() {
        val list = listOf(q(AudioQuality.Standard), q(AudioQuality.Higher), q(AudioQuality.Exhigh))
        val (picked, blocked) = QualityPolicy.choose(list, "higher")

        assertEquals(AudioQuality.Higher, picked?.quality)
        assertFalse(blocked)
    }

    @Test
    fun unplayableTargetFallsBackToBestLowerPlayableAndFlagsBlocked() {
        val list =
            listOf(
                q(AudioQuality.Standard),
                q(AudioQuality.Higher),
                q(AudioQuality.Exhigh),
                q(AudioQuality.Lossless, playable = false),
            )
        val (picked, blocked) = QualityPolicy.choose(list, "lossless")

        assertEquals(AudioQuality.Exhigh, picked?.quality)
        assertTrue(blocked)
    }

    @Test
    fun missingTargetPicksHighestPlayableNotAboveRequested() {
        val list =
            listOf(
                q(AudioQuality.Standard),
                q(AudioQuality.Exhigh, playable = false),
                q(AudioQuality.Higher),
                q(AudioQuality.Lossless),
            )
        val (picked, blocked) = QualityPolicy.choose(list, "exhigh")

        assertEquals(AudioQuality.Higher, picked?.quality)
        // 请求的 exhigh 档位存在但被账号权限拦截，需要提示
        assertTrue(blocked)
    }

    @Test
    fun missingTargetWithOnlyHigherPlayableStillFallsBackToBestPlayable() {
        val list = listOf(q(AudioQuality.Lossless), q(AudioQuality.Hires))
        val (picked, blocked) = QualityPolicy.choose(list, "standard")

        assertEquals(AudioQuality.Hires, picked?.quality)
        assertFalse(blocked)
    }

    @Test
    fun allUnplayableReturnsNull() {
        val list = listOf(q(AudioQuality.Standard, playable = false), q(AudioQuality.Higher, playable = false))

        assertEquals(null to false, QualityPolicy.choose(list, "lossless"))

        val (picked, blocked) = QualityPolicy.choose(list, "higher")
        assertNull(picked)
        assertTrue(blocked)
    }
}
