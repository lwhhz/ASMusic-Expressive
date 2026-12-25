package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.SearchPlatformError
import com.kyant.backdrop.catalog.appstore.music.SearchResults

/** One platform's result inside aggregated search; [error] is non-null when that platform failed. */
internal data class PlatformSearchOutcome(
    val platform: MusicPlatform,
    val results: SearchResults = SearchResults(),
    val error: String? = null,
)

internal class PlatformSearchException(
    message: String,
) : Exception(message)

/** Pure aggregation rules kept separate from Android networking so they can be tested directly. */
internal object SearchResultPolicy {
    fun mergeOutcomes(
        outcomes: List<PlatformSearchOutcome>,
        merge: (List<Pair<MusicPlatform, SearchResults>>) -> SearchResults,
    ): SearchResults {
        val merged = merge(outcomes.map { it.platform to it.results })
        val errors =
            outcomes.mapNotNull { outcome ->
                outcome.error?.takeIf { it.isNotBlank() }?.let {
                    SearchPlatformError(outcome.platform, it)
                }
            }
        return if (errors.isEmpty()) merged else merged.copy(platformErrors = errors)
    }

    fun errorMessage(
        platform: MusicPlatform,
        throwable: Throwable?,
    ): String {
        val detail = throwable?.message?.takeIf { it.isNotBlank() }
        return detail ?: "${platform.label}搜索失败，请检查网络后重试"
    }

    fun timeoutMessage(platform: MusicPlatform): String = "${platform.label}搜索超时，请稍后重试"
}
