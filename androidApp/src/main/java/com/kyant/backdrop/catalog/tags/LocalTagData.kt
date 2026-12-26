package com.kyant.backdrop.catalog.tags

import org.json.JSONObject

/**
 * 从音频文件内嵌标签读到的字段。任一字段为 null / 0 表示标签未提供，调用方按
 * “内嵌标签 > MediaStore > 文件名”的优先级逐字段回退。
 */
internal data class LocalTagData(
    val title: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val composer: String? = null,
    val lyricist: String? = null,
    val comment: String? = null,
    val lyrics: String? = null,
    val isrc: String? = null,
    val bpm: Int = 0,
    val date: String? = null,
    val year: Int = 0,
    val trackNumber: Int = 0,
    val trackTotal: Int = 0,
    val discNumber: Int = 0,
    val discTotal: Int = 0,
    val durationMs: Long = 0L,
    val bitrateKbps: Int = 0,
    val sampleRateHz: Int = 0,
    val channels: Int = 0,
    val hasArtwork: Boolean = false,
    val hasLyrics: Boolean = false,
    val artworkMime: String? = null,
    val artworkSize: Int = 0,
) {
    fun toJson(includeLyrics: Boolean = true): JSONObject =
        JSONObject()
            .put("title", title.orEmpty())
            .put("artist", artist.orEmpty())
            .put("albumArtist", albumArtist.orEmpty())
            .put("album", album.orEmpty())
            .put("genre", genre.orEmpty())
            .put("composer", composer.orEmpty())
            .put("lyricist", lyricist.orEmpty())
            .put("comment", comment.orEmpty())
            .apply { if (includeLyrics) put("lyrics", lyrics.orEmpty()) }
            .put("isrc", isrc.orEmpty())
            .put("bpm", bpm)
            .put("date", date.orEmpty())
            .put("year", year)
            .put("trackNumber", trackNumber)
            .put("trackTotal", trackTotal)
            .put("discNumber", discNumber)
            .put("discTotal", discTotal)
            .put("durationMs", durationMs)
            .put("bitrateKbps", bitrateKbps)
            .put("sampleRateHz", sampleRateHz)
            .put("channels", channels)
            .put("hasArtwork", hasArtwork)
            .put("hasLyrics", hasLyrics)
            .put("artworkMime", artworkMime.orEmpty())
            .put("artworkSize", artworkSize)

    companion object {
        fun parse(raw: String?): LocalTagData? {
            if (raw.isNullOrBlank()) return null
            return runCatching { fromJson(JSONObject(raw)) }.getOrNull()
        }

        fun fromJson(json: JSONObject): LocalTagData =
            LocalTagData(
                title = json.textOrNull("title"),
                artist = json.textOrNull("artist"),
                albumArtist = json.textOrNull("albumArtist"),
                album = json.textOrNull("album"),
                genre = json.textOrNull("genre"),
                composer = json.textOrNull("composer"),
                lyricist = json.textOrNull("lyricist"),
                comment = json.textOrNull("comment"),
                lyrics = json.textOrNull("lyrics"),
                isrc = json.textOrNull("isrc"),
                bpm = json.optInt("bpm", 0).coerceAtLeast(0),
                date = json.textOrNull("date"),
                year = json.optInt("year", 0).coerceAtLeast(0),
                trackNumber = json.optInt("trackNumber", 0).coerceAtLeast(0),
                trackTotal = json.optInt("trackTotal", 0).coerceAtLeast(0),
                discNumber = json.optInt("discNumber", 0).coerceAtLeast(0),
                discTotal = json.optInt("discTotal", 0).coerceAtLeast(0),
                durationMs = json.optLong("durationMs", 0L).coerceAtLeast(0L),
                bitrateKbps = json.optInt("bitrateKbps", 0).coerceAtLeast(0),
                sampleRateHz = json.optInt("sampleRateHz", 0).coerceAtLeast(0),
                channels = json.optInt("channels", 0).coerceAtLeast(0),
                hasArtwork = json.optBoolean("hasArtwork", false),
                hasLyrics = json.optBoolean("hasLyrics", false),
                artworkMime = json.textOrNull("artworkMime"),
                artworkSize = json.optInt("artworkSize", 0).coerceAtLeast(0),
            )

        private fun JSONObject.textOrNull(key: String): String? = optString(key).trim().takeIf { it.isNotEmpty() }
    }
}

/** 本地标签及懒加载缓存共用的文件指纹：大小 + 修改时间（毫秒），文件被改写后立即失效。 */
internal fun localFileFingerprint(
    sizeBytes: Long,
    modifiedMs: Long,
): String = "${sizeBytes.coerceAtLeast(0L)}:${modifiedMs.coerceAtLeast(0L)}"

internal const val LOCAL_TAG_SNAPSHOT_VERSION = 2
