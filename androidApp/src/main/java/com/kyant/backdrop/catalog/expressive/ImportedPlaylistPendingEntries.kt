package com.kyant.backdrop.catalog.expressive

import org.json.JSONArray
import org.json.JSONObject

/**
 * 导入歌单待重新匹配曲目（[SourcePlaylistEntry]）与元数据 JSON 之间的编解码。
 * 只由宿主导入流程读写，共享界面只根据元数据是否存在记录判断能力。
 */
internal object ImportedPlaylistPendingEntries {
    private const val KEY_TITLE = "title"
    private const val KEY_ARTISTS = "artists"
    private const val KEY_ALBUM = "album"
    private const val KEY_DURATION_MS = "durationMs"
    private const val KEY_ISRC = "isrc"
    private const val KEY_PLATFORM_TRACK_ID = "platformTrackId"

    fun encode(entries: List<SourcePlaylistEntry>): String {
        if (entries.isEmpty()) return ""
        val array = JSONArray()
        entries.forEach { entry ->
            val item = JSONObject()
            item.put(KEY_TITLE, entry.title)
            if (entry.artists.isNotEmpty()) item.put(KEY_ARTISTS, JSONArray(entry.artists))
            entry.album?.takeIf { it.isNotBlank() }?.let { item.put(KEY_ALBUM, it) }
            entry.durationMs?.takeIf { it >= 0L }?.let { item.put(KEY_DURATION_MS, it) }
            entry.isrc?.takeIf { it.isNotBlank() }?.let { item.put(KEY_ISRC, it) }
            entry.platformTrackId?.takeIf { it.isNotBlank() }?.let { item.put(KEY_PLATFORM_TRACK_ID, it) }
            array.put(item)
        }
        return array.toString()
    }

    fun decode(raw: String?): List<SourcePlaylistEntry> {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return emptyList()
        return runCatching {
            val array = JSONArray(clean)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val title = item.optString(KEY_TITLE).trim()
                    if (title.isEmpty()) continue
                    val artistsArray = item.optJSONArray(KEY_ARTISTS)
                    val artists =
                        buildList {
                            if (artistsArray != null) {
                                for (artistIndex in 0 until artistsArray.length()) {
                                    val name = artistsArray.optString(artistIndex).trim()
                                    if (name.isNotEmpty()) add(name)
                                }
                            }
                        }
                    add(
                        SourcePlaylistEntry(
                            title = title,
                            artists = artists,
                            album = item.optString(KEY_ALBUM).trim().takeIf { it.isNotEmpty() },
                            durationMs = item.optLong(KEY_DURATION_MS, -1L).takeIf { it >= 0L },
                            isrc = item.optString(KEY_ISRC).trim().takeIf { it.isNotEmpty() },
                            platformTrackId = item.optString(KEY_PLATFORM_TRACK_ID).trim().takeIf { it.isNotEmpty() },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
