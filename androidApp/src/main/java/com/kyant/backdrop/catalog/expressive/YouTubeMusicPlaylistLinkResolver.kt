package com.kyant.backdrop.catalog.expressive

import org.json.JSONArray
import org.json.JSONObject

internal class YouTubeMusicPlaylistLinkResolver : PlaylistLinkResolver {
    override val platformId: String = SourcePlaylistPlatforms.YOUTUBE_MUSIC
    override val platformName: String = "YouTube Music"
    override val allowedDomains: Set<String> = setOf("music.youtube.com", "youtube.com", "youtu.be")

    override fun matches(url: PlaylistUrl): Boolean = allowedDomains.any { url.isHostUnder(it) }

    override suspend fun resolve(
        url: PlaylistUrl,
        http: PlaylistHttpClient,
    ): PlaylistResolveResult {
        if (isSingleVideo(url)) {
            return PlaylistResolveResult.Failed(PlaylistResolveFailure.SingleTrack, "仅支持公开歌单链接，不支持单曲链接")
        }
        val listId = playlistIdOf(url)
        if (listId == null) {
            return PlaylistResolveResult.Failed(
                PlaylistResolveFailure.InvalidLink,
                "无法识别 YouTube Music 歌单链接，请确认是公开歌单分享链接",
            )
        }
        val fetched =
            http.get(
                "https://music.youtube.com/playlist?list=$listId",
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
        val data =
            extractBrowseData(body)
                ?: return PlaylistResolveResult.Failed(
                    PlaylistResolveFailure.Parse,
                    "无法解析 YouTube Music 页面，可能页面结构已更新",
                )
        val microformat = findFirstObject(data, "microformatDataRenderer")
        val title =
            PlaylistLinkText
                .decodeHtmlEntities(microformat?.optString("title").orEmpty())
                .trim()
                .ifBlank { "YouTube Music 歌单" }
        val coverUrl =
            PlaylistLinkText.upgradeHttps(
                microformat
                    ?.optJSONObject("thumbnail")
                    ?.optJSONArray("thumbnails")
                    ?.optJSONObject(0)
                    ?.optString("url"),
            )
        val itemObjects = ArrayList<JSONObject>()
        PlaylistLinkText.collectObjectsByKey(data, "musicResponsiveListItemRenderer", itemObjects)
        if (itemObjects.isEmpty()) {
            val trimmed = findFirstArray(data, "trimmed")
            if (trimmed != null) {
                for (i in 0 until trimmed.length()) {
                    val item = trimmed.optJSONObject(i) ?: continue
                    if (item.has("flexColumns")) itemObjects += item
                }
            }
        }
        val entries = parseItems(itemObjects)
        if (entries.isEmpty()) {
            return PlaylistResolveResult.Failed(PlaylistResolveFailure.Empty, "该歌单为空或没有可导入的曲目")
        }
        val hasContinuation = containsKeyRecursive(data, "continuationCommand")
        return PlaylistResolveResult.Success(
            SourcePlaylist(
                platform = platformId,
                platformName = platformName,
                playlistId = listId,
                title = title,
                coverUrl = coverUrl,
                entries = entries,
                truncated = hasContinuation,
                sourceUrl = url.raw,
            ),
        )
    }

    internal companion object {
        private val PLAYLIST_ID = Regex("""[A-Za-z0-9_-]+""")
        private const val BROWSE_MARKER = "initialData.push("
        private const val DATA_FIELD = "data: '"

        fun playlistIdOf(url: PlaylistUrl): String? {
            if (!url.effectivePath.contains("/playlist", ignoreCase = true)) return null
            val list = url.queryValue("list")?.trim().orEmpty()
            if (list.isEmpty() || !PLAYLIST_ID.matches(list)) return null
            return list
        }

        private fun isSingleVideo(url: PlaylistUrl): Boolean {
            if (url.isHostUnder("youtu.be")) return true
            val path = url.effectivePath.lowercase()
            return path.contains("/watch") || path.contains("/shorts")
        }

        fun extractBrowseData(html: String): JSONObject? {
            var searchFrom = 0
            while (true) {
                val pushIndex = html.indexOf(BROWSE_MARKER, searchFrom)
                if (pushIndex < 0) return null
                val blockStart = pushIndex + BROWSE_MARKER.length
                val pathIndex = html.indexOf("path:", blockStart)
                val dataIndex = html.indexOf(DATA_FIELD, blockStart)
                if (pathIndex in 0 until dataIndex) {
                    val quoteStart = html.indexOf('\'', pathIndex + 5)
                    val quoteEnd = if (quoteStart >= 0) findClosingSingleQuote(html, quoteStart + 1) else -1
                    if (quoteEnd > quoteStart) {
                        val path = unescapeSimple(html.substring(quoteStart + 1, quoteEnd))
                        if (path == "/browse" || path.endsWith("/browse")) {
                            val decoded = readJsSingleQuoted(html, dataIndex + DATA_FIELD.length) ?: return null
                            return runCatching { JSONObject(decoded) }.getOrNull()
                        }
                    }
                }
                searchFrom = blockStart
            }
        }

        private fun findClosingSingleQuote(
            source: String,
            from: Int,
        ): Int {
            var i = from
            while (i < source.length) {
                val c = source[i]
                if (c == '\\') {
                    i += 2
                    continue
                }
                if (c == '\'') return i
                i++
            }
            return -1
        }

        private fun unescapeSimple(value: String): String = value.replace("\\/", "/")

        fun readJsSingleQuoted(
            source: String,
            contentStart: Int,
        ): String? {
            val out = StringBuilder()
            var i = contentStart
            while (i < source.length) {
                val c = source[i]
                if (c == '\\' && i + 1 < source.length) {
                    val next = source[i + 1]
                    when (next) {
                        'x' -> {
                            if (i + 4 <= source.length) {
                                val code = source.substring(i + 2, i + 4).toIntOrNull(16)
                                if (code != null) {
                                    out.append(code.toChar())
                                    i += 4
                                    continue
                                }
                            }
                        }

                        'u' -> {
                            if (i + 6 <= source.length) {
                                val code = source.substring(i + 2, i + 6).toIntOrNull(16)
                                if (code != null) {
                                    out.append(code.toChar())
                                    i += 6
                                    continue
                                }
                            }
                        }

                        'n' -> {
                            out.append('\n')
                            i += 2
                            continue
                        }

                        'r' -> {
                            out.append('\r')
                            i += 2
                            continue
                        }

                        't' -> {
                            out.append('\t')
                            i += 2
                            continue
                        }

                        'b' -> {
                            out.append('\b')
                            i += 2
                            continue
                        }

                        'f' -> {
                            out.append('\u000C')
                            i += 2
                            continue
                        }

                        else -> {
                            out.append(next)
                            i += 2
                            continue
                        }
                    }
                }
                if (c == '\'') return out.toString()
                out.append(c)
                i++
            }
            return null
        }

        fun parseItems(items: List<JSONObject>): List<SourcePlaylistEntry> {
            val out = ArrayList<SourcePlaylistEntry>(items.size)
            for (item in items) {
                val title = joinRuns(flexColumnText(item, 0)).trim()
                if (title.isEmpty()) continue
                val artistText = joinRuns(flexColumnText(item, 1)).trim()
                val artists = PlaylistLinkText.splitArtists(artistText)
                val durationText =
                    item
                        .optJSONArray("fixedColumns")
                        ?.optJSONObject(0)
                        ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                        ?.optJSONObject("text")
                        ?.optJSONArray("runs")
                        ?.optJSONObject(0)
                        ?.optString("text")
                val durationMs = PlaylistLinkText.parseClockDurationMs(durationText)
                val videoId =
                    item
                        .optJSONObject("playlistItemData")
                        ?.optString("videoId")
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: firstVideoId(item)
                out +=
                    SourcePlaylistEntry(
                        title = title,
                        artists = artists,
                        album = null,
                        durationMs = durationMs,
                        isrc = null,
                        platformTrackId = videoId,
                    )
            }
            return out
        }

        private fun flexColumnText(
            item: JSONObject,
            index: Int,
        ): JSONArray? =
            item
                .optJSONArray("flexColumns")
                ?.optJSONObject(index)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
                ?.optJSONArray("runs")

        private fun joinRuns(runs: JSONArray?): String {
            if (runs == null) return ""
            val out = StringBuilder()
            for (i in 0 until runs.length()) {
                val text = runs.optJSONObject(i)?.optString("text").orEmpty()
                out.append(text)
            }
            return out.toString()
        }

        private fun firstVideoId(item: JSONObject): String? {
            val runs = flexColumnText(item, 0) ?: return null
            for (i in 0 until runs.length()) {
                val id =
                    runs
                        .optJSONObject(i)
                        ?.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("watchEndpoint")
                        ?.optString("videoId")
                        ?.trim()
                if (!id.isNullOrEmpty()) return id
            }
            return null
        }

        private fun findFirstObject(
            value: Any?,
            key: String,
        ): JSONObject? {
            when (value) {
                is JSONObject -> {
                    value.optJSONObject(key)?.let { return it }
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        findFirstObject(value.opt(keys.next()), key)?.let { return it }
                    }
                }

                is JSONArray -> {
                    for (i in 0 until value.length()) {
                        findFirstObject(value.opt(i), key)?.let { return it }
                    }
                }
            }
            return null
        }

        private fun findFirstArray(
            value: Any?,
            key: String,
        ): JSONArray? {
            when (value) {
                is JSONObject -> {
                    value.optJSONArray(key)?.let { return it }
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        findFirstArray(value.opt(keys.next()), key)?.let { return it }
                    }
                }

                is JSONArray -> {
                    for (i in 0 until value.length()) {
                        findFirstArray(value.opt(i), key)?.let { return it }
                    }
                }
            }
            return null
        }

        private fun containsKeyRecursive(
            value: Any?,
            key: String,
        ): Boolean {
            when (value) {
                is JSONObject -> {
                    if (value.has(key)) return true
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        if (containsKeyRecursive(value.opt(keys.next()), key)) return true
                    }
                }

                is JSONArray -> {
                    for (i in 0 until value.length()) {
                        if (containsKeyRecursive(value.opt(i), key)) return true
                    }
                }
            }
            return false
        }
    }
}
