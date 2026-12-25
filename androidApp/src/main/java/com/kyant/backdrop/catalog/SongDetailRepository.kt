package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.ArtistInfo
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import org.json.JSONObject

/**
 * 歌曲 / 专辑 / 歌手详情查询的缓存层。
 *
 * 从 [MusicBridgeImpl.albumDescription]、[MusicBridgeImpl.artistInfo]、
 * [MusicBridgeImpl.songDetailResult] 抽出：
 * - 专辑简介与歌手资料：一周 TTL 缓存优先；专辑简介拉取失败或为空时回落旧缓存；
 *   歌手资料拉取为空直接返回 null，写缓存失败不影响返回；
 * - 歌曲详情：本地曲库与当前本地歌曲直接返回；非网易云合成 id 返回 null 不请求；
 *   缓存命中立即返回并后台刷新；拉取失败或无结果时回落旧缓存，无旧缓存则保留
 *   带错误分类的结果（网络错误可被 UI 识别）。
 */
internal class SongDetailRepository(
    private val readCache: suspend (String, Long) -> JSONObject?,
    private val writeCache: suspend (String, JSONObject) -> Unit,
    private val refreshSongInBackground: (String, suspend () -> Song?) -> Unit,
    private val localSong: (Long) -> Song?,
    private val currentSong: () -> Song?,
    private val isForeignSong: (Long) -> Boolean,
    private val fetchAlbumDescription: suspend (Long) -> String?,
    private val fetchArtistInfo: suspend (Long) -> ArtistInfo?,
    private val fetchSongDetailResult: suspend (Long) -> MusicLoadResult<Song?>,
) {
    suspend fun albumDescription(id: Long): String? {
        val key = "albumdesc2:$id"
        readCache(key, TTL_WEEK)?.let { cached ->
            val text = cached.optString("d")
            if (text.isNotBlank()) return text
        }
        val fresh = runCatching { fetchAlbumDescription(id) }.getOrNull()
        if (!fresh.isNullOrBlank()) {
            writeCache(key, JSONObject().put("d", fresh))
            return fresh
        }
        return readCache(key, Long.MAX_VALUE)?.optString("d")?.takeIf { it.isNotBlank() }
    }

    suspend fun artistInfo(id: Long): ArtistInfo? {
        val key = "artistinfo:$id"
        readCache(key, TTL_WEEK)?.let { json ->
            return ArtistInfo(
                id = id,
                avatarUrl = json.optString("avatar").takeIf { it.isNotBlank() },
                brief = json.optString("brief"),
                desc = json.optString("desc"),
            )
        }
        val info = fetchArtistInfo(id) ?: return null
        runCatching {
            writeCache(
                key,
                JSONObject()
                    .put("avatar", info.avatarUrl ?: "")
                    .put("brief", info.brief)
                    .put("desc", info.desc),
            )
        }
        return info
    }

    suspend fun songDetailResult(id: Long): MusicLoadResult<Song?> {
        localSong(id)?.let { return MusicLoadResult(it) }
        currentSong()
            ?.takeIf { it.id == id && it.platform == MusicPlatform.Local }
            ?.let { return MusicLoadResult(it) }
        if (isForeignSong(id)) return MusicLoadResult(null)
        val key = "song3:$id"
        readCache(key, TTL_WEEK)?.let { cached ->
            refreshSongInBackground(key) { fetchSongDetailResult(id).value }
            return MusicLoadResult(songFromJson(cached))
        }
        val fresh =
            runCatching { fetchSongDetailResult(id) }.getOrElse {
                MusicLoadResult(null, NeteaseErrorClassifier.network())
            }
        val song = fresh.value
        if (song != null) {
            writeCache(key, songToJson(song))
            return fresh
        }
        readCache(key, Long.MAX_VALUE)?.let { stale -> return MusicLoadResult(songFromJson(stale)) }
        return fresh
    }

    private companion object {
        const val TTL_WEEK = 7 * 24 * 3_600_000L
    }
}
