package com.kyant.backdrop.catalog

import android.content.Context
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey

/**
 * 设备本地曲库的门面：MediaStore 扫描、已下载目录索引、本地 URI 判定。
 *
 * 从 [MusicBridgeImpl] 抽出的第一块“本地库”职责：[SharedMusic] 持有、扫描结果缓存
 * （[songsById]）、权限申请与 `state.downloadedSongKeys` 的回填。桥接层只保留下载队列与
 * 音源解析这类需要网络上下文的编排逻辑。
 */
internal class LocalLibraryRepository(
    appContext: Context,
    private val state: MusicState,
    coverBytes: suspend (Song) -> ByteArray? = { null },
    /** 权限请求入口；测试或无 Activity 场景注入返回 false 的实现。 */
    private val requestPermission: (String, (Boolean) -> Unit) -> Unit,
) {
    private val shared = SharedMusic(appContext, coverBytes)

    /** 扫描过的设备本地曲目（仅 Local 平台，不含远程平台的已下载歌曲），按 MediaStore id 索引。 */
    @Volatile
    private var songsById: Map<Long, Song> = emptyMap()

    fun hasPermission(): Boolean = shared.canScan()

    fun requestMediaPermission(onResult: (Boolean) -> Unit) {
        if (shared.canScan()) onResult(true) else requestPermission(shared.readPermission(), onResult)
    }

    /** 是否已扫描到这首本地曲目（不触发扫描）。 */
    fun contains(id: Long): Boolean = songsById.containsKey(id)

    /** 已扫描到的本地曲目，取不到返回 null（不触发磁盘扫描）。 */
    fun song(id: Long): Song? = songsById[id]

    fun canPlay(sourceId: String): Boolean = shared.canPlayLocal(sourceId)

    /** 本地（含已下载）曲目的可播放 URI，取不到返回 null。 */
    fun uriFor(song: Song): String? = shared.uriFor(song)

    fun downloadedKeys(): Set<String> = shared.downloadedKeys()

    /** Records a completed download: online metadata is persisted and the key joins the state set. */
    fun markDownloaded(song: Song) {
        shared.rememberDownloadMeta(song)
        state.addDownloadedKey(song.platformKey)
    }

    /** Persists online metadata resolved later for a legacy download that only stored key → URI. */
    fun rememberDownloadMeta(song: Song) {
        shared.rememberDownloadMeta(song)
    }

    suspend fun download(
        song: Song,
        url: String,
    ): String = shared.download(song, url)

    /** 为 Explayer 目录里早先下载、未内嵌封面的歌曲做一次轻量补齐（每进程一次，限量）。 */
    suspend fun backfillEmbeddedArtwork(knownSongs: List<Song>) {
        shared.backfillEmbeddedArtwork(knownSongs)
    }

    /** Deletes a completed download from disk and from the index with its downloaded flag. */
    suspend fun deleteDownload(song: Song): Boolean {
        val removedKey = shared.deleteDownload(song) ?: return false
        state.removeDownloadedKey(removedKey)
        if (song.platform == MusicPlatform.Local) {
            songsById = songsById - song.id
        }
        return true
    }

    /** 全盘扫描本地音乐，并刷新“已下载”标记。 */
    suspend fun scan(): List<Song> {
        val songs = shared.scan()
        songsById = songs.associateBy { it.id }
        state.addDownloadedKeys(shared.downloadedKeys())
        return songs
    }

    /**
     * 扫描下载目录。扫描期间刚下载完成的歌曲也要计入“已下载”，
     * 否则用户刚下完就看不到标记。
     */
    suspend fun scanDownloads(): List<Song> {
        val keysBeforeScan = state.downloadedSongKeys
        val library = shared.scanDownloads()
        val finishedWhileScanning = state.downloadedSongKeys - keysBeforeScan
        state.addDownloadedKeys(library.sourceKeys + finishedWhileScanning)
        // Downloaded songs keep their remote platform (so online lyrics/cover keep working);
        // only actual device-local songs belong in the local id index used for lyric guards.
        return library.songs
    }

    /** 本地曲目（[MusicPlatform.Local]）与已下载曲目的统一播放入口。 */
    suspend fun playbackUri(song: Song): String? {
        if (song.platform != MusicPlatform.Local || shared.canPlayLocal(song.sourceId)) {
            return shared.uriFor(song)
        }
        return null
    }
}
