package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.ArtistBrief
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.PlatformAlbum
import com.kyant.backdrop.catalog.appstore.music.PlatformAlbumRef
import com.kyant.backdrop.catalog.appstore.music.PlatformArtist
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * QQ / 酷狗 的专辑与歌手适配（M8/T18）。
 *
 * 数据全部来自内置 Node 服务：
 *  - QQ（32124）：/getAlbumInfo、/getSingerHotsong、/getSingerAlbum、/getSingerDesc
 *  - 酷狗（32125）：/album/detail、/album/songs、/artist/detail、/artist/audios、/artist/albums
 *    酷狗所有详情请求与搜索一样通过 Authorization 头带登录 cookie 与 dfid。
 *
 * 上游字段命名不统一（QQ 专辑曲目 singer 是单对象而热歌是数组；酷狗专辑曲目是
 * base/album_info/authors 嵌套，歌手单曲是扁平结构），因此字段都写了候选键兜底；
 * 任何一项解析失败都只是少一行，不会让整页崩掉。
 */
internal object PlatformMedia {
    private const val QQ = "http://127.0.0.1:32124"
    private const val KG = "http://127.0.0.1:32125"
    private val highlightTag = Regex("</?em>", RegexOption.IGNORE_CASE)

    suspend fun album(
        platform: MusicPlatform,
        sourceId: String,
        kugouCookie: String? = null,
        qqBase: String = QQ,
        kgBase: String = KG,
    ): PlatformAlbum? =
        when (platform) {
            MusicPlatform.QQMusic -> qqAlbum(sourceId, qqBase)
            MusicPlatform.Kugou -> kugouAlbum(sourceId, kgBase, authHeaders(kugouCookie))
            MusicPlatform.Netease, MusicPlatform.Local -> null
        }

    suspend fun artist(
        platform: MusicPlatform,
        sourceId: String,
        kugouCookie: String? = null,
        qqBase: String = QQ,
        kgBase: String = KG,
    ): PlatformArtist? =
        when (platform) {
            MusicPlatform.QQMusic -> qqArtist(sourceId, qqBase)
            MusicPlatform.Kugou -> kugouArtist(sourceId, kgBase, authHeaders(kugouCookie))
            MusicPlatform.Netease, MusicPlatform.Local -> null
        }

    // ---------------- QQ ----------------

    private suspend fun qqAlbum(
        albumMid: String,
        base: String,
    ): PlatformAlbum? {
        if (albumMid.isBlank()) return null
        val json = NodeHttp.get(base + "/getAlbumInfo?albummid=" + enc(albumMid)) ?: return null
        val d = json.optJSONObject("response")?.optJSONObject("data") ?: return null
        val name = clean(firstNonBlank(d, "name", "albumName", "title"))
        if (name.isBlank()) return null
        val songs = ArrayList<Song>()
        val list = d.optJSONArray("list") ?: JSONArray()
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            qqSong(o, albumMid, name)?.let { songs += it }
        }
        // 实测 /v8/fcg-bin/fcg_v8_album_info_cp.fcg 返回的是 singername 字符串，没有 singer 数组。
        val artist = namesOf(d.opt("singer"), "name").ifBlank { clean(d.optString("singername")) }
        return PlatformAlbum(
            platform = MusicPlatform.QQMusic,
            sourceId = albumMid,
            name = name,
            artist = artist,
            coverUrl = qqCover(albumMid),
            desc = d.optString("desc"),
            publishDate = firstNonBlank(d, "aDate", "publishDate"),
            songs = songs,
        )
    }

    private suspend fun qqArtist(
        singerMid: String,
        base: String,
    ): PlatformArtist? {
        if (singerMid.isBlank()) return null
        val hot = ArrayList<Song>()
        val hotJson = NodeHttp.get(base + "/getSingerHotsong?singermid=" + enc(singerMid) + "&limit=30&page=1")
        val songList =
            hotJson
                ?.optJSONObject("response")
                ?.optJSONObject("singer")
                ?.optJSONObject("data")
                ?.optJSONArray("songlist")
        if (songList != null) {
            for (i in 0 until songList.length()) {
                val o = songList.optJSONObject(i) ?: continue
                qqSong(o, "", "")?.let { hot += it }
            }
        }
        val albums = ArrayList<PlatformAlbumRef>()
        // 上游 getSingerAlbum 的 begin = +page，因此第一页必须传 page=0（传 1 会跳过第一张专辑）。
        val albumJson = NodeHttp.get(base + "/getSingerAlbum?singermid=" + enc(singerMid) + "&limit=30&page=0")
        val albumData = albumJson?.optJSONObject("response")?.optJSONObject("singer")?.optJSONObject("data")
        val albumList = albumData?.optJSONArray("albumList")
        if (albumList != null) {
            for (i in 0 until albumList.length()) {
                val o = albumList.optJSONObject(i) ?: continue
                val mid = firstNonBlank(o, "albumMid", "albummid")
                val albumName = clean(firstNonBlank(o, "albumName", "album_name"))
                if (mid.isBlank() || albumName.isBlank()) continue
                albums +=
                    PlatformAlbumRef(
                        sourceId = mid,
                        name = albumName,
                        artist = clean(firstNonBlank(o, "singerName", "singer_name")),
                        coverUrl = qqCover(mid),
                        publishDate = firstNonBlank(o, "publishDate", "pubTime", "publish_date"),
                    )
            }
        }
        val desc = qqSingerDesc(base, singerMid)
        val name =
            hot.firstOrNull()?.artist.orEmpty().ifBlank {
                albums.firstOrNull()?.artist.orEmpty()
            }
        if (name.isBlank() && hot.isEmpty() && albums.isEmpty() && desc.isBlank()) return null
        val total = albumData?.optInt("total", 0) ?: 0
        return PlatformArtist(
            platform = MusicPlatform.QQMusic,
            sourceId = singerMid,
            name = name.ifBlank { "QQ 音乐歌手" },
            avatarUrl = "https://y.gtimg.cn/music/photo_new/T001R300x300M000" + singerMid + ".jpg",
            brief = desc.take(80),
            desc = desc,
            albumCount = if (total > 0) total else albums.size,
            songCount = hot.size,
            hotSongs = hot,
            albums = albums,
        )
    }

    /** `/getSingerDesc` 把 XML 包在 JSON 的 `response` 字符串里；直接读 JSON 以正确还原 `\n` 等转义。 */
    private suspend fun qqSingerDesc(
        base: String,
        singerMid: String,
    ): String {
        val url = base + "/getSingerDesc?singermid=" + enc(singerMid)
        val json = NodeHttp.get(url)
        val xml = if (json != null) json.optString("response") else NodeHttp.getText(url).orEmpty()
        return extractCdata(xml, "desc")
    }

    private fun qqSong(
        o: JSONObject,
        fallbackAlbumMid: String,
        fallbackAlbum: String,
    ): Song? {
        val mid = firstNonBlank(o, "songmid", "mid")
        if (mid.isBlank()) return null
        val name = clean(firstNonBlank(o, "songname", "name", "title"))
        if (name.isBlank()) return null
        val albumObj = o.optJSONObject("album")
        val albumMid =
            o
                .optString("albummid")
                .ifBlank { albumObj?.optString("mid").orEmpty() }
                .ifBlank { fallbackAlbumMid }
        val albumName =
            clean(
                o
                    .optString("albumname")
                    .ifBlank { albumObj?.optString("name").orEmpty() }
                    .ifBlank { fallbackAlbum },
            )
        val sec = o.optLong("interval", 0L)
        val singerValue = o.opt("singer")
        val singerNames = clean(namesOf(singerValue, "name"))
        val singerMid = firstMidOf(singerValue)
        // 取流 mediaId：热歌/搜索在 file.media_mid，专辑曲目在 strMediaMid；才退回数字 songid。
        val mediaId =
            firstNonBlank(o.optJSONObject("file"), "media_mid")
                .ifBlank { firstNonBlank(o, "strMediaMid", "songid", "id") }
        return Song(
            id = syntheticSongId(MusicPlatform.QQMusic, mid),
            name = name,
            artist = singerNames,
            album = albumName,
            durationMs = if (sec > 0) sec * 1000L else 210_000L,
            coverUrl = if (albumMid.isBlank()) null else qqCover(albumMid),
            platform = MusicPlatform.QQMusic,
            sourceId = mid,
            platformExtra = mediaId,
            albumSourceId = albumMid,
            artistSourceId = singerMid,
            artists =
                if (singerNames.isBlank()) {
                    emptyList()
                } else {
                    listOf(ArtistBrief(0L, singerNames, null, MusicPlatform.QQMusic, singerMid))
                },
        )
    }

    // ---------------- 酷狗 ----------------

    private suspend fun kugouAlbum(
        albumId: String,
        base: String,
        headers: Map<String, String>,
    ): PlatformAlbum? {
        if (albumId.isBlank()) return null
        val detail = NodeHttp.get(base + "/album/detail?id=" + enc(albumId), headers) ?: return null
        val d = firstObject(detail.opt("data")) ?: return null
        val name = clean(firstNonBlank(d, "album_name", "albumName"))
        if (name.isBlank()) return null
        val songs = ArrayList<Song>()
        val listJson = NodeHttp.get(base + "/album/songs?id=" + enc(albumId) + "&page=1&pagesize=50", headers)
        val songsArr = listJson?.optJSONObject("data")?.optJSONArray("songs")
        if (songsArr != null) {
            for (i in 0 until songsArr.length()) {
                val o = songsArr.optJSONObject(i) ?: continue
                kugouSong(o, albumId, name)?.let { songs += it }
            }
        }
        val artist =
            clean(firstNonBlank(d, "author_name", "authorName"))
                .ifBlank { namesOf(d.opt("authors"), "author_name") }
        return PlatformAlbum(
            platform = MusicPlatform.Kugou,
            sourceId = albumId,
            name = name,
            artist = artist,
            coverUrl = kgCover(firstNonBlank(d, "sizable_cover", "cover")),
            desc = firstNonBlank(d, "intro", "description"),
            publishDate = firstNonBlank(d, "publish_date", "publishDate"),
            songs = songs,
        )
    }

    private suspend fun kugouArtist(
        authorId: String,
        base: String,
        headers: Map<String, String>,
    ): PlatformArtist? {
        if (authorId.isBlank()) return null
        val detail = NodeHttp.get(base + "/artist/detail?id=" + enc(authorId), headers)
        val d = firstObject(detail?.opt("data"))
        val hot = ArrayList<Song>()
        val audioJson = NodeHttp.get(base + "/artist/audios?id=" + enc(authorId) + "&page=1&pagesize=30&sort=hot", headers)
        for (o in arrayLike(audioJson?.opt("data"))) {
            kugouSong(o, "", "", authorId)?.let { hot += it }
        }
        val albums = ArrayList<PlatformAlbumRef>()
        val albumJson = NodeHttp.get(base + "/artist/albums?id=" + enc(authorId) + "&page=1&pagesize=30", headers)
        for (o in arrayLike(albumJson?.opt("data"))) {
            val id = firstNonBlank(o, "album_id", "albumId")
            val albumName = clean(firstNonBlank(o, "album_name", "albumName"))
            if (id.isBlank() || albumName.isBlank()) continue
            albums +=
                PlatformAlbumRef(
                    sourceId = id,
                    name = albumName,
                    coverUrl = kgCover(firstNonBlank(o, "sizable_cover", "cover")),
                    publishDate = firstNonBlank(o, "publish_date", "publishDate"),
                )
        }
        val name = d?.let { clean(firstNonBlank(it, "author_name", "authorName")) }.orEmpty()
        if (name.isBlank() && hot.isEmpty() && albums.isEmpty()) return null
        val longIntro = d?.let { readableIntro(rawJsonText(it, "long_intro")) }.orEmpty()
        val desc = longIntro.ifBlank { d?.let { readableIntro(rawJsonText(it, "intro")) }.orEmpty() }
        return PlatformArtist(
            platform = MusicPlatform.Kugou,
            sourceId = authorId,
            name = name.ifBlank { "酷狗音乐歌手" },
            avatarUrl = d?.let { kgCover(firstNonBlank(it, "sizable_avatar", "avatar")) },
            brief = desc.take(80),
            desc = desc,
            albumCount = d?.optInt("album_count", albums.size) ?: albums.size,
            songCount = d?.optInt("song_count", hot.size) ?: hot.size,
            hotSongs = hot,
            albums = albums,
        )
    }

    private fun kugouSong(
        o: JSONObject,
        fallbackAlbumId: String,
        fallbackAlbum: String,
        fallbackArtistId: String = "",
    ): Song? {
        val base = o.optJSONObject("base") ?: o
        val albumInfo = o.optJSONObject("album_info") ?: JSONObject()
        val audioInfo = o.optJSONObject("audio_info") ?: o
        val hash =
            firstNonBlank(base, "hash", "FileHash")
                .ifBlank { firstNonBlank(audioInfo, "hash") }
        if (hash.isBlank()) return null
        val name = clean(firstNonBlank(base, "audio_name", "songname", "filename", "song_name"))
        if (name.isBlank()) return null
        val albumId =
            firstNonBlank(albumInfo, "album_id")
                .ifBlank { firstNonBlank(o, "album_id") }
                .ifBlank { firstNonBlank(base, "album_id") }
                .ifBlank { fallbackAlbumId }
        val albumName =
            clean(firstNonBlank(albumInfo, "album_name"))
                .ifBlank { clean(firstNonBlank(o, "album_name")) }
                .ifBlank { clean(firstNonBlank(base, "album_name")) }
                .ifBlank { fallbackAlbum }
        val artist =
            clean(firstNonBlank(o, "author_name"))
                .ifBlank { clean(namesOf(o.opt("authors"), "author_name")) }
                .ifBlank { clean(firstNonBlank(base, "author_name")) }
        val cover = kgCover(firstNonBlank(o, "sizable_cover", "cover").ifBlank { firstNonBlank(albumInfo, "sizable_cover", "cover") })
        val durationMs =
            run {
                val ms =
                    firstLong(base, "duration", "timelength")
                        .let { if (it > 0L) it else firstLong(audioInfo, "duration", "timelength") }
                when {
                    ms <= 0L -> 210_000L
                    ms < 100_000L -> ms * 1000L
                    else -> ms
                }
            }
        val artistSourceId =
            firstNonBlank(o, "SingerId")
                .ifBlank { authorIdsOf(o) }
                .ifBlank { fallbackArtistId }
        return Song(
            id = syntheticSongId(MusicPlatform.Kugou, hash),
            name = name,
            artist = artist,
            album = albumName,
            durationMs = durationMs,
            coverUrl = cover,
            platform = MusicPlatform.Kugou,
            sourceId = hash,
            platformExtra =
                firstNonBlank(
                    o,
                    "mixsongid",
                    "MixSongID",
                    "album_audio_id",
                ).ifBlank { firstNonBlank(base, "mixsongid", "MixSongID", "album_audio_id") },
            albumSourceId = albumId,
            artistSourceId = artistSourceId,
            artists =
                if (artist.isBlank()) {
                    emptyList()
                } else {
                    listOf(ArtistBrief(0L, artist, null, MusicPlatform.Kugou, artistSourceId))
                },
        )
    }

    // ---------------- 通用工具 ----------------

    private fun authHeaders(cookie: String?): Map<String, String> =
        cookie?.takeIf { it.isNotBlank() }?.let { mapOf("Authorization" to it) }.orEmpty()

    private fun firstObject(value: Any?): JSONObject? =
        when (value) {
            is JSONArray -> value.optJSONObject(0)
            is JSONObject -> value
            else -> null
        }

    /** 酷狗部分接口返回 array-like 对象（{"0":{}, "1":{}}），统一取成列表。 */
    private fun arrayLike(value: Any?): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        when (value) {
            is JSONArray -> {
                for (i in 0 until value.length()) value.optJSONObject(i)?.let { out += it }
            }

            is JSONObject -> {
                value
                    .keys()
                    .asSequence()
                    .mapNotNull { key -> key.toIntOrNull()?.let { index -> index to key } }
                    .sortedBy { it.first }
                    .forEach { (_, key) -> value.optJSONObject(key)?.let { out += it } }
            }
        }
        return out
    }

    /** QQ 与酷狗都有「单个对象或数组」两种歌手/作者结构，统一拼成 `/` 分隔的名字。 */
    private fun namesOf(
        value: Any?,
        key: String,
    ): String {
        val names = ArrayList<String>()

        fun add(o: JSONObject?) {
            if (o == null) return
            val name = o.optString(key).trim()
            if (name.isNotBlank()) names += name
        }
        when (value) {
            is JSONArray -> for (i in 0 until value.length()) add(value.optJSONObject(i))
            is JSONObject -> add(value)
            else -> Unit
        }
        return names.joinToString("/")
    }

    /** QQ singer 可能是 `[{mid:..}]`（搜索/热歌）或 `{mid:..}`（专辑曲目）。 */
    private fun firstMidOf(value: Any?): String =
        when (value) {
            is JSONArray -> value.optJSONObject(0)?.optString("mid").orEmpty()
            is JSONObject -> value.optString("mid")
            else -> ""
        }

    private fun authorIdsOf(o: JSONObject): String =
        when (val value = o.opt("authors")) {
            is JSONArray -> value.optJSONObject(0)?.let { firstNonBlank(it, "author_id", "id") }.orEmpty()
            is JSONObject -> firstNonBlank(value, "author_id", "id")
            else -> ""
        }

    private fun firstNonBlank(
        o: JSONObject?,
        vararg keys: String,
    ): String {
        keys.forEach { key ->
            val v = o?.optString(key).orEmpty()
            if (v.isNotBlank()) return v
        }
        return ""
    }

    private fun firstLong(
        o: JSONObject?,
        vararg keys: String,
    ): Long {
        keys.forEach { key ->
            val v = o?.optLong(key, 0L) ?: 0L
            if (v > 0L) return v
        }
        return 0L
    }

    private fun rawJsonText(
        o: JSONObject,
        key: String,
    ): String =
        when (val value = o.opt(key)) {
            null, JSONObject.NULL -> ""
            is JSONArray, is JSONObject -> value.toString()
            else -> o.optString(key)
        }

    private fun qqCover(albumMid: String): String? =
        if (albumMid.isBlank()) {
            null
        } else {
            "https://y.gtimg.cn/music/photo_new/T002R300x300M000" + albumMid + ".jpg"
        }

    /**
     * 酷狗封面/头像是 `{size}` 模板且常为 http：替换档位并升 https
     * （全局明文 HTTP 被拦截，http 图片在界面里加载不出来）。
     */
    private fun kgCover(raw: String): String? = kgImage(raw, "400")

    private fun kgImage(
        raw: String,
        size: String,
    ): String? {
        if (raw.isBlank()) return null
        val sized = raw.replace("{size}", size)
        return when {
            sized.startsWith("https://") -> sized
            sized.startsWith("http://") -> "https://" + sized.removePrefix("http://")
            sized.startsWith("//") -> "https:" + sized
            else -> "https://imge.kugou.com/stdmusic/$size/$sized"
        }
    }

    /** QQ 的歌手简介是 XML 字符串，抠出 CDATA。 */
    private fun extractCdata(
        xml: String,
        tag: String,
    ): String {
        if (xml.isBlank()) return ""
        val re = Regex("<" + tag + ">\\s*<!\\[CDATA\\[(.*?)\\]\\]>\\s*</" + tag + ">", RegexOption.DOT_MATCHES_ALL)
        return re
            .find(xml)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            .orEmpty()
    }

    /** 酷狗长简介是 JSON 数组/对象字符串（[{content:...}]），取出可读文本。 */
    private fun readableIntro(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        if (!trimmed.startsWith("[") && !trimmed.startsWith("{")) return trimmed
        return runCatching {
            val arr =
                if (trimmed.startsWith("[")) {
                    JSONArray(trimmed)
                } else {
                    JSONArray().put(JSONObject(trimmed))
                }
            val sb = StringBuilder()
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i)?.optString("content").orEmpty()
                if (c.isNotBlank()) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(c)
                }
            }
            sb.toString()
        }.getOrDefault(trimmed)
    }

    private fun clean(value: String): String = value.replace(highlightTag, "").trim()

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
