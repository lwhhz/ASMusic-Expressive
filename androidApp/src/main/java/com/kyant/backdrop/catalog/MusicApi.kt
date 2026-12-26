package com.kyant.backdrop.catalog

import androidx.compose.ui.graphics.ImageBitmap
import com.kyant.backdrop.catalog.appstore.music.ArtistInfo
import com.kyant.backdrop.catalog.appstore.music.CommentActionResult
import com.kyant.backdrop.catalog.appstore.music.CommentItem
import com.kyant.backdrop.catalog.appstore.music.CommentPage
import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.PlayStats
import com.kyant.backdrop.catalog.appstore.music.Playlist
import com.kyant.backdrop.catalog.appstore.music.QrStatus
import com.kyant.backdrop.catalog.appstore.music.RemoteLimits
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.SongQuality
import com.kyant.backdrop.catalog.appstore.music.SongSocial
import com.kyant.backdrop.catalog.appstore.music.UserProfile

/**
 * Everything the UI needs from Netease Cloud Music.
 *
 * Two implementations exist:
 *  - [NeteaseDirect] talks to music.163.com itself (default, works on a phone alone).
 *  - [NeteaseApi]    talks to a self-hosted NeteaseCloudMusicApi proxy (optional).
 */
interface MusicApi {
    // ---- QR login ----
    suspend fun qrKey(): String?

    suspend fun qrImage(key: String): ImageBitmap?

    suspend fun qrCheck(key: String): QrStatus

    // ---- catalogue ----
    suspend fun search(keyword: String): SearchResults?

    suspend fun newReleases(): List<Playlist>?

    suspend fun newAlbums(
        offset: Int = 0,
        limit: Int = 12,
    ): List<Playlist>?

    suspend fun hotPlaylists(
        offset: Int = 0,
        limit: Int = 12,
    ): List<Playlist>? = null

    suspend fun playlistSquare(
        category: String,
        offset: Int,
        limit: Int,
    ): List<Playlist>? = null

    suspend fun toplists(): List<Playlist>?

    suspend fun dailySongs(): List<Song>?

    suspend fun personalPlaylists(): List<Playlist>?

    /** 本人创建的网易云歌单：新建并返回云端歌单 id。 */
    suspend fun createPlaylist(name: String): Long? = null

    /** 本人创建的网易云歌单：添加 / 移除一首网易云歌曲，真实写入云端。 */
    suspend fun addSongToPlaylist(
        playlistId: Long,
        songId: Long,
    ): Boolean = false

    suspend fun removeSongFromPlaylist(
        playlistId: Long,
        songId: Long,
    ): Boolean = false

    /** 本人创建的网易云歌单：按已加载歌曲的新顺序重排，保留未加载曲目的原槽位。 */
    suspend fun reorderPlaylistSongs(
        playlistId: Long,
        orderedLoadedSongIds: List<Long>,
    ): Boolean = false

    /** 非本人创建的网易云歌单：收藏 / 取消收藏，真实同步网易云。 */
    suspend fun setPlaylistSubscribed(
        playlistId: Long,
        subscribed: Boolean,
    ): Boolean = false

    /** 读取歌单详情里的云端 subscribed 状态；未登录或接口不可用时返回 null。 */
    suspend fun playlistSubscribed(playlistId: Long): Boolean? = null

    suspend fun playlistSongs(id: Long): List<Song>?

    suspend fun albumSongs(id: Long): List<Song>?

    suspend fun artistSongs(id: Long): List<Song>?

    /** Portrait + biography; null when the source cannot provide them. */
    suspend fun artistInfo(id: Long): ArtistInfo? = null

    suspend fun albumDescription(id: Long): String?

    suspend fun songDetail(id: Long): Song?

    /** Same as [songDetail] but keeps network / login / risk-control failures distinguishable. */
    suspend fun songDetailResult(id: Long): MusicLoadResult<Song?> = MusicLoadResult(songDetail(id))

    suspend fun lyric(id: Long): List<LyricLine>?

    /** Same as [lyric] but distinguishes no-lyric (empty + no error) from request failure. */
    suspend fun lyricResult(id: Long): MusicLoadResult<List<LyricLine>> = MusicLoadResult(lyric(id).orEmpty())

    suspend fun comments(id: Long): List<CommentItem>?

    suspend fun allComments(id: Long): List<CommentItem>?

    suspend fun commentPage(
        id: Long,
        offset: Int,
        limit: Int,
    ): CommentPage? = null

    suspend fun commentReplies(
        id: Long,
        parentId: Long,
        offset: Int,
        limit: Int,
    ): CommentPage? = null

    suspend fun likeComment(
        id: Long,
        commentId: Long,
        like: Boolean,
    ): Boolean = false

    suspend fun postComment(
        id: Long,
        content: String,
        replyToId: Long?,
    ): CommentActionResult = CommentActionResult(ok = false, message = "当前版本暂不支持发表评论")

    suspend fun deleteComment(
        id: Long,
        commentId: Long,
    ): CommentActionResult = CommentActionResult(ok = false, message = "当前版本暂不支持删除评论")

    suspend fun songSocial(id: Long): SongSocial?

    suspend fun likeSong(
        id: Long,
        like: Boolean,
    ): Boolean?

    suspend fun artistAlbums(id: Long): List<Playlist>?

    suspend fun songUrl(id: Long): String?

    suspend fun songUrlAt(
        id: Long,
        level: String,
    ): com.kyant.backdrop.catalog.appstore.music.SongStream?

    suspend fun songQualities(id: Long): List<SongQuality>?

    suspend fun profile(): UserProfile?

    suspend fun stats(): PlayStats?

    // ---- media ----
    suspend fun image(
        url: String,
        maxEdge: Int = RemoteLimits.IMAGE_DISK_EDGE,
    ): ImageBitmap?
}
