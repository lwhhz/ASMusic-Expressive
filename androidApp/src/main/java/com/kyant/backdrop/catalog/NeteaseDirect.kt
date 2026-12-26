package com.kyant.backdrop.catalog

import androidx.compose.ui.graphics.ImageBitmap
import com.kyant.backdrop.catalog.appstore.music.AlbumBrief
import com.kyant.backdrop.catalog.appstore.music.ArtistBrief
import com.kyant.backdrop.catalog.appstore.music.ArtistInfo
import com.kyant.backdrop.catalog.appstore.music.ArtistStat
import com.kyant.backdrop.catalog.appstore.music.CommentActionResult
import com.kyant.backdrop.catalog.appstore.music.CommentItem
import com.kyant.backdrop.catalog.appstore.music.CommentPage
import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.MusicLoadError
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
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Direct client for music.163.com — no PC-side proxy required.
 *
 * Requests are encrypted locally with [NeteaseCrypto] and sent to the official
 * endpoints, so scanning the QR code from the Netease app is enough to sign in
 * on a phone that has no access to a dev machine.
 */
class NeteaseDirect(
    private val config: AppConfig,
) : MusicApi {
    private val client =
        OkHttpClient
            .Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

    private data class Resp(
        val body: JSONObject?,
        val setCookies: List<String>,
        val failure: MusicLoadError? = null,
    )

    // ---- cookie plumbing ----

    private fun userCookie(): Map<String, String> {
        val raw = config.cookie ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        raw.split(';').forEach { part ->
            val i = part.indexOf('=')
            if (i > 0) out[part.substring(0, i).trim()] = part.substring(i + 1).trim()
        }
        return out
    }

    private fun baseCookie(): LinkedHashMap<String, String> {
        val p = config.deviceProfile
        val map =
            linkedMapOf(
                "__remember_me" to "true",
                "ntes_kaola_ad" to "1",
                "_ntes_nuid" to p.nuid,
                "_ntes_nnid" to "${p.nuid},${p.createdAt}",
                "WNMCID" to "${p.wnmcid}.${p.createdAt}.01.0",
                "WEVNSM" to "1.0.0",
                "osver" to "Microsoft-Windows-10-Professional-build-19045-64bit",
                "deviceId" to p.deviceId,
                "os" to "pc",
                "channel" to "netease",
                "appver" to APP_VER,
            )
        map.putAll(userCookie())
        return map
    }

    private fun cookieHeader(map: Map<String, String>): String =
        map.entries.joinToString("; ") {
            "${java.net.URLEncoder.encode(it.key, "UTF-8")}=${java.net.URLEncoder.encode(it.value, "UTF-8")}"
        }

    // ---- transports ----

    private fun responseFailure(
        httpCode: Int,
        body: JSONObject?,
    ): MusicLoadError? =
        NeteaseErrorClassifier.classify(
            httpCode = httpCode,
            bodyCode = body?.optInt("code", 200),
            bodyMessage = body?.optString("message").orEmpty(),
        )

    private suspend fun weapi(
        path: String,
        data: JSONObject,
    ): Resp =
        withContext(Dispatchers.IO) {
            try {
                val cookie = baseCookie()
                val payload = JSONObject()
                data.keys().forEach { k -> payload.put(k, data.get(k)) }
                payload.put("csrf_token", cookie["__csrf"] ?: "")
                payload.put("e_r", false)
                val enc = NeteaseCrypto.weapi(payload.toString())
                val form =
                    FormBody
                        .Builder()
                        .add("params", enc.params)
                        .add("encSecKey", enc.encSecKey)
                        .build()
                val request =
                    Request
                        .Builder()
                        .url("https://music.163.com/weapi/" + path.removePrefix("/api/"))
                        .header("Referer", "https://music.163.com")
                        .header("User-Agent", UA_WEAPI)
                        .header("Cookie", cookieHeader(cookie))
                        .post(form)
                        .build()
                client.newCall(request).execute().use { response ->
                    val text = response.body?.readBoundedText(RemoteLimits.MAX_API_JSON_BYTES).orEmpty()
                    val body = runCatching { JSONObject(text) }.getOrNull()
                    Resp(
                        body,
                        response.headers.values("Set-Cookie"),
                        responseFailure(response.code, body),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Resp(null, emptyList(), NeteaseErrorClassifier.network())
            }
        }

    private suspend fun eapi(
        path: String,
        data: JSONObject,
        checkToken: Boolean = false,
    ): Resp =
        withContext(Dispatchers.IO) {
            try {
                val cookie = baseCookie()
                val header =
                    JSONObject()
                        .put("osver", cookie["osver"])
                        .put("deviceId", cookie["deviceId"])
                        .put("os", cookie["os"])
                        .put("appver", cookie["appver"])
                        .put("versioncode", "140")
                        .put("mobilename", "")
                        .put("buildver", (System.currentTimeMillis() / 1000).toString())
                        .put("resolution", "1920x1080")
                        .put("__csrf", cookie["__csrf"] ?: "")
                        .put("channel", cookie["channel"])
                        .put("requestId", "${System.currentTimeMillis()}_0000")
                if (checkToken) header.put("X-antiCheatToken", WRITE_CHECK_TOKEN)
                val headerCookie = LinkedHashMap<String, String>()
                header.keys().forEach { k -> headerCookie[k] = header.optString(k) }
                cookie["MUSIC_U"]?.let {
                    header.put("MUSIC_U", it)
                    headerCookie["MUSIC_U"] = it
                }

                val payload = JSONObject()
                data.keys().forEach { k -> payload.put(k, data.get(k)) }
                payload.put("header", header)
                payload.put("e_r", false)
                val params = NeteaseCrypto.eapi(path, payload.toString())
                // 带 anti-cheat token 的写接口（收藏 / 取消收藏）走 PC eapi 域名，与官方客户端一致。
                val host =
                    if (checkToken) {
                        "https://interfacepc.music.163.com"
                    } else {
                        "https://interface.music.163.com"
                    }
                val request =
                    Request
                        .Builder()
                        .url("$host/eapi/" + path.removePrefix("/api/"))
                        .header("User-Agent", UA_APP)
                        .header("Cookie", cookieHeader(headerCookie))
                        .post(FormBody.Builder().add("params", params).build())
                        .build()
                client.newCall(request).execute().use { response ->
                    val text = response.body?.readBoundedText(RemoteLimits.MAX_API_JSON_BYTES).orEmpty()
                    val body = runCatching { JSONObject(text) }.getOrNull()
                    Resp(
                        body,
                        response.headers.values("Set-Cookie"),
                        responseFailure(response.code, body),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Resp(null, emptyList(), NeteaseErrorClassifier.network())
            }
        }

    // ---- QR login ----

    override suspend fun qrKey(): String? =
        eapi("/api/login/qrcode/unikey", JSONObject().put("type", 3))
            .body
            ?.optString("unikey")
            ?.takeIf { it.isNotBlank() }

    override suspend fun qrImage(key: String): ImageBitmap? = QrBitmap.encode("https://music.163.com/login?codekey=$key")

    override suspend fun qrCheck(key: String): QrStatus {
        val resp =
            eapi(
                "/api/login/qrcode/client/login",
                JSONObject().put("key", key).put("type", 3),
            )
        val code = resp.body?.optInt("code", 800) ?: 800
        // A successful scan carries the credentials in Set-Cookie; some gateway
        // responses echo them in the JSON body instead, so accept both.
        val fromHeaders = cleanCookie(resp.setCookies.joinToString(";"))
        val fromBody = cleanCookie(resp.body?.optString("cookie").orEmpty())
        val merged =
            listOf(fromHeaders, fromBody)
                .filter { it.contains("MUSIC_U=") }
                .joinToString("; ")
        return QrStatus(
            code,
            resp.body?.optString("message").orEmpty(),
            merged.takeIf { it.isNotBlank() },
        )
    }

    // ---- catalogue ----

    override suspend fun search(keyword: String): SearchResults? {
        val body =
            eapi(
                "/api/search/get",
                JSONObject()
                    .put("s", keyword)
                    .put("type", 1)
                    .put("limit", 20)
                    .put("offset", 0),
            ).body ?: return null
        val arr = body.optJSONObject("result")?.optJSONArray("songs") ?: return null
        val songs = (0 until arr.length()).mapNotNull { parseNeteaseSong(arr.optJSONObject(it)) }
        if (songs.isEmpty()) return null
        // The legacy search payload omits artwork; one batched detail call fills it.
        val withCovers = fillMissingCovers(songs)
        val realArtists = searchArtists(keyword)
        val artists =
            if (realArtists.isEmpty()) {
                withCovers
                    .map { ArtistBrief(it.artist.hashCode().toLong(), it.artist, it.coverUrl) }
                    .distinctBy { it.name }
                    .take(6)
            } else {
                // Some artist records ship without a portrait — borrow their song artwork.
                realArtists.map { a ->
                    a.copy(
                        coverUrl =
                            a.coverUrl ?: withCovers
                                .firstOrNull { song ->
                                    song.artist.split(" / ").any { it.isNotBlank() && (a.name.contains(it) || it.contains(a.name)) }
                                }?.coverUrl,
                    )
                }
            }
        val albums =
            withCovers
                .map { AlbumBrief(it.albumId, it.album, it.artist, it.coverUrl) }
                .distinctBy { it.id }
                .take(6)
        return SearchResults(withCovers, artists, albums)
    }

    /** Fill missing song / album covers from the batched song-detail endpoint. */
    private suspend fun fillMissingCovers(songs: List<Song>): List<Song> {
        val missing = songs.filter { it.coverUrl == null }
        if (missing.isEmpty()) return songs
        val c = missing.joinToString(",", "[", "]") { "{\"id\":${it.id}}" }
        val detail = weapi("/api/v3/song/detail", JSONObject().put("c", c)).body ?: return songs
        val arr = detail.optJSONArray("songs") ?: return songs
        val byId = HashMap<Long, Song>()
        for (i in 0 until arr.length()) {
            val s = parseNeteaseSong(arr.optJSONObject(i)) ?: continue
            byId[s.id] = s
        }
        return songs.map { s ->
            val full = byId[s.id] ?: return@map s
            s.copy(
                coverUrl = s.coverUrl ?: full.coverUrl,
                albumId = if (s.albumId > 0L) s.albumId else full.albumId,
            )
        }
    }

    /** Real artist portraits (search type 100); empty when the endpoint is unavailable. */
    private suspend fun searchArtists(keyword: String): List<ArtistBrief> {
        val body =
            eapi(
                "/api/search/get",
                JSONObject()
                    .put("s", keyword)
                    .put("type", 100)
                    .put("limit", 6)
                    .put("offset", 0),
            ).body ?: return emptyList()
        val arr = body.optJSONObject("result")?.optJSONArray("artists") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val a = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = a.optString("name", "")
            if (name.isBlank()) return@mapNotNull null
            ArtistBrief(
                id = a.optLong("id", 0L),
                name = name,
                coverUrl = a.optString("picUrl", "").takeIf { it.isNotBlank() },
            )
        }
    }

    /** 最新上架专辑（不是单曲），支持 offset / limit 分页。 */
    override suspend fun newAlbums(
        offset: Int,
        limit: Int,
    ): List<Playlist>? {
        val body =
            weapi(
                "/api/album/new",
                JSONObject()
                    .put("area", "ALL")
                    .put("limit", limit.coerceIn(1, 100))
                    .put("offset", offset.coerceAtLeast(0))
                    .put("total", true),
            ).body ?: return null
        val arr = body.optJSONArray("albums") ?: return null
        val out = mutableListOf<Playlist>()
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            val id = a.optLong("id")
            if (id <= 0L) continue
            val artist = a.optJSONObject("artist")?.optString("name").orEmpty()
            out +=
                Playlist(
                    id = id,
                    name = a.optString("name").ifBlank { "专辑" },
                    subtitle = if (artist.isBlank()) "专辑" else artist,
                    coverUrl = a.optString("picUrl").takeIf { it.isNotBlank() },
                    songCount = a.optInt("size", 0),
                    kind = PlaylistKind.NewRelease,
                    songs = emptyList(),
                )
        }
        return out.ifEmpty { null }
    }

    /** 首页热门歌单：网页公开接口，未登录也能拿到编辑/算法推荐，支持 offset / limit 分页。 */
    override suspend fun hotPlaylists(
        offset: Int,
        limit: Int,
    ): List<Playlist>? {
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)
        val text =
            getText("https://music.163.com/api/personalized/playlist?limit=$safeLimit&offset=$safeOffset")
                ?: return null
        val body = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val arr = body.optJSONArray("result") ?: return null
        val out = mutableListOf<Playlist>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            val name = o.optString("name", "")
            if (id <= 0L || name.isBlank()) continue
            val cover =
                o.optString("picUrl", "").takeIf { it.isNotBlank() }
                    ?: o.optString("coverImgUrl", "").takeIf { it.isNotBlank() }
            val playCount = o.optLong("playCount", 0L)
            val subtitle =
                when {
                    playCount >= 100_000_000L -> "${playCount / 100_000_000L} 亿播放"
                    playCount >= 10_000L -> "${playCount / 10_000L} 万播放"
                    playCount > 0L -> "$playCount 播放"
                    else -> "热门推荐"
                }
            out +=
                Playlist(
                    id = id,
                    name = name,
                    subtitle = subtitle,
                    coverUrl = cover,
                    songCount = o.optInt("trackCount", 0),
                    kind = PlaylistKind.Custom,
                    songs = emptyList(),
                )
        }
        return out.ifEmpty { null }
    }

    override suspend fun newReleases(): List<Playlist>? {
        val body =
            weapi(
                "/api/personalized/newsong",
                JSONObject().put("type", "recommend").put("limit", 10).put("areaId", 0),
            ).body ?: return null
        val arr = body.optJSONArray("result") ?: return null
        val songs =
            (0 until arr.length()).mapNotNull { i ->
                val item = arr.optJSONObject(i) ?: return@mapNotNull null
                parseNeteaseSong(item.optJSONObject("song") ?: item)
            }
        if (songs.isEmpty()) return null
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

    override suspend fun dailySongs(): List<Song>? {
        if (config.cookie.isNullOrBlank()) return null
        val body = weapi("/api/v3/discovery/recommend/songs", JSONObject()).body ?: return null
        val arr = body.optJSONObject("data")?.optJSONArray("dailySongs") ?: return null
        return (0 until arr.length())
            .mapNotNull { parseNeteaseSong(arr.optJSONObject(it)) }
            .ifEmpty { null }
    }

    private suspend fun accountJson(): JSONObject? =
        weapi("/api/nuser/account/get", JSONObject()).body?.takeIf { it.optInt("code", 0) == 200 }

    override suspend fun personalPlaylists(): List<Playlist>? {
        if (config.cookie.isNullOrBlank()) return null
        val uid = accountJson()?.optJSONObject("account")?.optLong("id", 0L) ?: 0L
        if (uid <= 0L) return null
        val all = LinkedHashMap<Long, Playlist>()
        var offset = 0
        for (pageNo in 0 until 50) {
            val resp =
                weapi(
                    "/api/user/playlist",
                    JSONObject()
                        .put("uid", uid)
                        .put("limit", PlaylistPagingPolicy.PLAYLIST_PAGE_SIZE)
                        .put("offset", offset)
                        .put("includeVideo", true),
                )
            if (resp.failure != null) return null
            val body = resp.body ?: return null
            val arr = body.optJSONArray("playlist") ?: return null
            var added = 0
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val id = p.optLong("id", 0L)
                if (id <= 0L) continue
                // specialType 5 = 「我喜欢的音乐」; do not rely on list order.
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

    override suspend fun playlistSongs(id: Long): List<Song>? {
        val detailResp =
            eapi(
                "/api/v6/playlist/detail",
                JSONObject().put("id", id).put("n", 100000).put("s", 8),
            )
        if (detailResp.failure != null) return null
        val playlist = detailResp.body?.optJSONObject("playlist") ?: return null
        // 歌单接口失败时绝不再拿同一个 id 去请求专辑接口，否则会显示一张无关专辑。
        if (playlist.has("trackCount") && playlist.optInt("trackCount", 0) == 0 &&
            playlist.optJSONArray("trackIds") == null
        ) {
            return emptyList()
        }
        val trackIds = playlist.optJSONArray("trackIds") ?: return null
        val ids =
            (0 until trackIds.length()).mapNotNull { i ->
                trackIds.optJSONObject(i)?.optLong("id", 0L)?.takeIf { it > 0L }
            }
        if (ids.isEmpty()) return emptyList()
        val byId = HashMap<Long, Song>(ids.size)
        for (batch in PlaylistPagingPolicy.chunks(ids)) {
            val c = batch.joinToString(",", "[", "]") { "{\"id\":$it}" }
            val resp = weapi("/api/v3/song/detail", JSONObject().put("c", c))
            if (resp.failure != null) return null
            val arr = resp.body?.optJSONArray("songs") ?: return null
            for (i in 0 until arr.length()) {
                val song = parseNeteaseSong(arr.optJSONObject(i)) ?: continue
                byId[song.id] = song
            }
        }
        // 按歌单原始顺序返回；下架/无权限的曲目可能不在详情响应里，跳过但不打断整单加载。
        return ids.mapNotNull { byId[it] }
    }

    /** 仅本人创建的在线歌单 / 收藏动作可调用的写接口：未登录直接拒绝，失败返回 null。 */
    private suspend fun weapiWrite(
        path: String,
        data: JSONObject,
    ): JSONObject? {
        if (config.cookie.isNullOrBlank()) return null
        val resp = weapi(path, data)
        if (resp.failure != null) return null
        val body = resp.body ?: return null
        return if (body.has("code") && body.optInt("code", 0) != 200) null else body
    }

    /** eapi 写接口；收藏 / 取消收藏需要附带官方客户端 anti-cheat token。 */
    private suspend fun eapiWrite(
        path: String,
        data: JSONObject,
        checkToken: Boolean = false,
    ): JSONObject? {
        if (config.cookie.isNullOrBlank()) return null
        val resp = eapi(path, data, checkToken = checkToken)
        if (resp.failure != null) return null
        val body = resp.body ?: return null
        return if (body.has("code") && body.optInt("code", 0) != 200) null else body
    }

    private fun JSONObject.playlistTrackIds(): List<Long>? {
        val arr = optJSONObject("playlist")?.optJSONArray("trackIds") ?: return null
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.optLong("id", 0L)?.takeIf { it > 0L }
        }
    }

    private suspend fun fetchPlaylistTrackIds(id: Long): List<Long>? {
        val req = JSONObject().put("id", id).put("n", 100000).put("s", 8)
        eapi("/api/v6/playlist/detail", req).body?.playlistTrackIds()?.let { return it }
        return weapi("/api/v6/playlist/detail", req).body?.playlistTrackIds()
    }

    override suspend fun createPlaylist(name: String): Long? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val body =
            weapiWrite(
                "/api/playlist/create",
                JSONObject().put("name", clean).put("privacy", "0"),
            ) ?: return null
        return body.optLong("id", 0L).takeIf { it > 0L }
            ?: body.optJSONObject("playlist")?.optLong("id", 0L)?.takeIf { it > 0L }
    }

    private suspend fun manipulatePlaylistTrack(
        op: String,
        playlistId: Long,
        songId: Long,
    ): Boolean {
        if (playlistId <= 0L || songId <= 0L) return false
        val ids = JSONArray().put(songId).toString()
        return weapiWrite(
            "/api/playlist/manipulate/tracks",
            JSONObject()
                .put("op", op)
                .put("pid", playlistId)
                .put("trackIds", ids)
                .put("imme", "true"),
        ) != null
    }

    override suspend fun addSongToPlaylist(
        playlistId: Long,
        songId: Long,
    ): Boolean {
        if (playlistId <= 0L || songId <= 0L) return false
        // 「我喜欢的音乐」是特殊歌单：加入 / 移出要走红心广播接口，直接改歌单曲目会被服务端拒绝。
        if (playlistId == likedPlaylist()) return likeSong(songId, like = true) == true
        return manipulatePlaylistTrack("add", playlistId, songId)
    }

    override suspend fun removeSongFromPlaylist(
        playlistId: Long,
        songId: Long,
    ): Boolean {
        if (playlistId <= 0L || songId <= 0L) return false
        if (playlistId == likedPlaylist()) return likeSong(songId, like = false) == true
        return manipulatePlaylistTrack("del", playlistId, songId)
    }

    override suspend fun reorderPlaylistSongs(
        playlistId: Long,
        orderedLoadedSongIds: List<Long>,
    ): Boolean {
        if (playlistId <= 0L || orderedLoadedSongIds.isEmpty()) return false
        if (orderedLoadedSongIds.any { it <= 0L }) return false
        val cloudIds = fetchPlaylistTrackIds(playlistId) ?: return false
        val merged = PlaylistOrderPolicy.mergeOrder(cloudIds, orderedLoadedSongIds)
        if (merged.isEmpty()) return false
        // 新版客户端已改用 playlist/manipulate/tracks 的 update 操作，旧的 song/order/update 会直接失败。
        val data =
            JSONObject()
                .put("op", "update")
                .put("pid", playlistId)
                .put("trackIds", JSONArray(merged).toString())
        return eapiWrite("/api/playlist/manipulate/tracks", data) != null ||
            weapiWrite("/api/playlist/manipulate/tracks", data) != null
    }

    override suspend fun setPlaylistSubscribed(
        playlistId: Long,
        subscribed: Boolean,
    ): Boolean {
        if (playlistId <= 0L) return false
        // 新版接口把收藏 / 取消收藏拆成 eapi 的 subscribe / unsubscribe，并校验 anti-cheat token。
        return if (subscribed) {
            val data = JSONObject().put("id", playlistId).put("checkToken", WRITE_CHECK_TOKEN)
            eapiWrite("/api/playlist/subscribe", data, checkToken = true) != null ||
                weapiWrite("/api/playlist/subscribe", JSONObject().put("id", playlistId).put("t", 1)) != null
        } else {
            eapiWrite("/api/playlist/unsubscribe", JSONObject().put("id", playlistId), checkToken = true) != null ||
                weapiWrite("/api/playlist/subscribe", JSONObject().put("id", playlistId).put("t", 2)) != null
        }
    }

    override suspend fun playlistSubscribed(playlistId: Long): Boolean? {
        if (playlistId <= 0L) return null
        val req = JSONObject().put("id", playlistId).put("n", 0).put("s", 0)
        val playlist =
            eapi("/api/v6/playlist/detail", req).body?.optJSONObject("playlist")
                ?: weapi("/api/v6/playlist/detail", req).body?.optJSONObject("playlist")
                ?: return null
        return if (playlist.has("subscribed")) playlist.optBoolean("subscribed", false) else null
    }

    override suspend fun albumSongs(id: Long): List<Song>? {
        val body = weapi("/api/v1/album/$id", JSONObject()).body ?: return null
        val arr = body.optJSONArray("songs") ?: return null
        return (0 until arr.length())
            .mapNotNull { parseNeteaseSong(arr.optJSONObject(it)) }
            .ifEmpty { null }
    }

    override suspend fun toplists(): List<Playlist>? {
        val body = weapi("/api/toplist", JSONObject()).body ?: return null
        val arr = body.optJSONArray("list") ?: return null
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

    /** Plain GET with the account cookie attached (some endpoints require login). */
    private suspend fun getText(url: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val cookie = baseCookie()
                val request =
                    Request
                        .Builder()
                        .url(url)
                        .header("Referer", "https://music.163.com")
                        .header("User-Agent", UA_WEAPI)
                        .header("Cookie", cookieHeader(cookie))
                        .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.readBoundedText(RemoteLimits.MAX_API_JSON_BYTES)
                }
            }.getOrNull()
        }

    override suspend fun artistInfo(id: Long): ArtistInfo? {
        var avatar: String? = null
        var brief = ""
        var rawHead = ""
        var rawDesc = ""
        runCatching {
            val text = getText("https://music.163.com/api/artist/head/info/get?id=$id").orEmpty()
            rawHead = text.take(500)
            val data = runCatching { JSONObject(text) }.getOrNull()?.optJSONObject("data")
            // The payload nests everything under "artist" (verified on device):
            // data.artist.avatar / data.artist.briefDesc.
            val artist = data?.optJSONObject("artist")
            avatar = artist?.optString("avatar")?.takeIf { it.isNotBlank() && it != "null" }
                ?: data
                    ?.optJSONObject("identify")
                    ?.optString("imageUrl")
                    ?.takeIf { it.isNotBlank() && it != "null" }
            brief = artist?.optString("briefDesc").orEmpty()
        }
        var desc = ""
        runCatching {
            val body = weapi("/api/artist/desc", JSONObject().put("id", id)).body
            rawDesc = body?.toString().orEmpty().take(500)
            desc = body?.optString("briefDesc").orEmpty()
            if (desc.isBlank()) {
                val intro = body?.optJSONArray("introduction")
                if (intro != null) {
                    desc =
                        (0 until intro.length())
                            .mapNotNull { intro.optJSONObject(it)?.optString("txt") }
                            .filter { it.isNotBlank() }
                            .joinToString("\n\n")
                }
            }
        }
        if (avatar == null && brief.isBlank() && desc.isBlank()) return null
        return ArtistInfo(id, avatar, brief, desc)
    }

    override suspend fun artistSongs(id: Long): List<Song>? {
        val body = weapi("/api/v1/artist/top/song", JSONObject().put("id", id)).body ?: return null
        val arr = body.optJSONArray("songs") ?: return null
        return (0 until minOf(arr.length(), 50))
            .mapNotNull { parseNeteaseSong(arr.optJSONObject(it)) }
            .ifEmpty { null }
    }

    override suspend fun albumDescription(id: Long): String? {
        // Netease's web client asks /api/v1/album/{id}; the old /api/album?id= form
        // often returns an empty description (or a different shell entirely).
        val body = weapi("/api/v1/album/$id", JSONObject()).body ?: return null
        val album = body.optJSONObject("album") ?: return null
        return album.optString("description", "").takeIf { it.isNotBlank() }
            ?: album.optString("briefDesc", "").takeIf { it.isNotBlank() }
    }

    private var likedPlaylistId: Long? = null

    /**
     * 心动模式推荐：先定位「我喜欢的音乐」歌单，再让网易云按当前歌曲给出相似推荐。
     * 接口是客户端私有协议，失败时返回空列表，调用方回退到普通下一首。
     */

    suspend fun heartRecommend(songId: Long): List<Song> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pid = likedPlaylist()
                if (pid == null || pid <= 0L) return@runCatching emptyList()
                // Parameters follow the official client: songId / type / playlistId / startMusicId / count
                val body =
                    weapi(
                        "/api/playmode/intelligence/list",
                        JSONObject()
                            .put("songId", songId)
                            .put("type", "fromPlayOne")
                            .put("playlistId", pid)
                            .put("startMusicId", songId)
                            .put("count", 3),
                    ).body ?: return@runCatching emptyList()
                val data = body.optJSONArray("data") ?: return@runCatching emptyList()
                val ids =
                    (0 until data.length()).mapNotNull { i ->
                        val item = data.optJSONObject(i) ?: return@mapNotNull null
                        val info = item.optJSONObject("songInfo") ?: item
                        info.optLong("id").takeIf { it > 0L }
                    }
                ids.take(5).mapNotNull { id -> songDetail(id) }
            }.getOrDefault(emptyList())
        }

    /** 「我喜欢的音乐」全部歌曲（心动模式的老歌池）。 */
    suspend fun likedSongs(): List<Song> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pid = likedPlaylist() ?: return@runCatching emptyList()
                val body =
                    weapi(
                        "/api/v6/playlist/detail",
                        JSONObject().put("id", pid).put("n", 1000).put("s", 0),
                    ).body ?: return@runCatching emptyList()
                val tracks =
                    body.optJSONObject("playlist")?.optJSONArray("tracks")
                        ?: return@runCatching emptyList()
                (0 until tracks.length()).mapNotNull { i ->
                    tracks.optJSONObject(i)?.let { parseNeteaseSong(it) }
                }
            }.getOrDefault(emptyList())
        }

    private suspend fun likedPlaylist(): Long? {
        likedPlaylistId?.let { return it }
        // /api/user/account was retired (404); the current client uses nuser/account/get.
        var uid = 0L
        for (path in listOf("/api/nuser/account/get", "/api/w/nuser/account/get", "/api/user/account")) {
            val body = runCatching { weapi(path, JSONObject()).body }.getOrNull() ?: continue
            val candidate = body.optJSONObject("account")?.optLong("id") ?: 0L
            if (candidate > 0L) {
                uid = candidate
                break
            }
        }
        if (uid <= 0L) return null
        val listsResp =
            runCatching {
                weapi("/api/user/playlist", JSONObject().put("uid", uid).put("offset", 0).put("limit", 200))
            }
        val lists =
            listsResp.getOrNull()?.body ?: run {
                return null
            }
        val arr = lists.optJSONArray("playlist") ?: return null
        var found: Long? = null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optInt("specialType") == 5) found = o.optLong("id")
        }
        likedPlaylistId = found
        return found
    }

    override suspend fun songDetail(id: Long): Song? = songDetailResult(id).value

    override suspend fun songDetailResult(id: Long): MusicLoadResult<Song?> {
        val c = "[{\"id\":$id}]"
        val resp = weapi("/api/v3/song/detail", JSONObject().put("c", c))
        val song =
            resp.body
                ?.optJSONArray("songs")
                ?.optJSONObject(0)
                ?.let(::parseNeteaseSong)
        if (song != null) return MusicLoadResult(song)
        val error =
            resp.failure ?: if (resp.body == null) {
                MusicLoadError(
                    com.kyant.backdrop.catalog.appstore.music.MusicLoadErrorKind.Unknown,
                    "歌曲信息加载失败，请稍后重试",
                )
            } else {
                null
            }
        return MusicLoadResult(null, error)
    }

    override suspend fun songQualities(id: Long): List<SongQuality>? {
        val c = "[{\"id\":$id}]"
        val body = weapi("/api/v3/song/detail", JSONObject().put("c", c)).body ?: return null
        val song = body.optJSONArray("songs")?.optJSONObject(0) ?: return null
        val privilege = body.optJSONArray("privileges")?.optJSONObject(0)
        return parseSongQualities(song, privilege)
    }

    override suspend fun lyric(id: Long): List<LyricLine>? = lyricResult(id).value.ifEmpty { null }

    override suspend fun lyricResult(id: Long): MusicLoadResult<List<LyricLine>> {
        // The v1 endpoint can return tlyric (translation) and yrc (karaoke timings).
        // Netease only answers with yrc for some crypto/param combinations, so when
        // word-by-word lyrics are enabled we probe a few variants and keep the first
        // answer that actually carries word timings.
        val wantWords = com.kyant.backdrop.catalog.appstore.music.MusicServices.state.wordByWord
        val karaoke =
            JSONObject()
                .put("cp", true)
                .put("lv", 1)
                .put("kv", 0)
                .put("tv", 1)
                .put("rv", 1)
                .put("yv", 1)
                .put("ytv", 1)
                .put("yrv", 1)
        val karaokeEapi =
            JSONObject()
                .put("cp", true)
                .put("lv", 0)
                .put("kv", 0)
                .put("tv", 0)
                .put("rv", 0)
                .put("yv", 0)
                .put("ytv", 0)
                .put("yrv", 0)
        val plain =
            JSONObject()
                .put("cp", false)
                .put("lv", -1)
                .put("kv", -1)
                .put("tv", -1)
                .put("rv", -1)

        data class Attempt(
            val eapi: Boolean,
            val payload: JSONObject,
        )
        val attempts =
            if (wantWords) {
                listOf(
                    Attempt(false, karaoke),
                    Attempt(true, karaokeEapi),
                    Attempt(false, karaokeEapi),
                )
            } else {
                listOf(Attempt(false, plain))
            }

        var fallback: List<LyricLine> = emptyList()
        var lastError: MusicLoadError? = null
        var sawBody = false
        for (attempt in attempts) {
            val payload = JSONObject(attempt.payload.toString()).put("id", id)
            val resp =
                try {
                    if (attempt.eapi) {
                        eapi("/api/song/lyric/v1", payload)
                    } else {
                        weapi("/api/song/lyric/v1", payload)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    Resp(null, emptyList(), NeteaseErrorClassifier.network())
                }
            resp.failure?.let { lastError = it }
            if (resp.failure != null) continue
            val body = resp.body ?: continue
            sawBody = true
            val lrcRaw = body.optJSONObject("lrc")?.optString("lyric", "").orEmpty()
            val tlyric = body.optJSONObject("tlyric")?.optString("lyric", "").orEmpty()
            val yrc = body.optJSONObject("yrc")?.optString("lyric", "").orEmpty()
            var lines = parseYrc(yrc).ifEmpty { parseLrc(lrcRaw) }
            if (lines.size < 2) continue
            if (tlyric.isNotBlank()) lines = withTranslations(lines, tlyric)
            if (lines.any { it.words.isNotEmpty() } || !wantWords) {
                return MusicLoadResult(lines)
            }
            if (fallback.isEmpty()) fallback = lines
        }
        if (fallback.isNotEmpty()) return MusicLoadResult(fallback)

        // /api/song/lyric keeps returning classic LRC even for the new clients.
        val classicResp =
            weapi(
                "/api/song/lyric",
                JSONObject()
                    .put("id", id)
                    .put("lv", -1)
                    .put("kv", -1)
                    .put("tv", -1)
                    .put("os", "pc"),
            )
        classicResp.failure?.let { lastError = it }
        val classic = classicResp.body
        if (classic == null || classicResp.failure != null) {
            val error =
                lastError ?: if (!sawBody) {
                    MusicLoadError(
                        com.kyant.backdrop.catalog.appstore.music.MusicLoadErrorKind.Unknown,
                        "获取歌词失败，请稍后重试",
                    )
                } else {
                    null
                }
            return MusicLoadResult(emptyList(), error)
        }
        val raw = classic.optJSONObject("lrc")?.optString("lyric", "").orEmpty()
        val tv = classic.optJSONObject("tlyric")?.optString("lyric", "").orEmpty()
        var lines = parseLrc(raw)
        if (lines.size < 2) {
            // 新上架的歌常常只有纯文本歌词（没有任何时间轴），parseLrc 会得到 0 行。
            // 这里退回"按行等分"的时间轴，让歌词能显示出来，而不是"暂无歌词"。
            return MusicLoadResult(parsePlainLyric(raw, durationFor(id)))
        }
        if (tv.isNotBlank()) lines = withTranslations(lines, tv)
        return MusicLoadResult(lines.takeIf { it.size >= 2 }.orEmpty())
    }

    /** 正在播的那首直接用播放器时长，否则给一个常见的默认值。 */
    private fun durationFor(id: Long): Long =
        com.kyant.backdrop.catalog.appstore.music.MusicServices.state
            .currentSong
            ?.takeIf { it.id == id }
            ?.durationMs ?: 240_000L

    override suspend fun comments(id: Long): List<CommentItem>? {
        val body =
            weapi(
                "/api/v1/resource/comments/R_SO_4_$id",
                JSONObject()
                    .put("rid", id)
                    .put("limit", 10)
                    .put("offset", 0)
                    .put("beforeTime", 0),
            ).body ?: return null
        return parseComments(body, includeHot = true, includeLatest = false)
            ?: parseComments(body, includeHot = false, includeLatest = true)
    }

    override suspend fun allComments(id: Long): List<CommentItem>? {
        val out = LinkedHashMap<Long, CommentItem>()
        var total = 0
        for (offset in 0..300 step 100) {
            val body =
                weapi(
                    "/api/v1/resource/comments/R_SO_4_$id",
                    JSONObject()
                        .put("rid", id)
                        .put("limit", 100)
                        .put("offset", offset)
                        .put("beforeTime", 0),
                ).body ?: break
            total = body.optInt("total", total)
            parseComments(body, includeHot = offset == 0, includeLatest = true)
                ?.forEach { out[it.id] = it }
            if (out.size >= total || total <= offset + 100) break
        }
        return out.values.toList().ifEmpty { null }
    }

    /** 红心：同步到网易云「我喜欢的音乐」。 */
    override suspend fun likeSong(
        id: Long,
        like: Boolean,
    ): Boolean? =
        withContext(Dispatchers.IO) {
            runCatching {
                // Correct endpoint is /weapi/radio/like (the old "/api/like" resolved to
                // /weapi/like, which returns 404 and silently did nothing).
                val body =
                    weapi(
                        "/api/radio/like",
                        JSONObject()
                            .put("alg", "itembased")
                            .put("trackId", id)
                            .put("like", like)
                            .put("time", "3"),
                    ).body ?: return@runCatching null
                body.optInt("code") == 200
            }.getOrNull()
        }

    /** 歌手专辑列表。 */
    override suspend fun artistAlbums(id: Long): List<Playlist>? =
        withContext(Dispatchers.IO) {
            runCatching {
                val body =
                    weapi(
                        "/api/artist/albums/$id",
                        JSONObject().put("limit", 30).put("offset", 0).put("total", true),
                    ).body ?: return@runCatching null
                val arr = body.optJSONArray("hotAlbums") ?: return@runCatching null
                (0 until arr.length())
                    .mapNotNull { i ->
                        val a = arr.optJSONObject(i) ?: return@mapNotNull null
                        val aid = a.optLong("id")
                        if (aid <= 0L) return@mapNotNull null
                        Playlist(
                            id = aid,
                            name = a.optString("name").ifBlank { "专辑" },
                            subtitle =
                                a
                                    .optJSONObject("artist")
                                    ?.optString("name")
                                    .orEmpty()
                                    .ifBlank { a.optString("subType").ifBlank { "专辑" } },
                            coverUrl = a.optString("picUrl").takeIf { it.isNotBlank() },
                            songCount = a.optInt("size", 0),
                            kind = PlaylistKind.NewRelease,
                            songs = emptyList(),
                        )
                    }.ifEmpty { null }
            }.getOrNull()
        }

    override suspend fun songSocial(id: Long): SongSocial? {
        val likeCount =
            runCatching {
                val body = eapi("/api/song/red/count", JSONObject().put("songId", id)).body
                body?.optJSONObject("data")?.optInt("count", -1)
                    ?: body?.optInt("count", -1) ?: -1
            }.getOrDefault(-1)
        val commentCount =
            runCatching {
                weapi(
                    "/api/v1/resource/comments/R_SO_4_$id",
                    JSONObject().put("rid", id).put("limit", 1).put("offset", 0),
                ).body?.optInt("total", -1) ?: -1
            }.getOrDefault(-1)
        if (likeCount < 0 && commentCount < 0) return null
        return SongSocial(likeCount = likeCount, commentCount = commentCount)
    }

    override suspend fun songUrl(id: Long): String? = songUrlAt(id, "exhigh")?.url

    override suspend fun songUrlAt(
        id: Long,
        level: String,
    ): SongStream? {
        fun parse(
            body: JSONObject?,
            fallbackLevel: String,
        ): SongStream? {
            val first = body?.optJSONArray("data")?.optJSONObject(0) ?: return null
            val url =
                first.optString("url", "").takeIf { it.isNotBlank() && it != "null" }
                    ?: return null
            return SongStream(
                url = OfficialStreamPolicy.normalizeOfficialUrl(url),
                level = first.optString("level", "").ifBlank { fallbackLevel },
                bitrate = first.optInt("br", 0),
            )
        }

        suspend fun attemptLevel(lv: String): SongStream? {
            val payload =
                JSONObject()
                    .put("ids", "[$id]")
                    .put("level", lv)
                    .put("encodeType", "flac")
            if (lv == "sky") payload.put("immerseType", "c51")
            return parse(eapi("/api/song/enhance/player/url/v1", payload).body, lv)
        }

        suspend fun attemptLegacy(): SongStream? {
            val body =
                weapi(
                    "/api/song/enhance/player/url",
                    JSONObject().put("ids", "[$id]").put("br", 320000),
                ).body
            return parse(body, "standard")
        }
        // Netease often answers a single level with -460 risk control while another
        // level succeeds. Run the ladder with a short stagger and a total budget,
        // short-circuiting as soon as any level (or the legacy endpoint) succeeds.
        val levels = OfficialStreamPolicy.levelsFor(level)
        val attempts = mutableListOf<suspend () -> SongStream?>()
        levels.forEach { lv -> attempts += suspend { attemptLevel(lv) } }
        attempts += suspend { attemptLegacy() }
        return OfficialStreamPolicy.firstSuccess(
            budgetMs = OfficialStreamPolicy.TOTAL_BUDGET_MS,
            staggerMs = OfficialStreamPolicy.ATTEMPT_STAGGER_MS,
            attempts = attempts,
        )
    }

    override suspend fun profile(): UserProfile? {
        if (config.cookie.isNullOrBlank()) return null
        val body = accountJson() ?: return null
        val p = body.optJSONObject("profile") ?: return null
        return UserProfile(
            userId = p.optLong("userId", 0L),
            nickname = p.optString("nickname", "网易云用户"),
            avatarUrl = p.optString("avatarUrl", "").takeIf { it.isNotBlank() },
            vip = p.optInt("vipType", 0) > 0,
        )
    }

    override suspend fun stats(): PlayStats? {
        if (config.cookie.isNullOrBlank()) return null
        val uid = accountJson()?.optJSONObject("account")?.optLong("id", 0L) ?: 0L
        if (uid <= 0L) return null
        val body =
            weapi("/api/v1/play/record", JSONObject().put("uid", uid).put("type", 1)).body
                ?: return null
        val arr = body.optJSONArray("weekData") ?: return null
        val tops =
            (0 until minOf(arr.length(), 6)).mapNotNull { i ->
                val item = arr.optJSONObject(i) ?: return@mapNotNull null
                val song = item.optJSONObject("song") ?: return@mapNotNull null
                val artists = song.optJSONArray("artists") ?: song.optJSONArray("ar")
                val artist =
                    (0 until (artists?.length() ?: 0))
                        .mapNotNull { artists?.optJSONObject(it)?.optString("name") }
                        .joinToString(" / ")
                SongStat(song.optString("name", ""), artist, item.optInt("playCount", 0))
            }
        if (tops.isEmpty()) return null
        // /play/record only exposes weekly play counts — never mix in fake totals.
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

    override suspend fun image(
        url: String,
        maxEdge: Int,
    ): ImageBitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val bytes =
                        response.body?.readBoundedBytes(RemoteLimits.MAX_IMAGE_BYTES)
                            ?: return@use null
                    RemoteImageDecoder.decode(bytes, maxEdge)
                }
            }.getOrNull()
        }

    /** 发现页分类歌单广场（公开接口，不要求登录）。 */
    override suspend fun playlistSquare(
        category: String,
        offset: Int,
        limit: Int,
    ): List<Playlist>? {
        val encoded = java.net.URLEncoder.encode(category, "UTF-8")
        val text =
            getText("https://music.163.com/api/playlist/list?cat=$encoded&limit=$limit&offset=$offset&order=hot")
                ?: return null
        val body = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (body.optInt("code", 200) != 200) return null
        val arr = body.optJSONArray("playlists") ?: return null
        val out = mutableListOf<Playlist>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            val name = o.optString("name", "")
            if (id <= 0L || name.isBlank()) continue
            val rawCover =
                o.optString("coverImgUrl", "").takeIf { it.isNotBlank() }
                    ?: o.optString("picUrl", "")
            val cover =
                rawCover
                    .substringBefore("?")
                    .takeIf { it.isNotBlank() }
                    ?.let { "$it?param=400y400" }
            val creator = o.optJSONObject("creator")?.optString("nickname", "").orEmpty()
            val playCount = o.optLong("playCount", 0L)
            val playText =
                when {
                    playCount >= 100_000_000L -> "${playCount / 100_000_000L} 亿播放"
                    playCount >= 10_000L -> "${playCount / 10_000L} 万播放"
                    playCount > 0L -> "$playCount 播放"
                    else -> ""
                }
            val subtitle = listOf(creator, playText).filter { it.isNotBlank() }.joinToString(" · ")
            out +=
                Playlist(
                    id = id,
                    name = name,
                    subtitle = subtitle.ifBlank { "歌单" },
                    coverUrl = cover,
                    songCount = o.optInt("trackCount", 0),
                    kind = PlaylistKind.Custom,
                    songs = emptyList(),
                )
        }
        return out
    }

    override suspend fun commentPage(
        id: Long,
        offset: Int,
        limit: Int,
    ): CommentPage? {
        val resp =
            weapi(
                "/api/v1/resource/comments/R_SO_4_$id",
                JSONObject()
                    .put("rid", id)
                    .put("limit", limit.coerceIn(1, 100))
                    .put("offset", offset.coerceAtLeast(0))
                    .put("beforeTime", 0),
            )
        if (resp.failure != null) return null
        return parseCommentPage(resp.body)
    }

    override suspend fun commentReplies(
        id: Long,
        parentId: Long,
        offset: Int,
        limit: Int,
    ): CommentPage? {
        val resp =
            weapi(
                "/api/resource/comment/floor/get",
                JSONObject()
                    .put("parentCommentId", parentId)
                    .put("threadId", "R_SO_4_$id")
                    .put("limit", limit.coerceIn(1, 100))
                    .put("time", offset.coerceAtLeast(0)),
            )
        if (resp.failure != null) return null
        return parseCommentPage(resp.body)
    }

    override suspend fun likeComment(
        id: Long,
        commentId: Long,
        like: Boolean,
    ): Boolean {
        val threadId = "R_SO_4_$id"
        val primary =
            weapi(
                "/api/v1/comment/${if (like) "like" else "unlike"}",
                JSONObject()
                    .put("threadId", threadId)
                    .put("commentId", commentId)
                    .put("liked", like),
            ).body
        if (primary?.optInt("code", 0) == 200) return true
        val legacy =
            weapi(
                "/api/comment/like",
                JSONObject()
                    .put("threadId", threadId)
                    .put("commentId", commentId)
                    .put("type", 0)
                    .put("t", if (like) 1 else 0)
                    .put("id", id)
                    .put("cid", commentId),
            ).body
        return legacy?.optInt("code", 0) == 200
    }

    override suspend fun postComment(
        id: Long,
        content: String,
        replyToId: Long?,
    ): CommentActionResult {
        if (config.cookie.isNullOrBlank()) {
            return CommentActionResult(ok = false, message = "请先登录网易云音乐")
        }
        val trimmed = content.trim()
        if (trimmed.isBlank()) return CommentActionResult(ok = false, message = "评论不能为空")
        val payload =
            JSONObject()
                .put("threadId", "R_SO_4_$id")
                .put("content", trimmed)
        replyToId?.let { payload.put("commentId", it) }
        val resp = weapi("/api/resource/comments/add", payload)
        val body = resp.body
        val code = body?.optInt("code", 0) ?: 0
        if (code == 200) {
            val comment =
                body?.optJSONObject("comment")?.let { parseCommentItem(it) }
                    ?: body?.optJSONObject("data")?.optJSONObject("comment")?.let { parseCommentItem(it) }
            return CommentActionResult(ok = true, comment = comment)
        }
        val message =
            when (code) {
                301, 401, -460 -> "登录已失效，请重新登录网易云"
                250 -> "评论包含敏感内容或触发风控，请修改后再试"
                405 -> "操作过于频繁，请稍后再试"
                else -> body?.optString("message", "").orEmpty().ifBlank { "发表评论失败（$code）" }
            }
        return CommentActionResult(ok = false, message = message)
    }

    override suspend fun deleteComment(
        id: Long,
        commentId: Long,
    ): CommentActionResult {
        if (config.cookie.isNullOrBlank()) {
            return CommentActionResult(ok = false, message = "请先登录网易云音乐")
        }
        val body =
            weapi(
                "/api/resource/comments/delete",
                JSONObject()
                    .put("threadId", "R_SO_4_$id")
                    .put("commentId", commentId),
            ).body
        val code = body?.optInt("code", 0) ?: 0
        if (code == 200) return CommentActionResult(ok = true)
        return CommentActionResult(
            ok = false,
            message = body?.optString("message", "").orEmpty().ifBlank { "删除评论失败（$code）" },
        )
    }

    private companion object {
        const val APP_VER = "3.1.17.204416"
        const val UA_APP = "NeteaseMusic 9.0.90/5038 (iPhone; iOS 16.2; zh_CN)"
        const val UA_WEAPI =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/124.0.0.0 Safari/537.36 Edg/124.0.0.0"
        const val WRITE_CHECK_TOKEN =
            "9ca17ae2e6ffcda170e2e6ee8af14fbabdb988f225b3868eb2c15a879b9a83d274a790ac8ff54a97b889d5d42af0feaec3b92af58cff99c470a7eafd88f75e839a9ea7c14e909da883e83fb692a3abdb6b92adee9e"
    }
}
