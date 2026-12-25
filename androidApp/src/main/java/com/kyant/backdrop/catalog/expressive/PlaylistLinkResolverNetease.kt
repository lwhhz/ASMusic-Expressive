package com.kyant.backdrop.catalog.expressive

import org.json.JSONArray
import org.json.JSONObject

/** 网易云全量曲目加载器：宿主复用现有 NeteaseDirect（eapi/weapi）按歌单 id 取完整曲目，单测注入假实现。 */
internal fun interface NeteasePlaylistTracksProvider {
    suspend fun load(playlistId: Long): List<SourcePlaylistEntry>?
}

internal class NeteasePlaylistLinkResolver(
    private val tracksProvider: NeteasePlaylistTracksProvider? = null,
) : PlaylistLinkResolver {
    override val platformId: String = SourcePlaylistPlatforms.NETEASE
    override val platformName: String = "网易云音乐"
    override val allowedDomains: Set<String> = setOf("music.163.com", "163cn.tv")

    override fun matches(url: PlaylistUrl): Boolean = allowedDomains.any { url.isHostUnder(it) }

    override suspend fun resolve(
        url: PlaylistUrl,
        http: PlaylistHttpClient,
    ): PlaylistResolveResult {
        var target = url
        if (url.isHostUnder("163cn.tv")) {
            val fetched =
                http.get(url.raw, headers = mapOf("User-Agent" to PlaylistHttpUserAgents.MOBILE))
            when (fetched) {
                is PlaylistFetchResult.Failure -> {
                    return PlaylistResolveResult.Failed(PlaylistResolveFailure.Network, fetched.message)
                }

                is PlaylistFetchResult.Success -> {
                    target =
                        PlaylistUrl.parseOrNull(fetched.finalUrl)
                            ?: return PlaylistResolveResult.Failed(PlaylistResolveFailure.InvalidLink, "无法解析网易云短链接")
                }
            }
        }
        val playlistId = extractPlaylistId(target)
        if (playlistId == null) {
            return if (looksLikeSingleTrack(target)) {
                PlaylistResolveResult.Failed(PlaylistResolveFailure.SingleTrack, "仅支持公开歌单链接，不支持单曲链接")
            } else {
                PlaylistResolveResult.Failed(
                    PlaylistResolveFailure.InvalidLink,
                    "无法识别网易云歌单链接，请确认是公开歌单分享链接",
                )
            }
        }
        val detailResult =
            http.get(
                "https://music.163.com/api/v6/playlist/detail?id=$playlistId",
                headers =
                    mapOf(
                        "Referer" to "https://music.163.com/",
                        "User-Agent" to PlaylistHttpUserAgents.DESKTOP,
                    ),
            )
        val body =
            when (detailResult) {
                is PlaylistFetchResult.Failure -> {
                    return PlaylistResolveResult.Failed(PlaylistResolveFailure.Network, detailResult.message)
                }

                is PlaylistFetchResult.Success -> {
                    detailResult.body
                }
            }
        val playlist =
            runCatching { JSONObject(body).optJSONObject("playlist") }.getOrNull()
                ?: return PlaylistResolveResult.Failed(
                    PlaylistResolveFailure.NotFound,
                    "歌单不存在、未公开或已失效",
                )
        val title = PlaylistLinkText.decodeHtmlEntities(playlist.optString("name")).trim().ifBlank { "网易云歌单" }
        val coverUrl = PlaylistLinkText.upgradeHttps(playlist.optString("coverImgUrl"))
        val parsedTracks = parseTracks(playlist.optJSONArray("tracks"))
        val trackCount = playlist.optInt("trackCount", parsedTracks.size)
        val loaded = tracksProvider?.load(playlistId)
        val entries =
            when {
                !loaded.isNullOrEmpty() -> {
                    loaded
                }

                parsedTracks.isNotEmpty() && parsedTracks.size >= trackCount -> {
                    parsedTracks
                }

                parsedTracks.isEmpty() && trackCount <= 0 -> {
                    emptyList()
                }

                else -> {
                    return PlaylistResolveResult.Failed(
                        PlaylistResolveFailure.Parse,
                        "无法获取完整歌单曲目，请稍后重试",
                    )
                }
            }
        if (entries.isEmpty()) {
            return PlaylistResolveResult.Failed(PlaylistResolveFailure.Empty, "该歌单为空或没有可导入的曲目")
        }
        return PlaylistResolveResult.Success(
            SourcePlaylist(
                platform = platformId,
                platformName = platformName,
                playlistId = playlistId.toString(),
                title = title,
                coverUrl = coverUrl,
                entries = entries,
                truncated = false,
                sourceUrl = target.raw,
            ),
        )
    }

    internal companion object {
        private val PLAYLIST_PATH_ID = Regex("""/playlist/(\d+)""")

        fun extractPlaylistId(url: PlaylistUrl): Long? {
            val path = url.effectivePath
            if (!path.contains("playlist", ignoreCase = true)) return null
            PLAYLIST_PATH_ID
                .find(path)
                ?.groupValues
                ?.getOrNull(1)
                ?.toLongOrNull()
                ?.takeIf { it > 0 }
                ?.let { return it }
            val rawId = url.queryValue("id")?.trim()?.toLongOrNull() ?: return null
            return rawId.takeIf { it > 0 }
        }

        private fun looksLikeSingleTrack(url: PlaylistUrl): Boolean {
            val path = url.effectivePath.lowercase()
            return path.contains("/song") || path.contains("/album") || path.contains("/artist")
        }

        fun parseTracks(array: JSONArray?): List<SourcePlaylistEntry> {
            if (array == null) return emptyList()
            val out = ArrayList<SourcePlaylistEntry>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val title = PlaylistLinkText.decodeHtmlEntities(item.optString("name")).trim()
                if (title.isEmpty()) continue
                val artists =
                    artistsOf(item.optJSONArray("ar"))
                        .ifEmpty { artistsOf(item.optJSONArray("artists")) }
                val albumObj = item.optJSONObject("al") ?: item.optJSONObject("album")
                val album =
                    PlaylistLinkText
                        .decodeHtmlEntities(albumObj?.optString("name").orEmpty())
                        .trim()
                        .takeIf { it.isNotEmpty() }
                val duration =
                    item.optLong("dt", 0L).takeIf { it > 0 }
                        ?: item.optLong("duration", 0L).takeIf { it > 0 }
                val trackId =
                    item.optString("id").trim().takeIf { it.isNotBlank() && it != "null" && it != "0" }
                out +=
                    SourcePlaylistEntry(
                        title = title,
                        artists = artists,
                        album = album,
                        durationMs = duration,
                        isrc = null,
                        platformTrackId = trackId,
                    )
            }
            return out
        }

        private fun artistsOf(array: JSONArray?): List<String> {
            if (array == null) return emptyList()
            val out = ArrayList<String>(array.length())
            for (i in 0 until array.length()) {
                val name =
                    PlaylistLinkText
                        .decodeHtmlEntities(array.optJSONObject(i)?.optString("name").orEmpty())
                        .trim()
                if (name.isNotEmpty()) out += name
            }
            return out
        }
    }
}
