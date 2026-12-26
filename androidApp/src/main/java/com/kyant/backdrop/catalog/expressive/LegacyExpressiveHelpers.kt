package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.port.DownloadQualityUi
import com.asmusic.expressive.ui.port.defaultDownloadQualities
import com.kyant.backdrop.catalog.appstore.music.AudioQuality
import com.kyant.backdrop.catalog.appstore.music.SongQuality
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/**
 * Pseudo cover URL carried by device-local songs and legacy downloads without saved artwork.
 * The source URI lets ArtworkPort load embedded art before checking for an online match.
 */
internal object LocalOnlineCover {
    private const val PREFIX = "asmusic-online:"

    fun urlFor(
        name: String,
        artist: String,
        durationMs: Long,
        sourceUri: String? = null,
        revision: String = "",
    ): String =
        PREFIX +
            URLEncoder.encode(name, Charsets.UTF_8.name()) +
            "|" +
            URLEncoder.encode(artist, Charsets.UTF_8.name()) +
            "|" +
            durationMs +
            (
                sourceUri?.let {
                    "|" +
                        URLEncoder.encode(
                            it,
                            Charsets.UTF_8.name(),
                        ) + "|" + URLEncoder.encode(revision, Charsets.UTF_8.name())
                }
                    ?: ""
            )

    fun parse(url: String): Triple<String, String, Long>? {
        if (!url.startsWith(PREFIX)) return null
        val parts = url.removePrefix(PREFIX).split('|')
        if (parts.size !in 3..5) return null
        return runCatching {
            Triple(
                URLDecoder.decode(parts[0], Charsets.UTF_8.name()),
                URLDecoder.decode(parts[1], Charsets.UTF_8.name()),
                parts[2].toLong(),
            )
        }.getOrNull()
    }

    fun sourceUri(url: String): String? {
        if (!url.startsWith(PREFIX)) return null
        val parts = url.removePrefix(PREFIX).split('|')
        if (parts.size !in 4..5) return null
        return runCatching { URLDecoder.decode(parts[3], Charsets.UTF_8.name()) }.getOrNull()
    }
}

/**
 * Maps Netease's per-song quality ladder to the download sheet options. "较高" (192K) is
 * dropped because the official stream ladder has no 192K rung (choosing it silently falls
 * back to 128K); all remaining rungs resolve exactly as picked, with lower fallbacks.
 */
internal fun buildDownloadQualities(
    qualities: List<SongQuality>,
    durationMs: Long,
    singleTrack: Boolean,
): List<DownloadQualityUi> {
    if (!singleTrack) return defaultDownloadQualities(durationMs)
    val filtered =
        qualities
            .filter { it.quality != AudioQuality.Higher }
            .sortedByDescending { it.rank }
    if (filtered.isEmpty()) return defaultDownloadQualities(durationMs)
    return filtered.map { quality ->
        DownloadQualityUi(
            level = quality.level,
            label = quality.label,
            shortLabel = quality.shortLabel,
            detail = qualityDetail(quality),
            available = quality.playable,
        )
    }
}

private fun qualityDetail(quality: SongQuality): String {
    val parts = mutableListOf<String>()
    if (quality.bitrate > 0) {
        parts +=
            if (quality.bitrate >= 1_000) {
                "${quality.bitrate / 1_000} kbps"
            } else {
                "${quality.bitrate} kbps"
            }
    }
    if (quality.sizeBytes > 0L) {
        parts += "约 " + String.format(Locale.ROOT, "%.1f MB", quality.sizeBytes / (1024.0 * 1024.0))
    }
    if (!quality.playable) parts += "需要会员"
    return parts.joinToString(" · ").ifBlank { if (quality.playable) "高解析音源" else "需要会员" }
}
