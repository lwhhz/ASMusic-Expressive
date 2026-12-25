package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.AlbumBrief
import com.kyant.backdrop.catalog.appstore.music.ArtistBrief
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.math.abs

/** 搜索结果的纯合并规则：严格去重、来源 tag 合并、平台专辑/艺人反推。 */
internal object SearchMerger {
    private const val MAX_SONGS = 60
    private const val DURATION_TOLERANCE_MS = 3_000L

    /** 严格去重（S1）：同名 + 同歌手 + 时长差 ≤3s 视为同一首，合并来源 tag。 */
    fun merge(parts: List<Pair<MusicPlatform, SearchResults>>): SearchResults {
        val songs = ArrayList<Song>()
        val artists = LinkedHashMap<String, ArtistBrief>()
        val albums = LinkedHashMap<String, AlbumBrief>()
        parts.forEach { (platform, result) ->
            // 合并所有平台的上游分组，不再只取第一个非空分组（T18f 之后网易云/酷狗都有真实分组）。
            result.artists.forEach { artist ->
                artists.putIfAbsent(groupKey(artist.platform, artist.sourceId, artist.id), artist)
            }
            result.albums.forEach { album ->
                albums.putIfAbsent(groupKey(album.platform, album.sourceId, album.id), album)
            }
            result.songs.forEach { song ->
                val nameKey = normalized(song.name) + "|" + normalized(song.artist)
                val hit =
                    songs.indexOfFirst { existing ->
                        normalized(existing.name) + "|" + normalized(existing.artist) == nameKey &&
                            abs(existing.durationMs - song.durationMs) <= DURATION_TOLERANCE_MS
                    }
                if (hit >= 0) {
                    val base = songs[hit]
                    val plain = song.copy(variants = emptyList())
                    songs[hit] =
                        base.copy(
                            tags = (base.tags + base.platform + platform).distinct(),
                            variants = (base.variants + plain).distinctBy { it.platform },
                        )
                } else {
                    val plain = song.copy(variants = emptyList())
                    songs += plain.copy(tags = listOf(platform), variants = listOf(plain))
                }
            }
        }
        // 上游没有覆盖到的专辑/艺人再从命中歌曲反推（QQ 没有独立搜索分组接口，酷狗可能部分失败）；
        // 同一平台同一 sourceId 以上游分组优先，避免同一专辑出现两次。
        deriveArtists(songs).forEach { artist ->
            artists.putIfAbsent(groupKey(artist.platform, artist.sourceId, artist.id), artist)
        }
        deriveAlbums(songs).forEach { album ->
            albums.putIfAbsent(groupKey(album.platform, album.sourceId, album.id), album)
        }
        return SearchResults(
            songs = songs.take(MAX_SONGS),
            artists = artists.values.toList(),
            albums = albums.values.toList(),
        )
    }

    private fun groupKey(
        platform: MusicPlatform,
        sourceId: String,
        id: Long,
    ): String = platform.id + ":" + sourceId.ifBlank { id.toString() }

    /** 从结果歌曲反推平台专辑（去重后作为搜索页「专辑」分组的数据源）。 */
    fun deriveAlbums(songs: List<Song>): List<AlbumBrief> =
        songs
            .filter {
                it.platform != MusicPlatform.Netease && it.albumSourceId.isNotBlank() && it.album.isNotBlank()
            }.distinctBy { it.platform.id + ":" + it.albumSourceId }
            .map {
                AlbumBrief(
                    id = it.id,
                    name = it.album,
                    artist = it.artist,
                    coverUrl = it.coverUrl,
                    platform = it.platform,
                    sourceId = it.albumSourceId,
                )
            }

    /** 从结果歌曲反推平台艺人；QQ 头像可直接由 singer.mid 拼出。 */
    fun deriveArtists(songs: List<Song>): List<ArtistBrief> =
        songs
            .filter { it.platform != MusicPlatform.Netease && it.artistSourceId.isNotBlank() }
            .distinctBy { it.platform.id + ":" + it.artistSourceId }
            .map { s ->
                ArtistBrief(
                    id = 0L,
                    name =
                        s.artist
                            .split("/")
                            .firstOrNull()
                            ?.trim()
                            .orEmpty()
                            .ifBlank { s.artist },
                    coverUrl =
                        if (s.platform == MusicPlatform.QQMusic) {
                            "https://y.gtimg.cn/music/photo_new/T001R300x300M000" + s.artistSourceId + ".jpg"
                        } else {
                            null
                        },
                    platform = s.platform,
                    sourceId = s.artistSourceId,
                )
            }

    /** 归一化：只保留字母与数字，避免全角/半角、空格与标点造成漏合并。 */
    fun normalized(value: String): String {
        val builder = StringBuilder(value.length)
        value.lowercase().forEach { ch ->
            if (ch.isLetterOrDigit()) builder.append(ch)
        }
        return builder.toString()
    }
}

/**
 * 多平台聚合搜索（M3/T8）：并发请求各平台、单平台超时保护、结果合并去重与
 * 「全部平台均无错误才写缓存」的聚合缓存。
 *
 * 从 [MusicBridgeImpl] 抽出。各平台查询、缓存读写和 Node 门控都通过构造参数注入，
 * 单测可覆盖缓存命中、单平台直通、部分失败不写缓存等路径而不访问网络。
 */
internal class SearchAggregator(
    private val readCache: suspend (String) -> JSONObject?,
    private val writeCache: suspend (String, JSONObject) -> Unit,
    private val rememberSongs: (List<Song>) -> Unit,
    private val searchNetease: suspend (String) -> SearchResults,
    private val ensureNodeReady: suspend (MusicPlatform) -> Boolean,
    private val searchQq: suspend (String) -> SearchResults?,
    private val searchKugou: suspend (String) -> SearchResults?,
    private val effectivePlatforms: () -> List<MusicPlatform>,
    private val log: (String) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun searchMulti(
        query: String,
        platforms: List<MusicPlatform>,
    ): SearchResults {
        val q = query.trim()
        if (q.isBlank()) return SearchResults()
        val targets =
            (if (platforms.isEmpty()) effectivePlatforms().ifEmpty { listOf(MusicPlatform.Netease) } else platforms)
                .distinct()
                .sortedBy { it.ordinal }
        if (targets.isEmpty()) return SearchResults()
        // 只有一个平台时合并没有意义，直接走该平台路径（保留它的缓存与错误状态）。
        if (targets.size == 1 && targets.first() == MusicPlatform.Netease) return searchNetease(q)
        // v6：旧条目没有 variants/tags，会让详情页只剩一个平台胶囊，必须换 key。
        // v7：上一版结果缺少 platformExtra（酷狗评论要用 MixSongID），换 key 强制重取。
        // v8：上一版酷狗封面是未替换 {size} 的模板 URL，换 key 强制重取。
        // v9：上一版结果没有平台的专辑/歌手标识（T18），换 key 强制重取。
        // v10：结果开始带平台专辑/艺人分组（T18f），换 key 强制重取。
        // v11：QQ 搜索切到 musicu.fcg（platformExtra 改为 media_mid，取流要用），换 key 强制重取。
        // v12：酷狗接入真实专辑/艺人搜索分组，聚合改为合并所有平台的上游分组，换 key 强制重取。
        // v13：多平台来源 badge 与播放页详情跳转需要完整的 albumSourceId/artistSourceId/platformExtra，换 key 强制重取。
        val cacheKey = CACHE_KEY_PREFIX + targets.joinToString("+") { it.id } + ":" + q.lowercase()
        readCache(cacheKey)?.let { cached ->
            val value = searchFromJson(cached)
            if (!value.isEmpty) {
                rememberSongs(value.songs)
                return value
            }
        }
        val started = now()
        val outcomes =
            coroutineScope {
                targets
                    .map { platform ->
                        async {
                            // QQ/酷狗走本地 Node：首次请求可能需要解压并拉起服务，给足启动预算。
                            val timeoutMs = if (platform.isNodeBacked()) NODE_TIMEOUT_MS else FAST_TIMEOUT_MS
                            val timed =
                                withTimeoutOrNull(timeoutMs) {
                                    runCatching { searchOne(platform, q) }
                                }
                            when {
                                timed == null -> {
                                    PlatformSearchOutcome(
                                        platform,
                                        error = SearchResultPolicy.timeoutMessage(platform),
                                    )
                                }

                                timed.isSuccess -> {
                                    PlatformSearchOutcome(platform, timed.getOrThrow())
                                }

                                else -> {
                                    PlatformSearchOutcome(
                                        platform,
                                        error = SearchResultPolicy.errorMessage(platform, timed.exceptionOrNull()),
                                    )
                                }
                            }
                        }
                    }.awaitAll()
            }
        // 只聚合用户勾选的平台：全部失败时返回错误，不跨平台回退到网易云，也不写入缓存。
        val merged = SearchResultPolicy.mergeOutcomes(outcomes) { parts -> SearchMerger.merge(parts) }
        if (!merged.isEmpty) {
            rememberSongs(merged.songs)
            if (merged.platformErrors.isEmpty()) {
                runCatching { writeCache(cacheKey, searchToJson(merged)) }
            }
        }
        log(
            "multi-search " + targets.joinToString("+") { it.id } + " " +
                (now() - started) + "ms songs=" + merged.songs.size +
                " errors=" + merged.platformErrors.size,
        )
        return merged
    }

    private suspend fun searchOne(
        platform: MusicPlatform,
        q: String,
    ): SearchResults =
        when (platform) {
            MusicPlatform.Netease -> {
                val result = searchNetease(q)
                if (result.isEmpty && result.platformErrors.isNotEmpty()) {
                    throw PlatformSearchException(result.platformErrors.first().message)
                }
                result
            }

            MusicPlatform.QQMusic -> {
                if (!ensureNodeReady(platform)) throw PlatformSearchException(QQ_ERROR)
                searchQq(q) ?: throw PlatformSearchException(QQ_ERROR)
            }

            MusicPlatform.Kugou -> {
                if (!ensureNodeReady(platform)) throw PlatformSearchException(KUGOU_ERROR)
                searchKugou(q) ?: throw PlatformSearchException(KUGOU_ERROR)
            }

            MusicPlatform.Local -> {
                SearchResults()
            }
        }

    companion object {
        private const val CACHE_KEY_PREFIX = "search13:"
        private const val NODE_TIMEOUT_MS = 15_000L
        private const val FAST_TIMEOUT_MS = 3_500L
        private const val QQ_ERROR = "QQ 音乐搜索失败，请检查网络或本地服务"
        private const val KUGOU_ERROR = "酷狗音乐搜索失败，请检查网络或本地服务"
    }
}
