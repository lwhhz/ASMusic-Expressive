package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicLoadErrorKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NeteaseErrorClassifierTest {
    @Test
    fun httpCodesMapToLoginAndRiskControl() {
        assertEquals(
            MusicLoadErrorKind.LoginRequired,
            NeteaseErrorClassifier.classify(401, null)?.kind,
        )
        assertEquals(
            MusicLoadErrorKind.RiskControl,
            NeteaseErrorClassifier.classify(429, null)?.kind,
        )
        assertEquals(
            MusicLoadErrorKind.Unknown,
            NeteaseErrorClassifier.classify(500, null)?.kind,
        )
        assertNull(NeteaseErrorClassifier.classify(200, 200))
    }

    @Test
    fun neteaseBodyCodesOverrideHttp200() {
        assertEquals(
            MusicLoadErrorKind.LoginRequired,
            NeteaseErrorClassifier.classify(200, 301)?.kind,
        )
        assertEquals(
            MusicLoadErrorKind.RiskControl,
            NeteaseErrorClassifier.classify(200, -460)?.kind,
        )
        assertEquals(
            MusicLoadErrorKind.Unknown,
            NeteaseErrorClassifier.classify(200, -999, "接口异常")?.kind,
        )
        assertEquals("接口异常", NeteaseErrorClassifier.classify(200, -999, "接口异常")?.message)
    }

    @Test
    fun networkFailureIsExplicit() {
        val error = NeteaseErrorClassifier.network()
        assertEquals(MusicLoadErrorKind.Network, error.kind)
        assertEquals("网络不可用，请检查网络后重试", error.message)
    }
}
