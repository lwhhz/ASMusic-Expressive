package com.kyant.backdrop.catalog.appstore.music

/**
 * Budget and key-normalization rules for AMLL lyric lookups. A single lookup (direct
 * TTML probe -> index lookup -> raw TTML probe) is capped by [TOTAL_BUDGET_MS] so an
 * unavailable mirror cannot block the lyrics page for over a minute.
 */
object AmllLookupPolicy {
    const val TOTAL_BUDGET_MS = 7_000L
    const val DIRECT_STAGE_MS = 2_000L
    const val INDEX_STAGE_MS = 2_500L
    const val RAW_STAGE_MS = 2_500L
    const val BUCKET_COUNT = 64

    fun normalize(value: String): String = value.lowercase().filter { it.isLetterOrDigit() }

    fun bucketOf(
        key: String,
        buckets: Int = BUCKET_COUNT,
    ): Int {
        val count = if (buckets <= 0) 1 else buckets
        val remainder = key.hashCode() % count
        return if (remainder < 0) remainder + count else remainder
    }

    fun stageDeadline(
        overallDeadline: Long,
        now: Long,
        stageMs: Long,
    ): Long = minOf(overallDeadline, now + stageMs.coerceAtLeast(0L))

    fun remaining(
        deadline: Long,
        now: Long,
    ): Long = (deadline - now).coerceAtLeast(0L)
}
