package com.kyant.backdrop.catalog.expressive

import org.json.JSONArray
import org.json.JSONObject

internal class KugouPlaylistLinkResolver : PlaylistLinkResolver {
    override val platformId: String = SourcePlaylistPlatforms.KUGOU
    override val platformName: String = "酷狗音乐"
    override val allowedDomains: Set<String> = setOf("kugou.com")

    override fun matches(url: PlaylistUrl): Boolean = allowedDomains.any { url.isHostUnder(it) }

    override suspend fun resolve(
        url: PlaylistUrl,
        http: PlaylistHttpClient,
    ): PlaylistResolveResult {
        var target = url
        var specialId = extractSpecialId(target)
        if (specialId == null) {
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
                                "无法解析酷狗分享链接",
                            )
                    specialId = extractSpecialId(target)
                }
            }
        }
        if (specialId == null) {
            return if (looksLikeSingleTrack(target)) {
                PlaylistResolveResult.Failed(PlaylistResolveFailure.SingleTrack, "仅支持公开歌单链接，不支持单曲链接")
            } else {
                PlaylistResolveResult.Failed(
                    PlaylistResolveFailure.InvalidLink,
                    "无法识别酷狗歌单链接，请确认是公开歌单分享链接",
                )
            }
        }
        val pageResult =
            http.get(
                "https://www.kugou.com/yy/special/single/$specialId.html",
                headers = mapOf("User-Agent" to PlaylistHttpUserAgents.DESKTOP),
            )
        var title: String? = null
        var coverUrl: String? = null
        if (pageResult is PlaylistFetchResult.Success) {
            val info = parseSpecialInfo(pageResult.body)
            if (info != null) {
                title = PlaylistLinkText.decodeHtmlEntities(info.optString("name")).trim().takeIf { it.isNotEmpty() }
                coverUrl =
                    PlaylistLinkText.upgradeHttps(
                        info.optString("image").ifBlank { info.optString("banner") },
                    )
            }
            if (title == null) {
                title = parsePageTitle(pageResult.body)
            }
        }
        val entries = ArrayList<SourcePlaylistEntry>()
        var total = 0
        var page = 1
        var truncated = false
        while (true) {
            val apiUrl =
                "https://mobiles.kugou.com/api/v3/special/song" +
                    "?specialid=$specialId&page=$page&pagesize=$PAGE_SIZE&version=8990"
            val fetched = http.get(apiUrl, headers = mapOf("User-Agent" to PlaylistHttpUserAgents.MOBILE))
            val body =
                when (fetched) {
                    is PlaylistFetchResult.Failure -> {
                        return if (page == 1) {
                            PlaylistResolveResult.Failed(PlaylistResolveFailure.Network, fetched.message)
                        } else {
                            PlaylistResolveResult.Failed(
                                PlaylistResolveFailure.Parse,
                                "酷狗歌单曲目未完整加载，请稍后重试",
                            )
                        }
                    }

                    is PlaylistFetchResult.Success -> {
                        fetched.body
                    }
                }
            val data = runCatching { JSONObject(body).optJSONObject("data") }.getOrNull()
            if (data == null) {
                return if (page == 1) {
                    PlaylistResolveResult.Failed(PlaylistResolveFailure.NotFound, "歌单不存在、未公开或已失效")
                } else {
                    PlaylistResolveResult.Failed(PlaylistResolveFailure.Parse, "酷狗歌单曲目未完整加载，请稍后重试")
                }
            }
            total = data.optInt("total", total)
            val info = data.optJSONArray("info")
            if (info == null || info.length() == 0) {
                if (page == 1) {
                    return PlaylistResolveResult.Failed(PlaylistResolveFailure.Empty, "该歌单为空或没有可导入的曲目")
                }
                break
            }
            entries += parseSongs(info)
            if (entries.size >= MAX_ENTRIES) {
                truncated = true
                break
            }
            if ((total > 0 && entries.size >= total) || info.length() < PAGE_SIZE) break
            page++
            if (page > MAX_PAGES) {
                truncated = true
                break
            }
        }
        if (entries.isEmpty()) {
            return PlaylistResolveResult.Failed(PlaylistResolveFailure.Empty, "该歌单为空或没有可导入的曲目")
        }
        if (total > entries.size) truncated = true
        return PlaylistResolveResult.Success(
            SourcePlaylist(
                platform = platformId,
                platformName = platformName,
                playlistId = specialId,
                title = title ?: "酷狗歌单",
                coverUrl = coverUrl,
                entries = entries,
                truncated = truncated,
                sourceUrl = target.raw,
            ),
        )
    }

    internal companion object {
        private const val PAGE_SIZE = 100
        private const val MAX_ENTRIES = 1000
        private const val MAX_PAGES = 20
        private val SPECIAL_PATH_ID = Regex("""/(?:special/single|plist/list)/(\d+)(?:\.html)?""")
        private val TITLE_REGEX = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)

        fun extractSpecialId(url: PlaylistUrl): String? {
            val path = url.effectivePath
            SPECIAL_PATH_ID
                .find(path)
                ?.groupValues
                ?.getOrNull(1)
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
            val queryId = url.queryValue("specialid")?.trim().orEmpty()
            if (queryId.isNotBlank() && queryId.all { it.isDigit() } && path.contains("special", ignoreCase = true)) {
                return queryId
            }
            return null
        }

        private fun looksLikeSingleTrack(url: PlaylistUrl): Boolean {
            val path = url.effectivePath.lowercase()
            return path.contains("/mixsong/") || path.contains("/song/") || path.contains("/hash/")
        }

        fun parseSpecialInfo(html: String): JSONObject? {
            val marker = "var specialInfo ="
            val markerIndex = html.indexOf(marker)
            if (markerIndex < 0) return null
            val rest = html.substring(markerIndex + marker.length)
            val jsonStart = rest.indexOf('{')
            if (jsonStart < 0) return null
            val jsonEnd = rest.indexOf("};", jsonStart)
            val raw = if (jsonEnd >= 0) rest.substring(jsonStart, jsonEnd + 1) else rest.substring(jsonStart)
            return runCatching { JSONObject(raw) }.getOrNull()
        }

        fun parsePageTitle(html: String): String? =
            TITLE_REGEX
                .find(html)
                ?.groupValues
                ?.getOrNull(1)
                ?.let { PlaylistLinkText.decodeHtmlEntities(it).trim() }
                ?.takeIf { it.isNotEmpty() }
                ?.substringBefore("_")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        fun parseSongs(array: JSONArray): List<SourcePlaylistEntry> {
            val out = ArrayList<SourcePlaylistEntry>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val filename = PlaylistLinkText.decodeHtmlEntities(item.optString("filename")).trim()
                if (filename.isEmpty()) continue
                val separator = filename.indexOf(" - ")
                val artistPart = if (separator > 0) filename.substring(0, separator).trim() else ""
                val title = (if (separator > 0) filename.substring(separator + 3) else filename).trim()
                if (title.isEmpty()) continue
                val durationSeconds = item.optLong("duration", 0L).takeIf { it > 0 }
                val hash = item.optString("hash").trim().takeIf { it.isNotBlank() && it != "null" }
                val audioId = item.optString("audio_id").trim().takeIf { it.isNotBlank() && it != "null" && it != "0" }
                out +=
                    SourcePlaylistEntry(
                        title = title,
                        artists = PlaylistLinkText.splitArtists(artistPart),
                        album = null,
                        durationMs = durationSeconds?.times(1000L),
                        isrc = null,
                        platformTrackId = hash ?: audioId,
                    )
            }
            return out
        }
    }
}
