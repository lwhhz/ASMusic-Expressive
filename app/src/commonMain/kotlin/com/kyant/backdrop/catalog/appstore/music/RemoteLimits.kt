package com.kyant.backdrop.catalog.appstore.music

/** Size/dimension caps shared by all remote image and lyric/index downloads. */
object RemoteLimits {
    const val MAX_IMAGE_BYTES = 5L * 1024L * 1024L
    const val MAX_LYRIC_BYTES = 2L * 1024L * 1024L
    const val MAX_INDEX_BYTES = 20L * 1024L * 1024L
    const val MAX_API_JSON_BYTES = 8L * 1024L * 1024L
    const val MAX_INDEX_LINE_CHARS = 16 * 1024

    /** Reject decompression bombs / absurd dimensions before allocating pixels. */
    const val MAX_IMAGE_EDGE = 8192
    const val MAX_IMAGE_PIXELS = 16_000_000L

    /** Target edge for persisted album-cover JPEGs (matches MusicCache). */
    const val IMAGE_DISK_EDGE = 800

    /** Upper bound for UI-requested decode sizes. */
    const val MAX_DECODE_EDGE = 2048

    fun isAcceptableDimensions(
        width: Int,
        height: Int,
    ): Boolean {
        if (width <= 0 || height <= 0) return false
        if (maxOf(width, height) > MAX_IMAGE_EDGE) return false
        return width.toLong() * height.toLong() <= MAX_IMAGE_PIXELS
    }

    fun sampleSizeFor(
        width: Int,
        height: Int,
        targetEdge: Int,
    ): Int {
        if (width <= 0 || height <= 0) return 1
        val target = targetEdge.coerceIn(32, MAX_DECODE_EDGE)
        var sample = 1
        while (maxOf(width, height) / sample > target) sample *= 2
        return sample
    }
}
