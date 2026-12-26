package com.kyant.backdrop.catalog.lyrics

import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

private fun JSONArray?.objects(): List<JSONObject> {
    if (this == null) return emptyList()
    val out = ArrayList<JSONObject>(length())
    for (i in 0 until length()) optJSONObject(i)?.let { out += it }
    return out
}

private fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    val out = ArrayList<String>(length())
    for (i in 0 until length()) optString(i).trim().takeIf { it.isNotEmpty() }?.let { out += it }
    return out
}

/**
 * 网易云歌词源：
 * - 网易云歌曲走精确 ID（YRC 逐字 + tlyric 翻译，复用既有直连解析）；
 * - 其它平台歌曲按「标题 + 歌手」搜索候选，经硬门槛评分后取最高分候选的逐字歌词。
 *   优先复用已登录的网易云搜索回调（能搜到版权原曲），失败或为空再退回公开 web 搜索接口。
 */
internal class NeteaseLyricProvider(
    private val http: LyricHttp,
    private val fetchById: suspend (Long) -> MusicLoadResult<List<LyricLine>>,
    private val searchSongs: (suspend (String) -> List<Song>)? = null,
) : LyricProvider {
    override val id: String = "netease"

    private data class Candidate(
        val id: Long,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val score: Double,
    )

    private suspend fun tryFetch(candidateId: Long): List<LyricLine>? {
        val result = fetchById(candidateId)
        val error = result.error
        if (error != null && result.value.isEmpty()) {
            throw LyricHttpException(error.message)
        }
        return result.value.takeIf { it.isNotEmpty() }
    }

    override suspend fun fetch(query: LyricQuery): LyricOffer? {
        if (query.platform == MusicPlatform.Netease) {
            val exactId = query.sourceId.toLongOrNull() ?: query.songId.takeIf { it > 0L }
            if (exactId != null) {
                val lines = tryFetch(exactId)
                if (!lines.isNullOrEmpty()) {
                    return LyricOffer(lines, exact = true, score = 1.0, source = "netease")
                }
            }
        }
        if (query.title.isBlank()) return null
        val keyword = listOf(query.title, query.artist).filter { it.isNotBlank() }.joinToString(" ")
        val candidates = ArrayList<Candidate>()

        // 1) 已登录的网易云搜索（可选）
        if (searchSongs != null) {
            val search = searchSongs
            val found =
                try {
                    withTimeoutOrNull(2_200L) { search.invoke(keyword) }.orEmpty()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    emptyList()
                }
            for (song in found) {
                if (song.platform != MusicPlatform.Netease) continue
                val id = song.sourceId.toLongOrNull() ?: song.id
                if (id <= 0L) continue
                val match = LyricMatchPolicy.evaluate(query, song.name, song.artist, song.durationMs)
                if (match.accepted) candidates += Candidate(id, song.name, song.artist, song.durationMs, match.score)
            }
        }

        // 2) 公开 web 搜索（免登录）
        if (candidates.isEmpty()) {
            val url =
                "https://music.163.com/api/search/get/web?csrf_token=&s=" +
                    urlEncode(keyword) +
                    "&type=1&offset=0&total=true&limit=20"
            val body =
                http.getText(
                    url,
                    headers = mapOf("Referer" to "https://music.163.com/", "Accept" to "application/json"),
                )
            val songs = runCatching { JSONObject(body).optJSONObject("result")?.optJSONArray("songs") }.getOrNull()
            for (item in songs.objects()) {
                val id = item.optLong("id", 0L)
                if (id <= 0L) continue
                val title = item.optString("name")
                val artist = item.optJSONArray("artists").objects().joinToString("/") { it.optString("name").trim() }
                val duration = item.optLong("duration", 0L)
                val match = LyricMatchPolicy.evaluate(query, title, artist, duration)
                if (match.accepted) candidates += Candidate(id, title, artist, duration, match.score)
            }
        }

        val best =
            candidates
                .sortedWith(compareByDescending<Candidate> { it.score }.thenByDescending { it.durationMs })
                .firstOrNull() ?: return null
        val lines = tryFetch(best.id) ?: return null
        return LyricOffer(lines, exact = false, score = best.score, source = "netease")
    }
}

/** QQ 音乐歌词源：musicu 直连 GetPlayLyricInfo 取 QRC 逐字（含翻译），失败时按元数据搜索其它 QQ 版本。 */
internal class QqLyricProvider(
    private val http: LyricHttp,
) : LyricProvider {
    override val id: String = "qq"

    private data class Candidate(
        val mid: String,
        val numericId: Long,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val score: Double,
    )

    private suspend fun fetchQrc(
        mid: String,
        numericId: Long,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
    ): List<LyricLine>? {
        val comm =
            JSONObject()
                .put("ct", "11")
                .put("cv", "1003006")
                .put("v", "1003006")
                .put("os_ver", "15")
                .put("phonetype", "24122RKC7C")
                .put("tmeAppID", "qqmusiclight")
                .put("nettype", "NETWORK_WIFI")
        val param =
            JSONObject()
                .put("songID", if (numericId > 0L) numericId else 0L)
                .put("songMID", mid)
                .put("songName", Base64Codec.encodeText(title))
                .put("albumName", Base64Codec.encodeText(album))
                .put("singerName", Base64Codec.encodeText(artist))
                .put("crypt", 1)
                .put("qrc", 1)
                .put("trans", 1)
                .put("roma", 1)
                .put("cv", 2111)
                .put("ct", 19)
                .put("lrc_t", 0)
                .put("qrc_t", 0)
                .put("roma_t", 0)
                .put("trans_t", 0)
                .put("type", 0)
                .put("interval", (durationMs / 1000L).coerceAtLeast(0L))
        val payload =
            JSONObject()
                .put("comm", comm)
                .put(
                    "req_0",
                    JSONObject()
                        .put("module", "music.musichallSong.PlayLyricInfo")
                        .put("method", "GetPlayLyricInfo")
                        .put("param", param),
                )
        val body =
            http.postJson(
                "https://u.y.qq.com/cgi-bin/musicu.fcg",
                payload.toString(),
                headers = mapOf("Referer" to "https://y.qq.com/", "Accept" to "application/json"),
            )
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val data = root.optJSONObject("req_0")?.optJSONObject("data") ?: return null
        val lyric = data.optString("lyric")
        if (lyric.isBlank()) return null
        val trans = data.optString("trans").takeIf { it.isNotBlank() }
        return QqLyrics.parse(lyric, trans).takeIf { it.isNotEmpty() }
    }

    override suspend fun fetch(query: LyricQuery): LyricOffer? {
        if (query.platform == MusicPlatform.QQMusic && query.sourceId.isNotBlank()) {
            val lines =
                fetchQrc(
                    mid = query.sourceId,
                    numericId = query.numericId?.toLongOrNull() ?: 0L,
                    title = query.title,
                    artist = query.artist,
                    album = query.album,
                    durationMs = query.durationMs,
                )
            if (!lines.isNullOrEmpty()) return LyricOffer(lines, exact = true, score = 1.0, source = "qq")
        }
        if (query.title.isBlank()) return null
        val keyword = listOf(query.title, query.artist).filter { it.isNotBlank() }.joinToString(" ")
        val url =
            "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?format=json&aggr=1&cr=1&new_json=1" +
                "&w=" +
                urlEncode(keyword) +
                "&n=10&p=1"
        val body =
            http.getText(
                url,
                headers = mapOf("Referer" to "https://y.qq.com/", "Accept" to "application/json"),
            )
        val list =
            runCatching {
                JSONObject(body).optJSONObject("data")?.optJSONObject("song")?.optJSONArray("list")
            }.getOrNull()
        val candidates = ArrayList<Candidate>()
        for (item in list.objects()) {
            val mid = item.optString("mid").trim()
            if (mid.isEmpty()) continue
            val title = item.optString("name").trim()
            val artist = item.optJSONArray("singer").objects().joinToString("/") { it.optString("name").trim() }
            val album =
                item
                    .optJSONObject("album")
                    ?.optString("name")
                    .orEmpty()
                    .trim()
            val seconds = item.optLong("interval", 0L)
            val durationMs = if (seconds > 0L) seconds * 1000L else 0L
            val match = LyricMatchPolicy.evaluate(query, title, artist, durationMs)
            if (!match.accepted) continue
            candidates += Candidate(mid, item.optLong("id", 0L), title, artist, album, durationMs, match.score)
        }
        val best =
            candidates
                .sortedWith(compareByDescending<Candidate> { it.score }.thenByDescending { it.durationMs })
                .firstOrNull() ?: return null
        val lines =
            fetchQrc(best.mid, best.numericId, best.title, best.artist, best.album, query.durationMs)
                ?: return null
        return LyricOffer(lines, exact = false, score = best.score, source = "qq")
    }
}

/** 酷狗歌词源：KRC 候选检索 + 下载解码；同平台精确 hash 查询优先，跨平台按候选元数据评分。 */
internal class KugouLyricProvider(
    private val http: LyricHttp,
) : LyricProvider {
    override val id: String = "kugou"

    private data class Candidate(
        val id: String,
        val accessKey: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val exact: Boolean,
        val score: Double,
    )

    private suspend fun download(
        id: String,
        accessKey: String,
    ): List<LyricLine> {
        val url =
            "https://lyrics.kugou.com/download?ver=1&client=pc&id=" +
                urlEncode(id) +
                "&accesskey=" +
                urlEncode(accessKey) +
                "&fmt=krc&charset=utf8"
        val body = http.getText(url, headers = mapOf("Referer" to "https://www.kugou.com/"))
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val content = root.optString("content")
        if (content.isBlank()) return emptyList()
        return KrcLyrics.decodeAndParse(content, root.optInt("contenttype", 0))
    }

    override suspend fun fetch(query: LyricQuery): LyricOffer? {
        if (query.title.isBlank()) return null
        val keyword = listOf(query.title, query.artist).filter { it.isNotBlank() }.joinToString(" ")
        val exactHash = if (query.platform == MusicPlatform.Kugou) query.sourceId else ""
        val url =
            "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi" +
                "&keyword=" +
                urlEncode(keyword) +
                "&duration=" +
                query.durationMs.coerceAtLeast(0L) +
                "&hash=" +
                urlEncode(exactHash) +
                "&hash="
        val body = http.getText(url, headers = mapOf("Referer" to "https://www.kugou.com/"))
        val candidatesJson =
            runCatching { JSONObject(body).optJSONArray("candidates") }.getOrNull() ?: return null
        val candidates = ArrayList<Candidate>()
        var index = 0
        for (item in candidatesJson.objects()) {
            val id = item.optString("id").trim()
            val accessKey = item.optString("accesskey").trim()
            if (id.isEmpty() || accessKey.isEmpty()) {
                index++
                continue
            }
            val title = item.optString("song").trim()
            val artist = item.optString("singer").trim()
            val duration = item.optLong("duration", 0L)
            val exact = exactHash.isNotBlank() && index == 0
            if (exact) {
                val metadataUsable = title.isNotBlank() && artist.isNotBlank()
                val match = if (metadataUsable) LyricMatchPolicy.evaluate(query, title, artist, duration) else null
                if (!metadataUsable || match?.accepted == true) {
                    candidates += Candidate(id, accessKey, title, artist, duration, exact = true, score = 1.0)
                }
            } else {
                val match = LyricMatchPolicy.evaluate(query, title, artist, duration)
                if (match.accepted) {
                    candidates += Candidate(id, accessKey, title, artist, duration, exact = false, score = match.score)
                }
            }
            index++
        }
        val ordered =
            candidates.sortedWith(
                compareByDescending<Candidate> { it.exact }.thenByDescending { it.score },
            )
        for (candidate in ordered.take(2)) {
            val lines = download(candidate.id, candidate.accessKey)
            if (lines.isNotEmpty()) {
                return LyricOffer(lines, candidate.exact, candidate.score, "kugou")
            }
        }
        return null
    }
}

/** AMLL TTML DB：公开 API 搜索 + TTML 逐字；平台 ID 能对上（如网易云 ncmMusicIds）时视为精确命中。 */
internal class AmllLyricProvider(
    private val http: LyricHttp,
) : LyricProvider {
    override val id: String = "amll"

    private data class Candidate(
        val id: String,
        val exact: Boolean,
        val score: Double,
    )

    override suspend fun fetch(query: LyricQuery): LyricOffer? {
        if (query.title.isBlank()) return null
        val url =
            "https://api.amll.dev/v1/lyrics/search?musicName=" +
                urlEncode(query.title) +
                "&artistName=" +
                urlEncode(query.artist)
        val body = http.getText(url, headers = mapOf("Accept" to "application/json"))
        val items =
            runCatching {
                JSONObject(body).optJSONObject("data")?.optJSONArray("items")
            }.getOrNull() ?: return null
        val candidates = ArrayList<Candidate>()
        for (item in items.objects()) {
            val id = item.optString("id").trim()
            if (id.isEmpty()) continue
            val titles = item.optJSONArray("musicNames").strings()
            val artists = item.optJSONArray("artistNames").strings()
            val ncmIds = item.optJSONArray("ncmMusicIds").strings()
            val qqIds = item.optJSONArray("qqMusicIds").strings()
            val exact =
                (query.platform == MusicPlatform.Netease && query.sourceId in ncmIds) ||
                    (query.platform == MusicPlatform.QQMusic && query.numericId != null && query.numericId in qqIds)
            if (exact) {
                candidates += Candidate(id, exact = true, score = 1.0)
                continue
            }
            val match =
                LyricMatchPolicy.evaluate(
                    query = query,
                    candidateTitle = titles.joinToString("/"),
                    candidateArtist = artists.joinToString("/"),
                    candidateDurationMs = 0L,
                )
            if (match.accepted) candidates += Candidate(id, exact = false, score = match.score)
        }
        val best =
            candidates
                .sortedWith(compareByDescending<Candidate> { it.exact }.thenByDescending { it.score })
                .firstOrNull() ?: return null
        val detailUrl = "https://api.amll.dev/v1/lyrics/get?id=" + urlEncode(best.id) + "&format=ttml"
        val detailBody = http.getText(detailUrl, headers = mapOf("Accept" to "application/json"))
        val ttml =
            runCatching {
                JSONObject(detailBody).optJSONObject("data")?.optString("lyrics")
            }.getOrNull().orEmpty()
        if (ttml.isBlank()) return null
        val lines = TtmlParser.parse(ttml)
        if (lines.isEmpty()) return null
        return LyricOffer(lines, exact = best.exact, score = best.score, source = "amll")
    }
}
