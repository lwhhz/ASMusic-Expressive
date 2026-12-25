package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Fixtures
import com.kyant.backdrop.catalog.appstore.music.MusicLoadError
import com.kyant.backdrop.catalog.appstore.music.MusicLoadErrorKind
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.Playlist
import com.kyant.backdrop.catalog.appstore.music.Song
import org.json.JSONObject

/**
 * 歌单歌曲查询：虚拟卡片兜底、缓存优先 + 后台刷新、失败回落旧缓存。
 *
 * 从 [MusicBridgeImpl.playlistSongsResult] 抽出：
 * - 401 / 402 / 406 是「今天」页虚拟卡片 id，不是真实歌单，去问接口会拿到无关歌单，
 *   这里直接从今日卡片里取对应歌曲；卡片已不存在则返回明确错误；
 * - 真实歌单一周 TTL 内命中缓存立即返回并后台刷新；
 * - 拉取成功返回新结果（空列表也直接返回，不写缓存覆盖）；失败则回落过期旧缓存，
 *   没有旧缓存时返回带提示的错误。
 */
internal class PlaylistRepository(
    private val readCache: suspend (String, Long) -> JSONObject?,
    private val writeCache: suspend (String, JSONObject) -> Unit,
    private val refreshInBackground: (String, suspend () -> List<Song>?) -> Unit,
    private val todayCards: suspend () -> List<Playlist>,
    private val fetchPlaylistSongs: suspend (Long) -> List<Song>?,
) {
    suspend fun playlistSongsResult(id: Long): MusicLoadResult<List<Song>> {
        // 401 / 402 / 406 are Today-page cards, not playlist ids — asking the API for
        // them returns an unrelated playlist (or nothing), which is why the detail
        // page used to show someone else's tracks.
        if (Fixtures.isVirtualCard(id)) {
            val card =
                todayCards().firstOrNull { it.id == id }
                    ?: return MusicLoadResult(
                        emptyList(),
                        MusicLoadError(MusicLoadErrorKind.Unknown, "歌单加载失败，请稍后重试"),
                    )
            return MusicLoadResult(card.songs)
        }
        val key = "pl:$id"
        readCache(key, TTL_WEEK)?.let { cached ->
            val value = songsFromJson(cached)
            if (value.isNotEmpty()) {
                refreshInBackground(key) { fetchPlaylistSongs(id) }
                return MusicLoadResult(value)
            }
        }
        val fresh = runCatching { fetchPlaylistSongs(id) }.getOrNull()
        if (fresh != null) {
            if (fresh.isNotEmpty()) writeCache(key, songsToJson(fresh))
            return MusicLoadResult(fresh)
        }
        // 请求失败时保留旧缓存，不让歌单突然变空；没有旧缓存则返回明确错误。
        readCache(key, Long.MAX_VALUE)?.let { stale ->
            val value = songsFromJson(stale)
            if (value.isNotEmpty()) return MusicLoadResult(value)
        }
        return MusicLoadResult(
            emptyList(),
            MusicLoadError(MusicLoadErrorKind.Unknown, "歌单加载失败，请检查网络后重试"),
        )
    }

    private companion object {
        const val TTL_WEEK = 7 * 24 * 3_600_000L
    }
}
