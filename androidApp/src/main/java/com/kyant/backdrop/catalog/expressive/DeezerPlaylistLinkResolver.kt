package com.kyant.backdrop.catalog.expressive

import org.json.JSONArray
import org.json.JSONObject

internal class DeezerPlaylistLinkResolver : PlaylistLinkResolver {
    override val platformId: String = SourcePlaylistPlatforms.DEEZER
    override val platformName: String = "Deezer"
    override val allowedDomains: Set<String> = setOf("deezer.com", "deezer.page.link")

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
            when (val fetched = http.get(target.raw, headers = mapOf("User-Agent" to PlaylistHttpUserAgents.MOBILE))) {
                is PlaylistFetchResult.Failure -> {
                    return PlaylistResolveResult.Failed(PlaylistResolveFailure.Network, fetched.message)
                }

                is PlaylistFetchResult.Success -> {
                    target =
                        PlaylistUrl.parseOrNull(fetched.finalUrl)
                            ?: return PlaylistResolveResult.Failed(
                                PlaylistResolveFailure.InvalidLink,
                                "无法解析 Deezer 分享链接",
                            )
                    playlistId = extractPlaylistId(target)
                }
            }
        }
        if (playlistId == null) {
            return if (looksLikeSingleTrack(target)) {
                PlaylistResolveResult.Failed(PlaylistResolveFailure.SingleTrack, "仅支持公开歌单链接，不支持单曲链接")
            } else {
                PlaylistResolveResult.Failed(
                    PlaylistResolveFailure.InvalidLink,
                    "无法识别 Deezer 歌单链接，请确认是公开歌单分享链接",
                )
            }
        }
        val fetched =
            http.get(
                "https://api.deezer.com/playlist/$playlistId",
                headers = mapOf("User-Agent" to PlaylistHttpUserAgents.DESKTOP),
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
        val root =
            runCatching { JSONObject(body) }.getOrNull()
                ?: return PlaylistResolveResult.Failed(
                    PlaylistResolveFailure.Parse,
                    "无法解析 Deezer 歌单，可能接口已更新",
                )
        if (root.has("error")) {
            return PlaylistResolveResult.Failed(PlaylistResolveFailure.NotFound, "歌单不存在、未公开或已失效")
        }
        val tracks =
            root.optJSONObject("tracks")
                ?: return PlaylistResolveResult.Failed(PlaylistResolveFailure.Parse, "无法解析 Deezer 歌单曲目")
        val entries = ArrayList<SourcePlaylistEntry>()
        var page = tracks
        var pageCount = 0
        var truncated = false
        while (true) {
            entries += parseTracks(page.optJSONArray("data"))
            if (entries.size >= MAX_ENTRIES) {
                truncated = true
                break
            }
            val nextUrl = page.optString("next").trim()
            if (nextUrl.isEmpty() || nextUrl == "null") break
            pageCount++
            if (pageCount > MAX_PAGES) {
                truncated = true
                break
            }
            val nextFetched = http.get(nextUrl, headers = mapOf("User-Agent" to PlaylistHttpUserAgents.DESKTOP))
            val nextBody =
                when (nextFetched) {
                    is PlaylistFetchResult.Failure -> {
                        return PlaylistResolveResult.Failed(
                            PlaylistResolveFailure.Parse,
                            "Deezer 歌单曲目未完整加载，请稍后重试",
                        )
                    }

                    is PlaylistFetchResult.Success -> {
                        nextFetched.body
                    }
                }
            page =
                runCatching { JSONObject(nextBody) }.getOrNull()
                    ?: return PlaylistResolveResult.Failed(
                        PlaylistResolveFailure.Parse,
                        "Deezer 歌单曲目未完整加载，请稍后重试",
                    )
        }
        if (entries.isEmpty()) {
            return PlaylistResolveResult.Failed(PlaylistResolveFailure.Empty, "该歌单为空或没有可导入的曲目")
        }
        val declaredCount = root.optInt("nb_tracks", entries.size)
        if (declaredCount > entries.size) truncated = true
        val title = PlaylistLinkText.decodeHtmlEntities(root.optString("title")).trim().ifBlank { "Deezer 歌单" }
        val coverUrl =
            PlaylistLinkText.upgradeHttps(
                root.optString("picture_xl").ifBlank {
                    root.optString("picture_big").ifBlank { root.optString("picture") }
                },
            )
        return PlaylistResolveResult.Success(
            SourcePlaylist(
                platform = platformId,
                platformName = platformName,
                playlistId = playlistId,
                title = title,
                coverUrl = coverUrl,
                entries = entries,
                truncated = truncated,
                sourceUrl = target.raw,
            ),
        )
    }

    internal companion object {
        private const val MAX_ENTRIES = 1000
        private const val MAX_PAGES = 40
        private val PATH_ID = Regex("""/playlist/(\d+)""")

        fun extractPlaylistId(url: PlaylistUrl): String? = PATH_ID.find(url.effectivePath)?.groupValues?.getOrNull(1)

        private fun looksLikeSingleTrack(url: PlaylistUrl): Boolean {
            val path = url.effectivePath.lowercase()
            return path.contains("/track/") || path.contains("/album/") || path.contains("/artist/")
        }

        fun parseTracks(array: JSONArray?): List<SourcePlaylistEntry> {
            if (array == null) return emptyList()
            val out = ArrayList<SourcePlaylistEntry>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val title = PlaylistLinkText.decodeHtmlEntities(item.optString("title")).trim()
                if (title.isEmpty()) continue
                val artistName = item.optJSONObject("artist")?.optString("name").orEmpty()
                val albumTitle = item.optJSONObject("album")?.optString("title").orEmpty()
                val durationSeconds = item.optLong("duration", 0L).takeIf { it > 0 }
                val trackId =
                    item.optString("id").trim().takeIf { it.isNotBlank() && it != "null" && it != "0" }
                val isrc = item.optString("isrc").trim().takeIf { it.isNotBlank() && it != "null" }
                out +=
                    SourcePlaylistEntry(
                        title = title,
                        artists = PlaylistLinkText.splitArtists(artistName),
                        album = PlaylistLinkText.decodeHtmlEntities(albumTitle).trim().takeIf { it.isNotEmpty() },
                        durationMs = durationSeconds?.times(1000L),
                        isrc = isrc,
                        platformTrackId = trackId,
                    )
            }
            return out
        }
    }
}
