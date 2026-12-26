package com.kyant.backdrop.catalog

import androidx.compose.ui.graphics.ImageBitmap
import com.kyant.backdrop.catalog.appstore.music.AlbumBrief
import com.kyant.backdrop.catalog.appstore.music.ArtistBrief
import com.kyant.backdrop.catalog.appstore.music.ArtistStat
import com.kyant.backdrop.catalog.appstore.music.CommentItem
import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.MusicLoadError
import com.kyant.backdrop.catalog.appstore.music.MusicLoadErrorKind
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.PlayStats
import com.kyant.backdrop.catalog.appstore.music.Playlist
import com.kyant.backdrop.catalog.appstore.music.PlaylistKind
import com.kyant.backdrop.catalog.appstore.music.PlaylistOrderPolicy
import com.kyant.backdrop.catalog.appstore.music.QrStatus
import com.kyant.backdrop.catalog.appstore.music.RemoteLimits
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.SongQuality
import com.kyant.backdrop.catalog.appstore.music.SongSocial
import com.kyant.backdrop.catalog.appstore.music.SongStat
import com.kyant.backdrop.catalog.appstore.music.SongStream
import com.kyant.backdrop.catalog.appstore.music.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Thin, defensive client for a self-hosted NeteaseCloudMusicApi proxy. */
class NeteaseApi(
    private val config: AppConfig,
) : MusicApi {
    private val client =
        OkHttpClient
            .Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

    private suspend fun request(path: String): Pair<JSONObject?, MusicLoadError?> =
        withContext(Dispatchers.IO) {
            try {
                val builder = Request.Builder().url(config.serverUrl + path)
                config.cookie?.let { builder.header("Cookie", it) }
                config.proxyToken?.takeIf { it.isNotBlank() }?.let {
                    builder.header("X-ASMusic-Token", it)
                }
                client.newCall(builder.build()).execute().use { response ->
                    val text = response.body?.readBoundedText(RemoteLimits.MAX_API_JSON_BYTES).orEmpty()
                    val body = runCatching { JSONObject(text) }.getOrNull()
                    // 只按 HTTP 状态判定通用失败；业务码（如二维码 800/801、歌词 -460）
                    // 由各自接口解析，避免误伤 /login/qr/check 等非 200 正常码。
                    val failure =
                        if (response.isSuccessful) {
                            null
                        } else {
                            NeteaseErrorClassifier.classify(response.code, null)
                        }
                    if (failure != null) null to failure else body to null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null to NeteaseErrorClassifier.network()
            }
        }

    private suspend fun get(path: String): JSONObject? = request(path).first

    private suspend fun getBytes(
        url: String,
        maxBytes: Long,
    ): ByteArray? =
        withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (response.isSuccessful) {
                        response.body?.readBoundedBytes(maxBytes)
                    } else {
                        null
                    }
                }
            }.getOrNull()
        }

    override suspend fun image(
        url: String,
        maxEdge: Int,
    ): ImageBitmap? {
        val bytes = getBytes(url, RemoteLimits.MAX_IMAGE_BYTES) ?: return null
        return RemoteImageDecoder.decode(bytes, maxEdge)
    }

    // ---- QR login ----

    override suspend fun qrKey(): String? =
        get("/login/qr/key")
            ?.optJSONObject("data")
            ?.optString("unikey")
            ?.takeIf { it.isNotBlank() }

    override suspend fun qrImage(key: String): ImageBitmap? {
        val j = get("/login/qr/create?key=$key&qrimg=true") ?: return null
        val dataUrl = j.optJSONObject("data")?.optString("qrimg").orEmpty()
        val payload = dataUrl.substringAfter("base64,", "")
        if (payload.isBlank() || payload.length > 1_500_000) return null
        return runCatching {
            val bytes = android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
            RemoteImageDecoder.decode(bytes, 1024)
        }.getOrNull()
    }

    override suspend fun qrCheck(key: String): QrStatus {
        val j = get("/login/qr/check?key=$key") ?: return QrStatus(800, "网络不可用", null)
        return QrStatus(
            j.optInt("code", 800),
            j.optString("message", ""),
            j.optString("cookie", "").takeIf { it.isNotBlank() },
        )
    }

    // ---- catalogue ----

    override suspend fun search(keyword: String): SearchResults? {
        val encoded = URLEncoder.encode(keyword, "UTF-8")
        val j = get("/search?keywords=$encoded&type=1&limit=20") ?: return null
        val arr = j.optJSONObject("result")?.optJSONArray("songs") ?: return null
        val songs = (0 until arr.length()).mapNotNull { parseNeteaseSong(arr.optJSONObject(it)) }
        if (songs.isEmpty()) return null
        // The legacy search payload omits artwork; batch-fetch it from song detail.
        val missing = songs.filter { it.coverUrl == null }
        val filled =
            if (missing.isEmpty()) {
                songs
            } else {
                val ids = missing.joinToString(",") { it.id.toString() }
                val detail = get("/song/detail?ids=$ids")?.optJSONArray("songs")
                val byId = HashMap<Long, Song>()
                if (detail != null) {
                    for (i in 0 until detail.length()) {
                        parseNeteaseSong(detail.optJSONObject(i))?.let { byId[it.id] = it }
                    }
                }
                songs.map { s ->
                    val full = byId[s.id] ?: return@map s
                    s.copy(
                        coverUrl = s.coverUrl ?: full.coverUrl,
                        albumId = if (s.albumId > 0L) s.albumId else full.albumId,
                    )
                }
            }
        val artists =
            filled
                .map { ArtistBrief(it.artist.hashCode().toLong(), it.artist, it.coverUrl) }
                .distinctBy { it.name }
                .take(6)
        val albums =
            filled
                .map { AlbumBrief(it.albumId, it.album, it.artist, it.coverUrl) }
                .distinctBy { it.id }
                .take(6)
        return SearchResults(filled, artists, albums)
    }

    override suspend fun newReleases(): List<Playlist>? {
        val j = get("/personalized/newsong") ?: return null
        val arr = j.optJSONArray("result") ?: return null
        val songs =
            (0 until arr.length()).mapNotNull { i ->
                val item = arr.optJSONObject(i) ?: return@mapNotNull null
                parseNeteaseSong(item.optJSONObject("song") ?: item)
            }
        if (songs.isEmpty()) return null
        // Group by album so each slide is a real new album / single.
        return songs
            .groupBy { it.albumId }
            .entries
            .sortedByDescending { (_, list) -> list.size }
            .take(8)
            .map { (albumId, list) ->
                val head = list.first()
                Playlist(
                    id = if (albumId > 0L) albumId else head.id,
                    name = head.album.ifBlank { head.name },
                    subtitle = head.artist,
                    coverUrl = head.coverUrl,
                    songCount = list.size,
                    kind = PlaylistKind.NewRelease,
                    songs = list,
                )
            }
    }

    /** 最新专辑：本实现（JS 音源通道）没有专辑接口，返回 null 让上层回退。 */
    override suspend fun newAlbums(
        offset: Int,
        limit: Int,
    ): List<Playlist>? = null

    override suspend fun hotPlaylists(
        offset: Int,
        limit: Int,
    ): List<Playlist>? {
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)
        val j = get("/personalized/playlist?limit=$safeLimit&offset=$safeOffset") ?: return null
        val arr = j.optJSONArray("result") ?: return null
        return (0 until arr.length())
            .mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optLong("id", 0L)
                val name = o.optString("name", "")
                if (id <= 0L || name.isBlank()) return@mapNotNull null
                Playlist(
                    id = id,
                    name = name,
                    subtitle = "热门推荐",
                    coverUrl =
                        o.optString("picUrl", "").takeIf { it.isNotBlank() }
                            ?: o.optString("coverImgUrl", "").takeIf { it.isNotBlank() },
                    songCount = o.optInt("trackCount", 0),
                    kind = PlaylistKind.Custom,
                    songs = emptyList(),
                )
            }.ifEmpty { null }
    }

    override suspend fun dailySongs(): List<Song>? {
        if (config.cookie.isNullOrBlank()) return null
        val j = get("/recommend/songs") ?: return null
        val arr = j.optJSONObject("data")?.optJSONArray("dailySongs") ?: return null
        return (0 until arr.length()).mapNotNull { parseNeteaseSong(arr.optJSONObject(it)) }.ifEmpty { null }
    }

    override suspend fun personalPlaylists(): List<Playlist>? {
        if (config.cookie.isNullOrBlank()) return null
        val account = get("/user/account") ?: return null
        val uid = account.optJSONObject("account")?.optLong("id", 0L) ?: 0L
        if (uid <= 0L) return null
        val all = LinkedHashMap<Long, Playlist>()
        var offset = 0
        for (pageNo in 0 until 50) {
            val j =
                get(
                    "/user/playlist?uid=$uid&limit=${PlaylistPagingPolicy.PLAYLIST_PAGE_SIZE}&offset=$offset",
                ) ?: return null
            val arr = j.optJSONArray("playlist") ?: return null
            var added = 0
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val id = p.optLong("id", 0L)
                if (id <= 0L) continue
                val isLiked =
                    p.optInt("specialType", 0) == 5 ||
                        p.optString("name", "").contains("喜欢的音乐")
                val creatorId = p.optJSONObject("creator")?.optLong("userId", 0L) ?: p.optLong("userId", 0L)
                val subscribed = p.optBoolean("subscribed", false) || (creatorId > 0L && creatorId != uid)
                val item =
                    Playlist(
                        id = id,
                        name = p.optString("name", "歌单"),
                        subtitle = p.optJSONObject("creator")?.optString("nickname", "我的歌单") ?: "我的歌单",
                        coverUrl = p.optString("coverImgUrl", "").takeIf { it.isNotBlank() },
                        songCount = p.optInt("trackCount", 0),
                        kind = if (isLiked) PlaylistKind.Liked else PlaylistKind.Custom,
                        owned = !subscribed && (creatorId == 0L || creatorId == uid),
                        subscribed = subscribed,
                    )
                if (all.put(id, item) == null) added++
            }
            if (!PlaylistPagingPolicy.shouldContinue(
                    arr.length(),
                    added,
                    PlaylistPagingPolicy.PLAYLIST_PAGE_SIZE,
                )
            ) {
                break
            }
            offset += arr.length()
        }
        return all.values.toList().ifEmpty { null }
    }

    private suspend fun writeOk(path: String): Boolean {
        if (config.cookie.isNullOrBlank()) return false
        val (j, error) = request(path)
        if (error != null || j == null) return false
        return !j.has("code") || j.optInt("code", 0) == 200
    }

    override suspend fun createPlaylist(name: String): Long? {
        val clean = name.trim()
        if (clean.isEmpty() || config.cookie.isNullOrBlank()) return null
        val (j, error) = request("/playlist/create?name=${URLEncoder.encode(clean, "UTF-8")}&privacy=0")
        if (error != null || j == null) return null
        if (j.has("code") && j.optInt("code", 0) != 200) return null
        return j.optLong("id", 0L).takeIf { it > 0L }
            ?: j.optJSONObject("playlist")?.optLong("id", 0L)?.takeIf { it > 0L }
    }

    override suspend fun addSongToPlaylist(
        playlistId: Long,
        songId: Long,
    ): Boolean {
        if (playlistId <= 0L || songId <= 0L) return false
        if (isLikedPlaylist(playlistId)) return likeSong(songId, like = true) == true
        return writeOk("/playlist/tracks?op=add&pid=$playlistId&tracks=$songId")
    }

    override suspend fun removeSongFromPlaylist(
        playlistId: Long,
        songId: Long,
    ): Boolean {
        if (playlistId <= 0L || songId <= 0L) return false
        if (isLikedPlaylist(playlistId)) return likeSong(songId, like = false) == true
        return writeOk("/playlist/tracks?op=del&pid=$playlistId&tracks=$songId")
    }

    private suspend fun isLikedPlaylist(playlistId: Long): Boolean =
        personalPlaylists()
            ?.firstOrNull { it.kind == PlaylistKind.Liked || it.name.contains("喜欢的音乐") }
            ?.id == playlistId

    private suspend fun fetchPlaylistTrackIds(playlistId: Long): List<Long>? {
        val j = get("/playlist/detail?id=$playlistId") ?: return null
        val arr = j.optJSONObject("playlist")?.optJSONArray("trackIds") ?: return null
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.optLong("id", 0L)?.takeIf { it > 0L }
        }
    }

    override suspend fun reorderPlaylistSongs(
        playlistId: Long,
        orderedLoadedSongIds: List<Long>,
    ): Boolean {
        if (playlistId <= 0L || orderedLoadedSongIds.isEmpty()) return false
        if (orderedLoadedSongIds.any { it <= 0L }) return false
        if (config.cookie.isNullOrBlank()) return false
        val cloudIds = fetchPlaylistTrackIds(playlistId) ?: return false
        val merged = PlaylistOrderPolicy.mergeOrder(cloudIds, orderedLoadedSongIds)
        if (merged.isEmpty()) return false
        // 走 playlist/tracks 的 update 操作，和新版网易云客户端 / NeteaseCloudMusicApi 保持一致。
        return writeOk("/playlist/tracks?op=update&pid=$playlistId&tracks=${merged.joinToString(",")}")
    }

    override suspend fun setPlaylistSubscribed(
        playlistId: Long,
        subscribed: Boolean,
    ): Boolean {
        if (playlistId <= 0L) return false
        return writeOk("/playlist/subscribe?id=$playlistId&t=${if (subscribed) 1 else 2}")
    }

    override suspend fun playlistSubscribed(playlistId: Long): Boolean? {
        if (playlistId <= 0L || config.cookie.isNullOrBlank()) return null
        val j = get("/playlist/detail?id=$playlistId") ?: return null
        val playlist = j.optJSONObject("playlist") ?: return null
        return if (playlist.has("subscribed")) playlist.optBoolean("subscribed", false) else null
    }

    override suspend fun playlistSongs(id: Long): List<Song>? {
        // 歌单接口失败时绝不再回退 albumSongs(id)：同一个 id 在专辑接口是另一张唱片。
        val all = LinkedHashMap<Long, Song>()
        var offset = 0
        for (pageNo in 0 until 100) {
            val (j, error) =
                request(
                    "/playlist/track/all?id=$id&limit=${PlaylistPagingPolicy.TRACK_PAGE_SIZE}&offset=$offset",
                )
            if (error != null || j == null) return null
            val bodyError =
                NeteaseErrorClassifier.classify(
                    null,
                    j.optInt("code", 200),
                    j.optString("message").orEmpty(),
                )
            if (bodyError != null) return null
            val arr = j.optJSONArray("songs") ?: return null
            var added = 0
            for (i in 0 until arr.length()) {
                val song = parseNeteaseSong(arr.optJSONObject(i)) ?: continue
                if (all.put(song.id, song) == null) added++
            }
            if (!PlaylistPagingPolicy.shouldContinue(
                    arr.length(),
                    added,
                    PlaylistPagingPolicy.TRACK_PAGE_SIZE,
                )
            ) {
                break
            }
            offset += arr.length()
        }
        return all.values.toList()
    }

    override suspend fun albumSongs(id: Long): List<Song>? {
        val album = get("/album?id=$id") ?: return null
        val arr = album.optJSONArray("songs") ?: return null
        return (0 until arr.length()).mapNotNull { parseNeteaseSong(arr.optJSONObject(it)) }.ifEmpty { null }
    }

    override suspend fun toplists(): List<Playlist>? {
        val j = get("/toplist") ?: return null
        val arr = j.optJSONArray("list") ?: return null
        return (0 until arr.length())
            .mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optLong("id", 0L)
                val name = o.optString("name", "")
                if (id <= 0L || name.isBlank()) return@mapNotNull null
                Playlist(
                    id = id,
                    name = name,
                    subtitle = o.optString("updateFrequency", "").ifBlank { "排行榜" },
                    coverUrl = o.optString("coverImgUrl", "").takeIf { it.isNotBlank() },
                    songCount = o.optInt("trackCount", 0),
                    kind = PlaylistKind.Custom,
                    songs = emptyList(),
                )
            }.ifEmpty { null }
    }

    override suspend fun artistSongs(id: Long): List<Song>? {
        val j = get("/artist/top/song?id=$id") ?: return null
        val arr = j.optJSONArray("songs") ?: return null
        return (0 until minOf(arr.length(), 50))
            .mapNotNull { parseNeteaseSong(arr.optJSONObject(it)) }
            .ifEmpty { null }
    }

    override suspend fun albumDescription(id: Long): String? {
        val j = get("/album?id=$id") ?: return null
        val album = j.optJSONObject("album") ?: return null
        return album.optString("description", "").takeIf { it.isNotBlank() }
            ?: album.optString("briefDesc", "").takeIf { it.isNotBlank() }
    }

    override suspend fun songQualities(id: Long): List<SongQuality>? {
        val body = get("/song/detail?ids=$id") ?: return null
        val song = body.optJSONArray("songs")?.optJSONObject(0) ?: return null
        val privilege = body.optJSONArray("privileges")?.optJSONObject(0)
        return parseSongQualities(song, privilege)
    }

    override suspend fun songDetail(id: Long): Song? = songDetailResult(id).value

    override suspend fun songDetailResult(id: Long): MusicLoadResult<Song?> {
        val (j, error) = request("/song/detail?ids=[$id]")
        val bodyError =
            NeteaseErrorClassifier.classify(
                null,
                j?.optInt("code", 200),
                j?.optString("message").orEmpty(),
            )
        if (bodyError != null) return MusicLoadResult(null, bodyError)
        val song = j?.optJSONArray("songs")?.optJSONObject(0)?.let(::parseNeteaseSong)
        return MusicLoadResult(song, if (song == null) error else null)
    }

    override suspend fun lyric(id: Long): List<LyricLine>? = lyricResult(id).value.ifEmpty { null }

    override suspend fun lyricResult(id: Long): MusicLoadResult<List<LyricLine>> {
        val (j, error) = request("/lyric/new?id=$id")
        if (j == null) {
            return MusicLoadResult(
                emptyList(),
                error ?: MusicLoadError(MusicLoadErrorKind.Unknown, "获取歌词失败，请稍后重试"),
            )
        }
        val bodyError =
            NeteaseErrorClassifier.classify(
                null,
                j.optInt("code", 200),
                j.optString("message").orEmpty(),
            )
        if (bodyError != null) return MusicLoadResult(emptyList(), bodyError)
        val raw = j.optJSONObject("lrc")?.optString("lyric", "").orEmpty()
        val yrc = j.optJSONObject("yrc")?.optString("lyric", "").orEmpty()
        val tv = j.optJSONObject("tlyric")?.optString("lyric", "").orEmpty()
        var lines = parseYrc(yrc).ifEmpty { parseLrc(raw) }
        if (lines.size < 2) {
            // 纯文本歌词（新上架的歌常见）：没有时间轴，按行等分兜底。
            val duration =
                com.kyant.backdrop.catalog.appstore.music.MusicServices.state
                    .currentSong
                    ?.takeIf { it.id == id }
                    ?.durationMs ?: 240_000L
            return MusicLoadResult(parsePlainLyric(raw, duration))
        }
        if (tv.isNotBlank()) lines = withTranslations(lines, tv)
        // A single metadata line (e.g. "[00:00.000] 作词 : ...") is not a usable lyric.
        return MusicLoadResult(lines.takeIf { it.size >= 2 }.orEmpty())
    }

    override suspend fun comments(id: Long): List<CommentItem>? {
        val j = get("/comment/music?id=$id&limit=10") ?: return null
        return parseComments(j, includeHot = true, includeLatest = false)
            ?: parseComments(j, includeHot = false, includeLatest = true)
    }

    override suspend fun allComments(id: Long): List<CommentItem>? {
        val out = LinkedHashMap<Long, CommentItem>()
        var total = 0
        for (offset in 0..300 step 100) {
            val j = get("/comment/music?id=$id&limit=100&offset=$offset") ?: break
            total = j.optInt("total", total)
            parseComments(j, includeHot = offset == 0, includeLatest = true)
                ?.forEach { out[it.id] = it }
            if (out.size >= total || total <= offset + 100) break
        }
        return out.values.toList().ifEmpty { null }
    }

    override suspend fun songUrl(id: Long): String? = songUrlAt(id, "exhigh")?.url

    override suspend fun songUrlAt(
        id: Long,
        level: String,
    ): SongStream? {
        fun fromJson(
            j: JSONObject?,
            fallbackLevel: String,
        ): SongStream? {
            val first = j?.optJSONArray("data")?.optJSONObject(0) ?: return null
            val url =
                first.optString("url", "").takeIf { it.isNotBlank() && it != "null" }
                    ?: return null
            return SongStream(
                url = OfficialStreamPolicy.normalizeOfficialUrl(url),
                level = first.optString("level", "").ifBlank { fallbackLevel },
                bitrate = first.optInt("br", 0),
            )
        }
        val attempts = mutableListOf<suspend () -> SongStream?>()
        OfficialStreamPolicy.levelsFor(level).forEach { lv ->
            attempts += suspend { fromJson(get("/song/url/v1?id=$id&level=$lv"), lv) }
        }
        attempts += suspend { fromJson(get("/song/url?id=$id"), "standard") }
        return OfficialStreamPolicy.firstSuccess(
            budgetMs = OfficialStreamPolicy.TOTAL_BUDGET_MS,
            staggerMs = OfficialStreamPolicy.ATTEMPT_STAGGER_MS,
            attempts = attempts,
        )
    }

    override suspend fun profile(): UserProfile? {
        if (config.cookie.isNullOrBlank()) return null
        val j = get("/user/account") ?: return null
        val p = j.optJSONObject("profile") ?: return null
        return UserProfile(
            userId = p.optLong("userId", 0L),
            nickname = p.optString("nickname", "网易云用户"),
            avatarUrl = p.optString("avatarUrl", "").takeIf { it.isNotBlank() },
            vip = p.optInt("vipType", 0) > 0,
        )
    }

    override suspend fun stats(): PlayStats? {
        if (config.cookie.isNullOrBlank()) return null
        val j = get("/record?type=1") ?: return null
        val arr = j.optJSONArray("weekData") ?: return null
        val tops =
            (0 until minOf(arr.length(), 6)).mapNotNull { i ->
                val item = arr.optJSONObject(i) ?: return@mapNotNull null
                val song = item.optJSONObject("song") ?: return@mapNotNull null
                val artist = song.optJSONArray("artists")?.optJSONObject(0)?.optString("name", "") ?: ""
                SongStat(song.optString("name", ""), artist, item.optInt("playCount", 0))
            }
        if (tops.isEmpty()) return null
        val artists =
            tops
                .groupBy { it.artist }
                .map { (artist, list) -> ArtistStat(artist, list.sumOf { it.plays }) }
                .sortedByDescending { it.plays }
                .take(6)
        return PlayStats(
            totalPlays = tops.sumOf { it.plays },
            todayMinutes = 0,
            weekMinutes = 0,
            streakDays = 0,
            topSongs = tops,
            topArtists = artists,
            hourly = List(24) { 0 },
            local = false,
        )
    }

    // ---- helpers ----

    /** The public proxy has no like-count route; only the comment total is available. */
    override suspend fun songSocial(id: Long): SongSocial? {
        val j = get("/comment/music?id=$id&limit=1") ?: return null
        val total = j.optInt("total", -1)
        return if (total >= 0) SongSocial(likeCount = -1, commentCount = total) else null
    }

    override suspend fun likeSong(
        id: Long,
        like: Boolean,
    ): Boolean? = null

    override suspend fun artistAlbums(id: Long): List<Playlist>? = null

    private fun parseSong(j: JSONObject?): Song? = parseNeteaseSong(j)
}
