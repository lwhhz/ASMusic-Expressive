package com.kyant.backdrop.catalog.expressive

import org.json.JSONArray
import org.json.JSONObject

internal class AppleMusicPlaylistLinkResolver : PlaylistLinkResolver {
    override val platformId: String = SourcePlaylistPlatforms.APPLE_MUSIC
    override val platformName: String = "Apple Music"
    override val allowedDomains: Set<String> =
        setOf("music.apple.com", "geo.music.apple.com", "itunes.apple.com")

    override fun matches(url: PlaylistUrl): Boolean = allowedDomains.any { url.isHostUnder(it) }

    override suspend fun resolve(
        url: PlaylistUrl,
        http: PlaylistHttpClient,
    ): PlaylistResolveResult {
        var target = url
        var playlistId = extractPlaylistId(target)
        if (playlistId == null) {
            if (looksLikeSingleTrack(target)) {
                return PlaylistResolveResult.Failed(PlaylistResolveFailure.SingleTrack, "仅支持公开歌单链接，不支持单曲链接")
            }
            if (target.isHostUnder("itunes.apple.com") || target.host.startsWith("geo.")) {
                when (val fetched = http.get(target.raw, headers = mapOf("User-Agent" to PlaylistHttpUserAgents.DESKTOP))) {
                    is PlaylistFetchResult.Failure -> {
                        return PlaylistResolveResult.Failed(PlaylistResolveFailure.Network, fetched.message)
                    }

                    is PlaylistFetchResult.Success -> {
                        target =
                            PlaylistUrl.parseOrNull(fetched.finalUrl)
                                ?: return PlaylistResolveResult.Failed(
                                    PlaylistResolveFailure.InvalidLink,
                                    "无法解析 Apple Music 分享链接",
                                )
                        playlistId = extractPlaylistId(target)
                    }
                }
            }
        }
        if (playlistId == null) {
            return PlaylistResolveResult.Failed(
                PlaylistResolveFailure.InvalidLink,
                "无法识别 Apple Music 歌单链接，请确认是公开歌单分享链接",
            )
        }
        val fetched =
            http.get(
                target.raw,
                headers =
                    mapOf(
                        "User-Agent" to PlaylistHttpUserAgents.DESKTOP,
                        "Accept-Language" to "en-US,en;q=0.9",
                    ),
            )
        val body =
            when (fetched) {
                is PlaylistFetchResult.Failure -> {
                    return PlaylistResolveResult.Failed(PlaylistResolveFailure.Network, fetched.message)
                }

                is PlaylistFetchResult.Success -> {
                    fetched.body
                }
            }
        val rawData =
            PlaylistHtmlScripts.byId(body, "serialized-server-data")
                ?: return PlaylistResolveResult.Failed(
                    PlaylistResolveFailure.Parse,
                    "无法解析 Apple Music 页面，可能页面结构已更新",
                )
        val sections =
            runCatching {
                JSONObject(rawData)
                    .optJSONArray("data")
                    ?.optJSONObject(0)
                    ?.optJSONObject("data")
                    ?.optJSONArray("sections")
            }.getOrNull()
                ?: return PlaylistResolveResult.Failed(
                    PlaylistResolveFailure.NotFound,
                    "歌单不存在、未公开或已失效",
                )
        val parsed = parseSections(sections)
        val entries = parsed.entries
        if (entries.isEmpty()) {
            return PlaylistResolveResult.Failed(PlaylistResolveFailure.Empty, "该歌单为空或没有可导入的曲目")
        }
        return PlaylistResolveResult.Success(
            SourcePlaylist(
                platform = platformId,
                platformName = platformName,
                playlistId = playlistId,
                title = parsed.title ?: "Apple Music 歌单",
                coverUrl = parsed.coverUrl,
                entries = entries,
                truncated = parsed.trackCount > entries.size,
                sourceUrl = target.raw,
            ),
        )
    }

    private data class ParsedSections(
        val title: String?,
        val coverUrl: String?,
        val trackCount: Int,
        val entries: List<SourcePlaylistEntry>,
    )

    internal companion object {
        private val PLAY_ID = Regex("""pl\.([A-Za-z0-9]+)""")

        fun extractPlaylistId(url: PlaylistUrl): String? {
            if (!url.effectivePath.contains("/playlist/", ignoreCase = true)) return null
            return PLAY_ID.find(url.effectivePath)?.groupValues?.getOrNull(1)
        }

        private fun looksLikeSingleTrack(url: PlaylistUrl): Boolean {
            val path = url.effectivePath.lowercase()
            return path.contains("/song/") || path.contains("/album/") || path.contains("/music-video/")
        }

        private fun parseSections(sections: JSONArray): ParsedSections {
            var title: String? = null
            var coverUrl: String? = null
            var trackCount = 0
            val entries = ArrayList<SourcePlaylistEntry>()
            for (i in 0 until sections.length()) {
                val section = sections.optJSONObject(i) ?: continue
                val items = section.optJSONArray("items") ?: continue
                when (section.optString("itemKind")) {
                    "containerDetailHeaderLockup" -> {
                        for (j in 0 until items.length()) {
                            val item = items.optJSONObject(j) ?: continue
                            if (title == null) {
                                title =
                                    PlaylistLinkText
                                        .decodeHtmlEntities(item.optString("title"))
                                        .trim()
                                        .takeIf { it.isNotEmpty() }
                            }
                            if (coverUrl == null) {
                                coverUrl =
                                    item
                                        .optJSONObject("artwork")
                                        ?.optJSONObject("dictionary")
                                        ?.optString("url")
                                        ?.let(::artworkUrl)
                            }
                            if (trackCount == 0) trackCount = item.optInt("trackCount", 0)
                        }
                    }

                    "trackLockup" -> {
                        for (j in 0 until items.length()) {
                            val item = items.optJSONObject(j) ?: continue
                            parseTrack(item)?.let { entries += it }
                        }
                    }
                }
            }
            return ParsedSections(
                title = title,
                coverUrl = coverUrl,
                trackCount = trackCount,
                entries = entries,
            )
        }

        private fun artworkUrl(raw: String): String? {
            val url = PlaylistLinkText.upgradeHttps(raw) ?: return null
            return url.replace("{w}x{h}bb.{f}", "1000x1000bb.jpg")
        }

        private fun parseTrack(item: JSONObject): SourcePlaylistEntry? {
            val title = PlaylistLinkText.decodeHtmlEntities(item.optString("title")).trim()
            if (title.isEmpty()) return null
            val subtitleArtist =
                firstLinkTitle(item.optJSONArray("subtitleLinks"))
                    ?: item.optString("artistName")
            val artists =
                PlaylistLinkText
                    .splitArtists(PlaylistLinkText.decodeHtmlEntities(subtitleArtist))
                    .filter { it.isNotEmpty() }
            val album =
                firstLinkTitle(item.optJSONArray("tertiaryLinks"))
                    ?.let { PlaylistLinkText.decodeHtmlEntities(it).trim() }
                    ?.takeIf { it.isNotEmpty() }
            val durationMs = item.optLong("duration", 0L).takeIf { it > 0 }
            val rawId = item.optString("id").trim()
            val trackId =
                rawId.substringAfterLast(" - ").trim().takeIf { it.isNotBlank() && it != "null" }
                    ?: rawId.takeIf { it.isNotBlank() && it != "null" }
            return SourcePlaylistEntry(
                title = title,
                artists = artists,
                album = album,
                durationMs = durationMs,
                isrc = null,
                platformTrackId = trackId,
            )
        }

        private fun firstLinkTitle(array: JSONArray?): String? {
            if (array == null) return null
            for (i in 0 until array.length()) {
                val value =
                    array
                        .optJSONObject(i)
                        ?.optString("title")
                        .orEmpty()
                        .trim()
                if (value.isNotEmpty()) return value
            }
            return null
        }
    }
}
