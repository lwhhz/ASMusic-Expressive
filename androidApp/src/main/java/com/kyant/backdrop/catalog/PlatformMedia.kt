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
 *
 * 上游字段命名不统一（酷狗专辑曲目是 base/album_info 嵌套，歌手单曲是扁平结构），
 * 因此每个字段都写了候选键兜底；任何一项解析失败都只是少一行，不会让整页崩掉。
 */
internal object PlatformMedia {
    private const val QQ = "http://127.0.0.1:32124"
    private const val KG = "http://127.0.0.1:32125"

    suspend fun album(
        platform: MusicPlatform,
        sourceId: String,
    ): PlatformAlbum? =
        when (platform) {
            MusicPlatform.QQMusic -> qqAlbum(sourceId)
            MusicPlatform.Kugou -> kugouAlbum(sourceId)
            MusicPlatform.Netease, MusicPlatform.Local -> null
        }

    suspend fun artist(
        platform: MusicPlatform,
        sourceId: String,
    ): PlatformArtist? =
        when (platform) {
            MusicPlatform.QQMusic -> qqArtist(sourceId)
            MusicPlatform.Kugou -> kugouArtist(sourceId)
            MusicPlatform.Netease, MusicPlatform.Local -> null
        }

    // ---------------- QQ ----------------

    private suspend fun qqAlbum(albumMid: String): PlatformAlbum? {
        if (albumMid.isBlank()) return null
        val json = NodeHttp.get(QQ + "/getAlbumInfo?albummid=" + enc(albumMid)) ?: return null
        val d = json.optJSONObject("response")?.optJSONObject("data") ?: return null
        val name = d.optString("name").ifBlank { d.optString("albumName") }
        if (name.isBlank()) return null
        val songs = ArrayList<Song>()
        val list = d.optJSONArray("list") ?: JSONArray()
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            qqSong(o, albumMid, name)?.let { songs += it }
        }
        val artist = d.optJSONArray("singer")?.let { singersOf(it) }.orEmpty()
        return PlatformAlbum(
            platform = MusicPlatform.QQMusic,
            sourceId = albumMid,
            name = name,
            artist = artist,
            coverUrl = qqCover(albumMid),
            desc = d.optString("desc"),
            publishDate = d.optString("aDate"),
            songs = songs,
        )
    }

    private suspend fun qqArtist(singerMid: String): PlatformArtist? {
        if (singerMid.isBlank()) return null
        val hot = ArrayList<Song>()
        val hotJson = NodeHttp.get(QQ + "/getSingerHotsong?singermid=" + enc(singerMid) + "&limit=30&page=1")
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
        val albumJson = NodeHttp.get(QQ + "/getSingerAlbum?singermid=" + enc(singerMid) + "&limit=30&page=1")
        val albumList =
            albumJson
                ?.optJSONObject("response")
                ?.optJSONObject("singer")
                ?.optJSONObject("data")
                ?.optJSONArray("albumList")
        if (albumList != null) {
            for (i in 0 until albumList.length()) {
                val o = albumList.optJSONObject(i) ?: continue
                val mid = o.optString("albumMid").ifBlank { o.optString("albummid") }
                val albumName = o.optString("albumName").ifBlank { o.optString("album_name") }
                if (mid.isBlank() || albumName.isBlank()) continue
                albums +=
                    PlatformAlbumRef(
                        sourceId = mid,
                        name = albumName,
                        artist = o.optString("singerName"),
                        coverUrl = qqCover(mid),
                        publishDate = o.optString("pubTime"),
                    )
            }
        }
        val descXml = NodeHttp.getText(QQ + "/getSingerDesc?singermid=" + enc(singerMid)).orEmpty()
        val desc = extractCdata(descXml, "desc")
        val name = hot.firstOrNull()?.artist.orEmpty()
        if (name.isBlank() && hot.isEmpty() && albums.isEmpty() && desc.isBlank()) return null
        return PlatformArtist(
            platform = MusicPlatform.QQMusic,
            sourceId = singerMid,
            name = name.ifBlank { "QQ 音乐歌手" },
            avatarUrl = "https://y.gtimg.cn/music/photo_new/T001R300x300M000" + singerMid + ".jpg",
            brief = desc.take(80),
            desc = desc,
            albumCount = albums.size,
            songCount = hot.size,
            hotSongs = hot,
            albums = albums,
        )
    }

    private fun qqSong(
        o: JSONObject,
        fallbackAlbumMid: String,
        fallbackAlbum: String,
    ): Song? {
        val mid = o.optString("songmid").ifBlank { o.optString("mid") }
        if (mid.isBlank()) return null
        val name = o.optString("songname").ifBlank { o.optString("name") }.ifBlank { o.optString("title") }
        if (name.isBlank()) return null
        val albumObj = o.optJSONObject("album")
        val albumMid =
            o
                .optString("albummid")
                .ifBlank { albumObj?.optString("mid").orEmpty() }
                .ifBlank { fallbackAlbumMid }
        val albumName =
            o
                .optString("albumname")
                .ifBlank { albumObj?.optString("name").orEmpty() }
                .ifBlank { fallbackAlbum }
        val sec = o.optLong("interval", 0L)
        val singerArr = o.optJSONArray("singer")
        val singerNames = singerArr?.let { singersOf(it) }.orEmpty()
        val singerMid = singerArr?.optJSONObject(0)?.optString("mid").orEmpty()
        return Song(
            id = syntheticSongId(MusicPlatform.QQMusic, mid),
            name = name,
            artist = singerNames,
            album = albumName,
            durationMs = if (sec > 0) sec * 1000L else 210_000L,
            coverUrl = if (albumMid.isBlank()) null else qqCover(albumMid),
            platform = MusicPlatform.QQMusic,
            sourceId = mid,
            platformExtra = o.optString("songid").ifBlank { o.optString("id") },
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

    private suspend fun kugouAlbum(albumId: String): PlatformAlbum? {
        if (albumId.isBlank()) return null
        val detail = NodeHttp.get(KG + "/album/detail?id=" + enc(albumId)) ?: return null
        val d = firstObject(detail.opt("data")) ?: return null
        val name = firstNonBlank(d, "album_name", "albumName")
        if (name.isBlank()) return null
        val songs = ArrayList<Song>()
        val listJson = NodeHttp.get(KG + "/album/songs?id=" + enc(albumId) + "&page=1&pagesize=50")
        val songsArr = listJson?.optJSONObject("data")?.optJSONArray("songs")
        if (songsArr != null) {
            for (i in 0 until songsArr.length()) {
                val o = songsArr.optJSONObject(i) ?: continue
                kugouSong(o, albumId, name)?.let { songs += it }
            }
        }
        return PlatformAlbum(
            platform = MusicPlatform.Kugou,
            sourceId = albumId,
            name = name,
            artist = firstNonBlank(d, "author_name", "authorName"),
            coverUrl = kgCover(firstNonBlank(d, "sizable_cover", "cover")),
            desc = firstNonBlank(d, "intro", "description"),
            publishDate = firstNonBlank(d, "publish_date", "publishDate"),
            songs = songs,
        )
    }

    private suspend fun kugouArtist(authorId: String): PlatformArtist? {
        if (authorId.isBlank()) return null
        val detail = NodeHttp.get(KG + "/artist/detail?id=" + enc(authorId)) ?: return null
        val d = firstObject(detail.opt("data"))
        val hot = ArrayList<Song>()
        val audioJson = NodeHttp.get(KG + "/artist/audios?id=" + enc(authorId) + "&page=1&pagesize=30&sort=hot")
        val items = arrayLike(audioJson?.opt("data"))
        for (o in items) {
            kugouSong(o, "", "")?.let { hot += it }
        }
        val albums = ArrayList<PlatformAlbumRef>()
        val albumJson = NodeHttp.get(KG + "/artist/albums?id=" + enc(authorId) + "&page=1&pagesize=30")
        for (o in arrayLike(albumJson?.opt("data"))) {
            val id = firstNonBlank(o, "album_id", "albumId")
            val albumName = firstNonBlank(o, "album_name", "albumName")
            if (id.isBlank() || albumName.isBlank()) continue
            albums +=
                PlatformAlbumRef(
                    sourceId = id,
                    name = albumName,
                    coverUrl = kgCover(firstNonBlank(o, "sizable_cover", "cover")),
                    publishDate = firstNonBlank(o, "publish_date", "publishDate"),
                )
        }
        val name = d?.let { firstNonBlank(it, "author_name", "authorName") }.orEmpty()
        if (name.isBlank() && hot.isEmpty() && albums.isEmpty()) return null
        val desc = d?.let { readableIntro(firstNonBlank(it, "long_intro", "intro", "brief")) }.orEmpty()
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
    ): Song? {
        val base = o.optJSONObject("base") ?: o
        val albumInfo = o.optJSONObject("album_info") ?: JSONObject()
        val audioInfo = o.optJSONObject("audio_info") ?: o
        val hash =
            firstNonBlank(base, "hash", "FileHash")
                .ifBlank { firstNonBlank(audioInfo, "hash") }
        if (hash.isBlank()) return null
        val name = firstNonBlank(base, "audio_name", "songname", "filename", "song_name")
        if (name.isBlank()) return null
        val albumId = firstNonBlank(albumInfo, "album_id").ifBlank { firstNonBlank(o, "album_id") }.ifBlank { fallbackAlbumId }
        val albumName = firstNonBlank(albumInfo, "album_name").ifBlank { firstNonBlank(o, "album_name") }.ifBlank { fallbackAlbum }
        val artist = firstNonBlank(o, "author_name").ifBlank { authorsOf(o) }.ifBlank { firstNonBlank(base, "author_name") }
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
                ).ifBlank { firstNonBlank(base, "mixsongid", "MixSongID") },
            albumSourceId = albumId,
            artistSourceId = firstNonBlank(o, "SingerId").ifBlank { authorIdsOf(o) },
            artists =
                if (artist.isBlank()) {
                    emptyList()
                } else {
                    listOf(ArtistBrief(0L, artist, null, MusicPlatform.Kugou, firstNonBlank(o, "SingerId")))
                },
        )
    }

    // ---------------- 通用工具 ----------------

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
                val keys = value.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    keyToInt(k)?.let { _ -> value.optJSONObject(k)?.let { out += it } }
                }
                out.sortBy { o -> o.keys().asSequence().firstOrNull() ?: "" }
            }
        }
        return out
    }

    private fun keyToInt(key: String): Int? = key.toIntOrNull()

    private fun singersOf(arr: JSONArray): String {
        val names = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val n = arr.optJSONObject(i)?.optString("name").orEmpty()
            if (n.isNotBlank()) names += n
        }
        return names.joinToString("/")
    }

    private fun authorsOf(o: JSONObject): String {
        val arr = o.optJSONArray("authors") ?: return ""
        val names = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val n = arr.optJSONObject(i)?.optString("author_name").orEmpty()
            if (n.isNotBlank()) names += n
        }
        return names.joinToString("/")
    }

    private fun authorIdsOf(o: JSONObject): String {
        val arr = o.optJSONArray("authors") ?: return ""
        return arr.optJSONObject(0)?.optString("author_id").orEmpty()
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

    private fun qqCover(albumMid: String): String? =
        if (albumMid.isBlank()) {
            null
        } else {
            "https://y.gtimg.cn/music/photo_new/T002R300x300M000" + albumMid + ".jpg"
        }

    /** 酷狗封面/头像都是 {size} 模板，必须替换成具体档位。 */
    private fun kgCover(raw: String): String? {
        if (raw.isBlank()) return null
        val sized = raw.replace("{size}", "400")
        return if (sized.startsWith("http")) sized else "https://imge.kugou.com/stdmusic/400/" + sized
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

    /** 酷狗长简介是 JSON 数组字符串（[{content:...}]），取出可读文本。 */
    private fun readableIntro(raw: String): String {
        if (raw.isBlank()) return ""
        if (!raw.trimStart().startsWith("[")) return raw.trim()
        return runCatching {
            val arr = JSONArray(raw)
            val sb = StringBuilder()
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i)?.optString("content").orEmpty()
                if (c.isNotBlank()) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(c)
                }
            }
            sb.toString()
        }.getOrDefault(raw.trim())
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
