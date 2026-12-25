package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.ArtistBrief
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchResultPolicyTest {
    @Test
    fun failedQqOnlyStaysEmptyAndNeverFallsBackToOtherPlatforms() {
        val requested = mutableListOf<MusicPlatform>()
        val result =
            SearchResultPolicy.mergeOutcomes(
                listOf(PlatformSearchOutcome(MusicPlatform.QQMusic, error = "QQ 搜索失败")),
            ) { parts ->
                requested += parts.map { it.first }
                SearchResults()
            }

        assertEquals(listOf(MusicPlatform.QQMusic), requested)
        assertTrue(result.isEmpty)
        assertEquals(1, result.platformErrors.size)
        assertEquals(MusicPlatform.QQMusic, result.platformErrors.first().platform)
        assertEquals("QQ 搜索失败", result.platformErrors.first().message)
    }

    @Test
    fun partialFailureKeepsSuccessfulResultsAndReportsFailedPlatform() {
        val netease = SearchResults(artists = listOf(ArtistBrief(7L, "测试艺人")))
        val result =
            SearchResultPolicy.mergeOutcomes(
                listOf(
                    PlatformSearchOutcome(MusicPlatform.Netease, netease),
                    PlatformSearchOutcome(MusicPlatform.Kugou, error = "酷狗超时"),
                ),
            ) { parts ->
                SearchResults(artists = parts.flatMap { it.second.artists })
            }

        assertFalse(result.isEmpty)
        assertEquals("测试艺人", result.artists.single().name)
        assertEquals(MusicPlatform.Kugou, result.platformErrors.single().platform)
    }

    @Test
    fun genuineEmptyResultHasNoPlatformError() {
        val result =
            SearchResultPolicy.mergeOutcomes(
                listOf(PlatformSearchOutcome(MusicPlatform.Netease, SearchResults())),
            ) { SearchResults() }

        assertTrue(result.isEmpty)
        assertTrue(result.platformErrors.isEmpty())
    }

    @Test
    fun platformErrorsAreNeverSerializedIntoSearchCache() {
        val source =
            SearchResults(
                platformErrors =
                    listOf(
                        com.kyant.backdrop.catalog.appstore.music.SearchPlatformError(
                            MusicPlatform.QQMusic,
                            "QQ 搜索失败",
                        ),
                    ),
            )
        val restored = searchFromJson(searchToJson(source))
        assertTrue(restored.platformErrors.isEmpty())
    }

    @Test
    fun errorAndTimeoutMessagesIncludePlatformName() {
        assertEquals(
            "QQ 音乐搜索失败，请检查网络后重试",
            SearchResultPolicy.errorMessage(MusicPlatform.QQMusic, null),
        )
        assertEquals(
            "酷狗音乐搜索超时，请稍后重试",
            SearchResultPolicy.timeoutMessage(MusicPlatform.Kugou),
        )
    }
}
