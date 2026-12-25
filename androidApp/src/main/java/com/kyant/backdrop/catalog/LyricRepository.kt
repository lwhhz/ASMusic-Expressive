package com.kyant.backdrop.catalog

import android.content.Context
import android.util.Log
import com.kyant.backdrop.catalog.appstore.music.KugouKrc
import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 网易云歌词的缓存查询、后台按龄重验证，以及可选的酷狗 KRC 逐字歌词回退。
 *
 * 从 [MusicBridgeImpl.lyricResult] 抽出。非网易云 / 本地歌曲直接返回空歌词，
 * 避免拿合成 id 去请求拿到别人的歌词；缓存命中时根据条目是否含逐字时间轴决定
 * 重验证周期（普通歌词 6 小时、带逐字 3.5 天），后台刷新永不把带逐字的条目降级成纯文本。
 */
internal class LyricRepository(
    private val cache: MusicCache,
    private val state: MusicState,
    private val fetchLyricResult: suspend (Long) -> MusicLoadResult<List<LyricLine>>,
    private val fetchLyric: suspend (Long) -> List<LyricLine>?,
    private val appContext: Context,
    private val isForeignSong: (Long) -> Boolean,
    private val isLocalSong: (Long) -> Boolean,
    private val songForKrc: (Long) -> Song?,
    private val backgroundScope: CoroutineScope,
    private val fetchKugouKrc: suspend (Song, List<LyricLine>) -> List<LyricLine> = { song, fallback ->
        withContext(Dispatchers.IO) {
            runCatching {
                KugouKrc.lyrics(appContext, song.name, song.artist, song.durationMs, fallback)
            }.getOrDefault(emptyList())
        }
    },
) {
    suspend fun lyricResult(id: Long): MusicLoadResult<List<LyricLine>> {
        // 非网易云歌曲没有歌词接口；拿合成 id 去问会拿到别人的歌词。
        if (isForeignSong(id) || isLocalSong(id)) {
            return MusicLoadResult(emptyList())
        }
        // v2 key: older entries carry neither translations nor karaoke timings.
        val key = "lyric2:$id"
        val wantWords = state.wordByWord
        // A cached entry is usable unless the caller wants karaoke timings and this
        // entry is known to lack them. "Known" has to include a recorded miss (`nw`):
        // most songs have no yrc at all, so a plain "has words?" test would reject the
        // cache forever and put a blocking network round trip in front of every visit.
        cache.readWithAge(key, TTL_WEEK)?.let { (cached, age) ->
            val value = lyricFromJson(cached)
            val hasWords = value.any { it.words.isNotEmpty() }
            val wordsProbedEmpty = cached.optBoolean("nw", false)
            if (value.isNotEmpty() && (!wantWords || hasWords || wordsProbedEmpty)) {
                // Revalidate by age instead of on every hit: the TTL already bounds how
                // old an entry may be, so refreshing on each read was pure duplicate
                // traffic. A plain-text entry is re-probed sooner because Netease
                // usually attaches timings to a new song within days.
                val refreshAfter = if (hasWords) TTL_WEEK / 2 else TTL_HOUR * 6
                Log.d(
                    "ASMusicLyric",
                    "hit id=$id age=${age / 1000}s words=$hasWords nw=$wordsProbedEmpty" +
                        if (age > refreshAfter) " revalidate" else "",
                )
                if (age > refreshAfter) refreshLyricInBackground(id)
                return MusicLoadResult(value)
            }
        }
        Log.d("ASMusicLyric", "fetch id=$id wantWords=$wantWords")
        var freshResult =
            runCatching { fetchLyricResult(id) }.getOrElse {
                MusicLoadResult(emptyList(), NeteaseErrorClassifier.network())
            }
        var fresh = freshResult.value
        // No word-level timings from Netease: try the opt-in Kugou KRC source.
        if (state.kugouKrcEnabled && (fresh.isEmpty() || fresh.none { it.words.isNotEmpty() })) {
            val song = songForKrc(id)
            if (song != null) {
                val krc = fetchKugouKrc(song, fresh)
                if (krc.isNotEmpty()) {
                    fresh = krc
                    freshResult = MusicLoadResult(krc)
                }
            }
        }
        if (fresh.isNotEmpty()) {
            cache.write(
                key,
                lyricToJson(
                    fresh,
                    wordsProbedEmpty = wantWords && fresh.none { it.words.isNotEmpty() },
                ),
            )
            return MusicLoadResult(fresh)
        }
        cache.read(key)?.let { stale ->
            val value = lyricFromJson(stale)
            if (value.isNotEmpty()) return MusicLoadResult(value)
        }
        return freshResult.copy(value = emptyList())
    }

    /**
     * Quiet re-fetch of a cached lyric. Never downgrades: a plain-text result will not
     * overwrite an entry that already carries word timings.
     */
    private fun refreshLyricInBackground(id: Long) {
        val key = "lyric2:$id"
        backgroundScope.launch(Dispatchers.IO) {
            val fresh = runCatching { fetchLyric(id) }.getOrNull().orEmpty()
            if (fresh.isEmpty()) return@launch
            val hasWords = fresh.any { it.words.isNotEmpty() }
            Log.d("ASMusicLyric", "revalidate id=$id words=$hasWords")
            if (!hasWords) {
                val cached = cache.read(key)?.let { lyricFromJson(it) }.orEmpty()
                if (cached.any { it.words.isNotEmpty() }) return@launch
            }
            cache.write(
                key,
                lyricToJson(fresh, wordsProbedEmpty = state.wordByWord && !hasWords),
            )
        }
    }

    private companion object {
        const val TTL_HOUR = 3_600_000L
        const val TTL_WEEK = 7 * 24 * TTL_HOUR
    }
}
