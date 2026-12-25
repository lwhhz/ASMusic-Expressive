package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.AlbumBrief
import com.kyant.backdrop.catalog.appstore.music.ArtistBrief
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * 走内置 Node 服务的搜索客户端（M3/T8）。
 *
 * 只做「上游 JSON → Song / 搜索分组」的映射：
 *  - QQ 搜索走 asmusic-host 的 `/asmusic/search`（musicu.fcg，需 `/asmusic/restore`
 *    同步到 Node 的登录 cookie）；`file.media_mid` 写入 platformExtra（取流 mediaId），
 *    songmid 写入 sourceId；QQ 没有独立搜索分组接口，专辑/艺人由 SearchMerger 反推；
 *  - 酷狗搜索走 `/search`（`type=song|album|author`），登录 cookie 与设备 dfid 通过
 *    Authorization 头传入（不进 URL 日志）；上游 152 映射为“登录已失效”；
 *  - 上游字段名不稳定/有多个版本，因此每个字段都带候选键兜底。
 */
internal object NodeSearch {
    private const val QQ_BASE = "http://127.0.0.1:32124"
    private const val KG_BASE = "http://127.0.0.1:32125"
    private const val QQ_CODE_LOGIN_REQUIRED = 2001
    private const val KG_LOGIN_EXPIRED_CODE = 152
    private const val KG_GROUP_LIMIT = 10
    internal const val QQ_LOGIN_REQUIRED_MESSAGE = "QQ 音乐搜索需要先登录，请先在账号页登录 QQ 音乐"
    internal const val KUGOU_LOGIN_EXPIRED_MESSAGE = "酷狗登录已失效，请重新登录"
    private val highlightTag = Regex("</?em>", RegexOption.IGNORE_CASE)

    /** Returns null when the local service or upstream request failed; empty list is a real no-result. */
    suspend fun qq(
        keyword: String,
        limit: Int = 20,
        baseUrl: String = QQ_BASE,
    ): List<Song>? {
        // musicu.fcg 的请求体（comm 登录字段）由 asmusic-host 组装：cookie 只在 Node 侧，
        // 避免把登录凭据再复制一份到搜索调用方。
        val body = JSONObject().put("keyword", keyword).put("limit", limit).toString()
        val json = NodeHttp.postJson(baseUrl + "/asmusic/search", body) ?: return null
        val code = json.optInt("code", -1)
        if (code == QQ_CODE_LOGIN_REQUIRED) throw PlatformSearchException(QQ_LOGIN_REQUIRED_MESSAGE)
        if (code != 0) return null
        return parseQqSearch(json.optJSONObject("data"))
    }

    /** 解析 musicu.fcg 的 `req.data`（`body.item_song[]`）；结构缺失返回 null。 */
    internal fun parseQqSearch(data: JSONObject?): List<Song>? {
        val list = data?.optJSONObject("body")?.optJSONArray("item_song") ?: return null
        val songs = ArrayList<Song>(list.length())
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val mid = firstNonBlank(o, "mid", "songmid")
            if (mid.isBlank()) continue
            val album = o.optJSONObject("album")
            val albumMid = firstNonBlank(album, "mid", "albummid").ifBlank { o.optString("albummid") }
            val cover =
                albumMid.takeIf { it.isNotBlank() }?.let {
                    "https://y.gtimg.cn/music/photo_new/T002R300x300M000$it.jpg"
                }
            // 取流（/getMusicPlay）必须传 mediaId=file.media_mid，不能用 songmid 兜底，
            // 缺失时才退回 songmid（与旧缓存格式保持可解析）。
            val mediaMid = firstNonBlank(o.optJSONObject("file"), "media_mid").ifBlank { mid }
            val seconds = o.optLong("interval", 0L)
            songs +=
                Song(
                    id = syntheticSongId(MusicPlatform.QQMusic, mid),
                    name = clean(firstNonBlank(o, "name", "title", "songname")),
                    artist = clean(singersOf(o)).ifBlank { clean(o.optString("singername")) },
                    album = clean(firstNonBlank(album, "name", "title")).ifBlank { clean(o.optString("albumname")) },
                    durationMs = if (seconds > 0) seconds * 1000L else 210_000L,
                    coverUrl = cover,
                    platform = MusicPlatform.QQMusic,
                    sourceId = mid,
                    platformExtra = mediaMid,
                    albumSourceId = albumMid,
                    artistSourceId = firstSingerMid(o),
                )
        }
        return songs
    }

    /** 只要歌曲列表的轻量入口（兼容旧调用）；需要酷狗专辑/歌手分组时用 [kugouResults]。 */
    suspend fun kugou(
        keyword: String,
        limit: Int = 20,
        cookie: String? = null,
        baseUrl: String = KG_BASE,
    ): List<Song>? {
        val url = kgSearchUrl(baseUrl, "song", keyword, limit)
        return parseKugouSearch(checkedKugouJson(kgGet(url, authHeaders(cookie))))
    }

    /**
     * 酷狗完整搜索：歌曲 + 上游专辑/艺人分组（`type=album` / `type=author` 已实测稳定）。
     * 歌曲请求失败返回 null（152 会抛 [PlatformSearchException] 交给聚合层展示）；
     * 分组请求失败只降级为空分组，不影响歌曲结果。
     */
    suspend fun kugouResults(
        keyword: String,
        limit: Int = 20,
        cookie: String? = null,
        baseUrl: String = KG_BASE,
    ): SearchResults? {
        val headers = authHeaders(cookie)
        val songsJson =
            checkedKugouJson(kgGet(kgSearchUrl(baseUrl, "song", keyword, limit), headers))
                ?: return null
        val songs = parseKugouSearch(songsJson) ?: return null
        val groups =
            coroutineScope {
                val albums =
                    async {
                        kgGroupOrEmpty(baseUrl, kgSearchUrl(baseUrl, "album", keyword, KG_GROUP_LIMIT), headers) {
                            parseKugouAlbums(it)
                        }
                    }
                val artists =
                    async {
                        kgGroupOrEmpty(baseUrl, kgSearchUrl(baseUrl, "author", keyword, KG_GROUP_LIMIT), headers) {
                            parseKugouArtists(it)
                        }
                    }
                albums.await() to artists.await()
            }
        return SearchResults(songs = songs, albums = groups.first, artists = groups.second)
    }

    internal fun parseKugouSearch(json: JSONObject?): List<Song>? {
        val list: JSONArray = json?.optJSONObject("data")?.optJSONArray("lists") ?: return null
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

    /** 酷狗 `type=album` 搜索：`data.lists[]` 使用小写 `albumid/albumname/singer/img`。 */
    internal fun parseKugouAlbums(json: JSONObject?): List<AlbumBrief> {
        val list = json?.optJSONObject("data")?.optJSONArray("lists") ?: return emptyList()
        val albums = ArrayList<AlbumBrief>(list.length())
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val id = firstNonBlank(o, "albumid", "album_id", "albumId").trim()
            val name = clean(firstNonBlank(o, "albumname", "album_name", "albumName"))
            if (id.isBlank() || name.isBlank()) continue
            val artist =
                clean(firstNonBlank(o, "singer", "singername", "author_name")).ifBlank {
                    namesOf(o.optJSONArray("singers"), "name")
                }
            albums +=
                AlbumBrief(
                    id = id.toLongOrNull() ?: syntheticSongId(MusicPlatform.Kugou, "album:" + id),
                    name = name,
                    artist = artist,
                    coverUrl = kugouImage(firstNonBlank(o, "img", "cover", "sizable_cover"), "240"),
                    platform = MusicPlatform.Kugou,
                    sourceId = id,
                )
        }
        return albums
    }

    /** 酷狗 `type=author` 搜索：`data.lists[]` 使用 PascalCase `AuthorId/AuthorName/Avatar`。 */
    internal fun parseKugouArtists(json: JSONObject?): List<ArtistBrief> {
        val list = json?.optJSONObject("data")?.optJSONArray("lists") ?: return emptyList()
        val artists = ArrayList<ArtistBrief>(list.length())
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val id = firstNonBlank(o, "AuthorId", "author_id", "authorId", "singerid").trim()
            val name = clean(firstNonBlank(o, "AuthorName", "author_name", "authorName", "singer"))
            if (id.isBlank() || name.isBlank()) continue
            val avatar =
                firstNonBlank(o, "Avatar", "avatar").ifBlank {
                    firstNonBlank(o, "FirstFrameImage", "first_frame_image")
                }
            artists +=
                ArtistBrief(
                    id = id.toLongOrNull() ?: syntheticSongId(MusicPlatform.Kugou, "artist:" + id),
                    name = name,
                    coverUrl = kugouImage(avatar, "240"),
                    platform = MusicPlatform.Kugou,
                    sourceId = id,
                )
        }
        return artists
    }

    private suspend fun <T> kgGroupOrEmpty(
        baseUrl: String,
        url: String,
        headers: Map<String, String>,
        parse: (JSONObject) -> List<T>,
    ): List<T> =
        try {
            val json = checkedKugouJson(kgGet(url, headers))
            if (json == null) emptyList() else parse(json)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            emptyList()
        }

    private suspend fun kgGet(
        url: String,
        headers: Map<String, String>,
    ): NodeHttpResponse? = NodeHttp.getResponse(url, headers)

    /** 酷狗上游业务错误：152 表示登录凭证失效；其它非 0 错误按请求失败处理。 */
    private fun checkedKugouJson(response: NodeHttpResponse?): JSONObject? {
        val json = response?.json ?: return null
        val errorCode = kugouErrorCode(json)
        if (errorCode == KG_LOGIN_EXPIRED_CODE) throw PlatformSearchException(KUGOU_LOGIN_EXPIRED_MESSAGE)
        if (response.code !in 200..299 || errorCode != 0) return null
        return json
    }

    private fun kugouErrorCode(json: JSONObject): Int {
        val explicit =
            listOf("error_code", "errcode")
                .map { json.optInt(it, 0) }
                .firstOrNull { it != 0 }
        if (explicit != null) return explicit
        return if (json.has("status") && json.optInt("status", 1) == 0) -1 else 0
    }

    private fun kgSearchUrl(
        baseUrl: String,
        type: String,
        keyword: String,
        limit: Int,
    ): String =
        baseUrl + "/search?type=" + type + "&keywords=" + encode(keyword) +
            "&pagesize=" + limit.coerceIn(1, 50) + "&page=1"

    private fun authHeaders(cookie: String?): Map<String, String> =
        cookie?.takeIf { it.isNotBlank() }?.let { mapOf("Authorization" to it) }.orEmpty()

    /** QQ 第一位歌手的 mid（歌手页需要）。 */
    private fun firstSingerMid(o: JSONObject): String {
        val arr = o.optJSONArray("singer") ?: return ""
        return arr.optJSONObject(0)?.optString("mid").orEmpty()
    }

    /** 酷狗歌手 id：SingerId 在 /search 里是数字数组，其次 Singers JSON 里的第一个 id。 */
    private fun kgArtistId(o: JSONObject): String {
        o.optJSONArray("SingerId")?.let { arr ->
            for (i in 0 until arr.length()) {
                val id = arr.optString(i).trim()
                if (id.isNotBlank()) return id
            }
        }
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

    private fun namesOf(
        arr: JSONArray?,
        key: String,
    ): String {
        if (arr == null) return ""
        val names = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val name = arr.optJSONObject(i)?.optString(key).orEmpty()
            if (name.isNotBlank()) names += name
        }
        return names.joinToString("/")
    }

    private fun coverOf(o: JSONObject): String? {
        val image = firstNonBlank(o, "Image", "AlbumImage", "imgurl")
        return kugouImage(image, "240")
    }

    /**
     * 酷狗图片统一升 https 并替换 `{size}` 档位：上游返回的 `http://imge.kugou.com/...`
     * 会被系统明文 HTTP 策略拦截，也会出现未替换的模板 URL。
     */
    private fun kugouImage(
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

    private fun firstNonBlank(
        o: JSONObject?,
        vararg keys: String,
    ): String {
        if (o == null) return ""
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

    /** musicu.fcg 的 highlight=1 会给歌名/专辑名包 `<em>`，展示前统一剥掉。 */
    private fun clean(value: String): String = value.replace(highlightTag, "").trim()

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
