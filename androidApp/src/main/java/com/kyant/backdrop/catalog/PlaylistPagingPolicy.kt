package com.kyant.backdrop.catalog

/** Shared paging constants/rules for Netease playlist endpoints; pure and directly testable. */
internal object PlaylistPagingPolicy {
    const val PLAYLIST_PAGE_SIZE = 100
    const val TRACK_PAGE_SIZE = 300
    const val SONG_DETAIL_BATCH_SIZE = 300

    fun <T> chunks(
        items: List<T>,
        size: Int = SONG_DETAIL_BATCH_SIZE,
    ): List<List<T>> = if (items.isEmpty()) emptyList() else items.chunked(size)

    /** Continue only when the page was full and made progress (guards servers that ignore offset). */
    fun shouldContinue(
        receivedCount: Int,
        addedNew: Int,
        pageSize: Int,
    ): Boolean = receivedCount >= pageSize && addedNew > 0
}
