package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * 走内置 Node 服务的搜索客户端（M3/T8）。
 *
 * 只做「上游 JSON → Song」的映射：
 *  - QQ 的 songmid、酷狗的 FileHash 都是字符串，统一折成合成 id（见 syntheticSongId）；
 *  - 上游字段名不稳定/有多个版本，因此每个字段都带候选键兜底。
 */
internal object NodeSearch {
    private const val QQ_BASE = "http://127.0.0.1:32124"
    private const val KG_BASE = "http://127.0.0.1:32125"

    /** Returns null when the local service or upstream request failed; empty list is a real no-result. */
    suspend fun qq(
        keyword: String,
        limit: Int = 20,
    ): List<Song>? {
        val url =
            QQ_BASE + "/getSearchByKey?key=" + encode(keyword) +
                "&limit=" + limit + "&page=1&catZhida=1"
        val json = NodeHttp.get(url) ?: return null
        val list =
            json
                .optJSONObject("response")
                ?.optJSONObject("data")
                ?.optJSONObject("song")
                ?.optJSONArray("list") ?: return null
        val songs = ArrayList<Song>(list.length())
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val mid = o.optString("songmid").ifBlank { o.optString("songmid") }
            if (mid.isBlank()) continue
            val albumMid = o.optString("albummid")
            val cover =
                if (albumMid.isBlank()) {
                    null
                } else {
                    "https://y.gtimg.cn/music/photo_new/T002R300x300M000" + albumMid + ".jpg"
                }
            val seconds = o.optLong("interval", 0L)
            songs +=
                Song(
                    id = syntheticSongId(MusicPlatform.QQMusic, mid),
                    name = o.optString("songname").ifBlank { o.optString("title") },
                    artist = singersOf(o).ifBlank { o.optString("singername") },
                    album = o.optString("albumname"),
                    durationMs = if (seconds > 0) seconds * 1000L else 210_000L,
                    coverUrl = cover,
                    platform = MusicPlatform.QQMusic,
                    sourceId = mid,
                    platformExtra = o.optString("songid"),
                    albumSourceId = albumMid,
                    artistSourceId = firstSingerMid(o),
                )
        }
        return songs
    }

    /** Returns null when the local service or upstream request failed; empty list is a real no-result. */
    suspend fun kugou(
        keyword: String,
        limit: Int = 20,
    ): List<Song>? {
        val url = KG_BASE + "/search?keywords=" + encode(keyword) + "&limit=" + limit
        val json = NodeHttp.get(url) ?: return null
        val list: JSONArray = json.optJSONObject("data")?.optJSONArray("lists") ?: return null
        val songs = ArrayList<Song>(list.length())
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val hash = firstNonBlank(o, "FileHash", "HQFileHash", "SQFileHash", "ResFileHash")
            if (hash.isBlank()) continue
            val seconds = firstLong(o, "Duration", "HQDuration")
            songs +=
                Song(
                    id = syntheticSongId(MusicPlatform.Kugou, hash),
                    name = firstNonBlank(o, "SongName", "FileName", "SortName"),
                    artist = firstNonBlank(o, "SingerName", "SingerNames"),
                    album = firstNonBlank(o, "AlbumName", "Remark"),
                    durationMs = if (seconds > 0) seconds * 1000L else 210_000L,
                    coverUrl = coverOf(o),
                    platform = MusicPlatform.Kugou,
                    sourceId = hash,
                    platformExtra = firstNonBlank(o, "MixSongID", "EMixSongID", "mixsongid"),
                    albumSourceId = firstNonBlank(o, "AlbumID"),
                    artistSourceId = kgArtistId(o),
                )
        }
        return songs
    }

    /** QQ 第一位歌手的 mid（歌手页需要）。 */
    private fun firstSingerMid(o: JSONObject): String {
        val arr = o.optJSONArray("singer") ?: return ""
        return arr.optJSONObject(0)?.optString("mid").orEmpty()
    }

    /** 酷狗歌手 id：优先 SingerId，其次 Singers JSON 里的第一个 id。 */
    private fun kgArtistId(o: JSONObject): String {
        val direct = firstNonBlank(o, "SingerId")
        if (direct.isNotBlank()) return direct
        val raw = firstNonBlank(o, "Singers")
        if (raw.isBlank()) return ""
        return runCatching {
            org.json
                .JSONArray(raw)
                .optJSONObject(0)
                ?.let {
                    firstNonBlank(it, "id", "singerid")
                }.orEmpty()
        }.getOrDefault("")
    }

    private fun singersOf(o: JSONObject): String {
        val arr = o.optJSONArray("singer") ?: return ""
        val names = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val name = arr.optJSONObject(i)?.optString("name").orEmpty()
            if (name.isNotBlank()) names += name
        }
        return names.joinToString("/")
    }

    private fun coverOf(o: JSONObject): String? {
        val image = firstNonBlank(o, "Image", "AlbumImage", "imgurl")
        if (image.isBlank()) return null
        // 酷狗返回的是模板 URL：http://imge.kugou.com/stdmusic/{size}/...，
        // 必须把 {size} 换成具体档位，否则客户端拿到的是带花括号的非法地址（封面显示不出来）。
        val sized = image.replace("{size}", "240")
        return if (sized.startsWith("http")) sized else "https://imge.kugou.com/stdmusic/240/" + sized
    }

    private fun firstNonBlank(
        o: JSONObject,
        vararg keys: String,
    ): String {
        keys.forEach { key ->
            val value = o.optString(key)
            if (value.isNotBlank()) return value
        }
        return ""
    }

    private fun firstLong(
        o: JSONObject,
        vararg keys: String,
    ): Long {
        keys.forEach { key ->
            val value = o.optLong(key, 0L)
            if (value > 0L) return value
        }
        return 0L
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
