package com.kyant.backdrop.catalog.expressive

import org.json.JSONArray
import org.json.JSONObject

internal class SpotifyPlaylistLinkResolver : PlaylistLinkResolver {
    override val platformId: String = SourcePlaylistPlatforms.SPOTIFY
    override val platformName: String = "Spotify"
    override val allowedDomains: Set<String> = setOf("open.spotify.com", "spotify.link", "spoti.fi")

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
                                "无法解析 Spotify 分享链接",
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
                    "无法识别 Spotify 歌单链接，请确认是公开歌单分享链接",
                )
            }
        }
        val fetched =
            http.get(
                "https://open.spotify.com/embed/playlist/$playlistId",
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
        val data =
            PlaylistHtmlScripts.byId(body, "__NEXT_DATA__")
                ?: return PlaylistResolveResult.Failed(
                    PlaylistResolveFailure.Parse,
                    "无法解析 Spotify 页面，可能页面结构已更新",
                )
        val entity =
            runCatching {
                JSONObject(data)
                    .optJSONObject("props")
                    ?.optJSONObject("pageProps")
                    ?.optJSONObject("state")
                    ?.optJSONObject("data")
                    ?.optJSONObject("entity")
            }.getOrNull()
                ?: return PlaylistResolveResult.Failed(
                    PlaylistResolveFailure.NotFound,
                    "歌单不存在、未公开或已失效",
                )
        val title =
            PlaylistLinkText
                .decodeHtmlEntities(entity.optString("name").ifBlank { entity.optString("title") })
                .trim()
                .ifBlank { "Spotify 歌单" }
        val coverUrl =
            PlaylistLinkText.upgradeHttps(
                entity
                    .optJSONObject("coverArt")
                    ?.optJSONArray("sources")
                    ?.optJSONObject(0)
                    ?.optString("url"),
            )
        val entries = parseTrackList(entity.optJSONArray("trackList"))
        if (entries.isEmpty()) {
            return PlaylistResolveResult.Failed(PlaylistResolveFailure.Empty, "该歌单为空或没有可导入的曲目")
        }
        return PlaylistResolveResult.Success(
            SourcePlaylist(
                platform = platformId,
                platformName = platformName,
                playlistId = playlistId,
                title = title,
                coverUrl = coverUrl,
                entries = entries,
                truncated = false,
                sourceUrl = target.raw,
            ),
        )
    }

    internal companion object {
        private val PATH_ID = Regex("""/playlist/([A-Za-z0-9]+)""")

        fun extractPlaylistId(url: PlaylistUrl): String? = PATH_ID.find(url.effectivePath)?.groupValues?.getOrNull(1)

        private fun looksLikeSingleTrack(url: PlaylistUrl): Boolean {
            val path = url.effectivePath.lowercase()
            return path.contains("/track/") || path.contains("/episode/") || path.contains("/show/") || path.contains("/artist/")
        }

        fun parseTrackList(array: JSONArray?): List<SourcePlaylistEntry> {
            if (array == null) return emptyList()
            val out = ArrayList<SourcePlaylistEntry>(array.length())
            for (i in 0 until array.length()) {
                val track = array.optJSONObject(i) ?: continue
                val title = PlaylistLinkText.decodeHtmlEntities(track.optString("title")).trim()
                if (title.isEmpty()) continue
                val artists =
                    PlaylistLinkText
                        .splitArtists(track.optString("subtitle"))
                        .map { PlaylistLinkText.decodeHtmlEntities(it).trim() }
                        .filter { it.isNotEmpty() }
                val durationMs = track.optLong("duration", 0L).takeIf { it > 0 }
                val uri = track.optString("uri").trim()
                val trackId =
                    uri.substringAfterLast(':').takeIf { it.isNotBlank() && it != uri }
                        ?: track.optString("uid").trim().takeIf { it.isNotBlank() && it != "null" }
                out +=
                    SourcePlaylistEntry(
                        title = title,
                        artists = artists,
                        album = null,
                        durationMs = durationMs,
                        isrc = null,
                        platformTrackId = trackId,
                    )
            }
            return out
        }
    }
}
