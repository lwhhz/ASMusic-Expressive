package com.kyant.backdrop.catalog.expressive

import org.json.JSONArray
import org.json.JSONObject

internal class QqPlaylistLinkResolver : PlaylistLinkResolver {
    override val platformId: String = SourcePlaylistPlatforms.QQ
    override val platformName: String = "QQ 音乐"
    override val allowedDomains: Set<String> =
        setOf("y.qq.com", "i.y.qq.com", "c.y.qq.com", "c6.y.qq.com", "u6.y.qq.com", "u.y.qq.com", "url.cn")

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
                                "无法解析 QQ 音乐分享链接",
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
                    "无法识别 QQ 音乐歌单链接，请确认是公开歌单分享链接",
                )
            }
        }
        val apiUrl =
            "https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg" +
                "?type=1&json=1&utf8=1&onlysong=0&disstid=$playlistId" +
                "&format=json&inCharset=utf8&outCharset=utf-8&g_tk=5381"
        val fetched =
            http.get(
                apiUrl,
                headers =
                    mapOf(
                        "Referer" to "https://y.qq.com/",
                        "User-Agent" to PlaylistHttpUserAgents.DESKTOP,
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
        val playlist =
            runCatching { JSONObject(body).optJSONArray("cdlist")?.optJSONObject(0) }.getOrNull()
                ?: return PlaylistResolveResult.Failed(
                    PlaylistResolveFailure.NotFound,
                    "歌单不存在、未公开或已失效",
                )
        val title =
            PlaylistLinkText.decodeHtmlEntities(playlist.optString("dissname")).trim().ifBlank { "QQ 音乐歌单" }
        val coverUrl =
            PlaylistLinkText.upgradeHttps(
                playlist.optString("logo").ifBlank { playlist.optString("picurl") },
            )
        val entries = parseSongs(playlist.optJSONArray("songlist"))
        if (entries.isEmpty()) {
            return PlaylistResolveResult.Failed(PlaylistResolveFailure.Empty, "该歌单为空或没有可导入的曲目")
        }
        val declaredCount = playlist.optInt("songnum", entries.size)
        return PlaylistResolveResult.Success(
            SourcePlaylist(
                platform = platformId,
                platformName = platformName,
                playlistId = playlistId,
                title = title,
                coverUrl = coverUrl,
                entries = entries,
                truncated = declaredCount > entries.size,
                sourceUrl = target.raw,
            ),
        )
    }

    internal companion object {
        private val PATH_ID = Regex("""/playlist/(\d+)""")

        fun extractPlaylistId(url: PlaylistUrl): String? {
            val path = url.effectivePath
            PATH_ID
                .find(path)
                ?.groupValues
                ?.getOrNull(1)
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
            if (path.contains("taoge", ignoreCase = true) || path.contains("playlist", ignoreCase = true)) {
                val queryId = url.queryValue("id")?.trim().orEmpty()
                if (queryId.isNotBlank() && queryId.all { it.isDigit() }) return queryId
            }
            return null
        }

        private fun looksLikeSingleTrack(url: PlaylistUrl): Boolean {
            val path = url.effectivePath.lowercase()
            return path.contains("/songdetail") || path.contains("/song/") || path.contains("/song?")
        }

        fun parseSongs(array: JSONArray?): List<SourcePlaylistEntry> {
            if (array == null) return emptyList()
            val out = ArrayList<SourcePlaylistEntry>(array.length())
            for (i in 0 until array.length()) {
                val song = array.optJSONObject(i) ?: continue
                val title =
                    PlaylistLinkText
                        .decodeHtmlEntities(song.optString("songname").ifBlank { song.optString("title") })
                        .trim()
                if (title.isEmpty()) continue
                val artists =
                    artistsOf(song.optJSONArray("singer")).ifEmpty {
                        PlaylistLinkText.splitArtists(song.optString("singername"))
                    }
                val album =
                    PlaylistLinkText
                        .decodeHtmlEntities(song.optString("albumname"))
                        .trim()
                        .takeIf { it.isNotEmpty() }
                val intervalSeconds = song.optLong("interval", 0L).takeIf { it > 0 }
                val songMid = song.optString("songmid").trim().takeIf { it.isNotBlank() && it != "null" }
                val songId = song.optString("songid").trim().takeIf { it.isNotBlank() && it != "null" && it != "0" }
                out +=
                    SourcePlaylistEntry(
                        title = title,
                        artists = artists,
                        album = album,
                        durationMs = intervalSeconds?.times(1000L),
                        isrc = null,
                        platformTrackId = songMid ?: songId,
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
