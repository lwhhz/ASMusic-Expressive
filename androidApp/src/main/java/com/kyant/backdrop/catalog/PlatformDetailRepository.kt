package com.kyant.backdrop.catalog

import android.content.Context
import com.kyant.backdrop.catalog.appstore.music.CommentItem
import com.kyant.backdrop.catalog.appstore.music.KugouKrc
import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.PlatformAlbum
import com.kyant.backdrop.catalog.appstore.music.PlatformArtist
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** QQ 音乐 / 酷狗由本地 Node 服务提供能力，首次调用前需要先拉起。 */
internal fun MusicPlatform.isNodeBacked(): Boolean = this == MusicPlatform.QQMusic || this == MusicPlatform.Kugou

/**
 * 平台扩展详情：专辑/歌手详情、跨平台歌词、酷狗评论。
 *
 * 从 [MusicBridgeImpl] 抽出的平台查询职责。网易云歌词/评论复用桥接层带缓存的
 * [neteaseLyric]/[neteaseComments]；QQ/酷狗先过 [ensureNodeReady] 门控，
 * 未就绪时返回空结果而不是抛错。所有平台调用都可注入，便于单测门控与分流逻辑。
 */
internal class PlatformDetailRepository(
    private val appContext: Context,
    private val state: MusicState,
    private val ensureNodeReady: suspend (MusicPlatform) -> Boolean,
    private val neteaseLyric: suspend (Long) -> List<LyricLine>,
    private val neteaseComments: suspend (Long) -> List<CommentItem>,
    /** 酷狗详情与搜索/取流一样带登录 cookie + dfid 的 Authorization 头（每次现取，登出后自动失效）。 */
    private val kugouAuth: suspend () -> String? = { null },
    private val fetchAlbum: suspend (MusicPlatform, String) -> PlatformAlbum? =
        { platform, sourceId ->
            withContext(Dispatchers.IO) {
                PlatformMedia.album(platform, sourceId, kugouCookie = kugouAuth())
            }
        },
    private val fetchArtist: suspend (MusicPlatform, String) -> PlatformArtist? =
        { platform, sourceId ->
            withContext(Dispatchers.IO) {
                PlatformMedia.artist(platform, sourceId, kugouCookie = kugouAuth())
            }
        },
    private val fetchQqLyrics: suspend (String) -> List<LyricLine> =
        { songmid -> PlatformExtras.qqLyrics(songmid) },
    private val fetchKugouLyrics: suspend (Song) -> List<LyricLine> =
        { song ->
            withContext(Dispatchers.IO) {
                KugouKrc.lyrics(
                    appContext,
                    song.name,
                    song.artist,
                    song.durationMs,
                    emptyList(),
                    song.sourceId,
                )
            }
        },
    private val fetchKugouComments: suspend (Song) -> List<CommentItem> =
        { song -> PlatformExtras.kugouComments(song.platformExtra) },
) {
    suspend fun albumDetail(
        platform: MusicPlatform,
        sourceId: String,
    ): PlatformAlbum? {
        if (platform.isNodeBacked() && !ensureNodeReady(platform)) return null
        return fetchAlbum(platform, sourceId)
    }

    suspend fun artistDetail(
        platform: MusicPlatform,
        sourceId: String,
    ): PlatformArtist? {
        if (platform.isNodeBacked() && !ensureNodeReady(platform)) return null
        return fetchArtist(platform, sourceId)
    }

    /** 各平台歌词：网易云走带缓存的歌词接口，QQ/酷狗走 Node 扩展，本地暂无歌词文件解析。 */
    suspend fun lyricFor(song: Song): List<LyricLine>? =
        when (song.platform) {
            MusicPlatform.Netease -> {
                neteaseLyric(song.sourceId.toLongOrNull() ?: song.id)
            }

            MusicPlatform.QQMusic -> {
                if (state.qqLyricEnabled) {
                    if (ensureNodeReady(MusicPlatform.QQMusic)) {
                        fetchQqLyrics(song.sourceId)
                    } else {
                        emptyList()
                    }
                } else {
                    emptyList()
                }
            }

            MusicPlatform.Kugou -> {
                fetchKugouLyrics(song)
            }

            // 本地歌曲暂无歌词文件解析（P5 实现）。
            MusicPlatform.Local -> {
                emptyList()
            }
        }

    /** 各平台评论：网易云走带缓存的评论接口，酷狗走 Node 扩展；QQ 评论接口上游已失效。 */
    suspend fun commentsFor(song: Song): List<CommentItem> =
        when (song.platform) {
            MusicPlatform.Netease -> {
                neteaseComments(song.sourceId.toLongOrNull() ?: song.id)
            }

            MusicPlatform.Kugou -> {
                if (ensureNodeReady(MusicPlatform.Kugou)) {
                    fetchKugouComments(song)
                } else {
                    emptyList()
                }
            }

            MusicPlatform.QQMusic -> {
                emptyList()
            }

            MusicPlatform.Local -> {
                emptyList()
            }
        }
}
