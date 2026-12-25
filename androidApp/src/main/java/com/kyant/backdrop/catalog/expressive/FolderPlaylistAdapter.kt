package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.SafTreeUris
import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

internal data class FolderAdaptationOutcome(
    val songs: List<Song>,
    val total: Int,
    val matched: Int,
)

internal data class FolderAdaptationRun(
    val outcome: FolderAdaptationOutcome,
    val status: String,
    val saved: Boolean,
)

/**
 * 文件夹歌单的联网元数据适配：
 * - 仅处理当前持久授权目录下的本地歌曲，其他歌曲原位不变；
 * - 以「文档 URI + size + lastModified」指纹查询缓存，命中直接复用，文件变化自动重新匹配；
 * - 低并发（默认 2）请求，失败在当前歌曲上短重试 1 次，未匹配负缓存 10 分钟；
 * - 仅在高可信匹配时更新歌名 / 歌手 / 专辑 / 封面，始终保留本地 id、platform=Local 与文档 URI。
 */
internal class FolderPlaylistAdapter(
    private val cache: AdaptationMatchCache,
    private val match: suspend (TrackMetadataQuery) -> TrackMetadataMatch?,
    private val replacePlaylist: suspend (String, List<Song>, Map<String, String>) -> Boolean,
    private val updateMetadata: suspend (String, Map<String, String>) -> Boolean,
    concurrency: Int = 2,
    private val retryDelayMs: Long = 400L,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    private val permits = Semaphore(concurrency.coerceAtLeast(1))

    suspend fun adaptPlaylist(
        playlist: LocalPlaylist,
        forceFreshMisses: Boolean = false,
        onProgress: suspend (done: Int, total: Int, matched: Int) -> Unit = { _, _, _ -> },
    ): FolderAdaptationRun {
        val treeUri = FolderPlaylistMeta.treeUriOf(playlist.metadata)
        if (treeUri == null) {
            return FolderAdaptationRun(
                outcome = FolderAdaptationOutcome(songs = playlist.songs, total = 0, matched = 0),
                status = FolderPlaylistMeta.ADAPT_FAILED,
                saved = false,
            )
        }
        val stamps = TrackFileStamps.decode(playlist.metadata[FolderPlaylistMeta.KEY_TRACK_STAMPS])
        val targets =
            playlist.songs.mapIndexedNotNull { index, song ->
                if (isManaged(song, treeUri)) index to song else null
            }
        val total = targets.size
        if (total > 0) {
            updateMetadata(
                playlist.id,
                playlist.metadata +
                    mapOf(
                        FolderPlaylistMeta.KEY_ADAPT_STATUS to FolderPlaylistMeta.ADAPT_RUNNING,
                        FolderPlaylistMeta.KEY_ADAPT_TOTAL to total.toString(),
                        FolderPlaylistMeta.KEY_ADAPT_MATCHED to "0",
                    ),
            )
        }
        val results = ConcurrentHashMap<Int, AdaptResult>()
        val progressLock = Mutex()
        var done = 0
        var matched = 0
        try {
            if (total > 0) {
                coroutineScope {
                    targets
                        .map { (index, song) ->
                            async {
                                permits.withPermit {
                                    val result = adaptOne(song, stamps, forceFreshMisses)
                                    results[index] = result
                                    val snapshot =
                                        progressLock.withLock {
                                            done++
                                            if (result.matched) matched++
                                            Triple(done, matched, total)
                                        }
                                    onProgress(snapshot.first, snapshot.second, snapshot.third)
                                }
                            }
                        }.awaitAll()
                }
            }
        } catch (cancellation: CancellationException) {
            withContext(NonCancellable) {
                runCatching {
                    updateMetadata(
                        playlist.id,
                        playlist.metadata + (FolderPlaylistMeta.KEY_ADAPT_STATUS to FolderPlaylistMeta.ADAPT_PENDING),
                    )
                }
            }
            throw cancellation
        }
        val finalSongs = playlist.songs.mapIndexed { index, song -> results[index]?.song ?: song }
        val finalMatched = results.values.count { it.matched }
        val status =
            when {
                total == 0 || finalMatched == total -> FolderPlaylistMeta.ADAPT_COMPLETED
                finalMatched > 0 -> FolderPlaylistMeta.ADAPT_PARTIAL
                else -> FolderPlaylistMeta.ADAPT_UNMATCHED
            }
        val finalMetadata =
            playlist.metadata +
                mapOf(
                    FolderPlaylistMeta.KEY_ADAPT_STATUS to status,
                    FolderPlaylistMeta.KEY_ADAPT_TOTAL to total.toString(),
                    FolderPlaylistMeta.KEY_ADAPT_MATCHED to finalMatched.toString(),
                    FolderPlaylistMeta.KEY_ADAPT_UPDATED_AT to now().toString(),
                )
        val saved = replacePlaylist(playlist.id, finalSongs, finalMetadata)
        if (!saved) {
            runCatching {
                updateMetadata(
                    playlist.id,
                    playlist.metadata + (FolderPlaylistMeta.KEY_ADAPT_STATUS to FolderPlaylistMeta.ADAPT_FAILED),
                )
            }
        }
        return FolderAdaptationRun(
            outcome = FolderAdaptationOutcome(songs = finalSongs, total = total, matched = finalMatched),
            status = status,
            saved = saved,
        )
    }

    private suspend fun adaptOne(
        song: Song,
        stamps: Map<String, Long>,
        forceFreshMisses: Boolean,
    ): AdaptResult {
        val fingerprint =
            TrackFileFingerprint.of(
                documentUri = song.sourceId,
                sizeBytes = song.sizeBytes,
                lastModifiedMs = stamps[song.sourceId] ?: 0L,
            )
        when (val cached = cache.lookup(fingerprint)) {
            is AdaptationCacheLookup.Matched -> {
                return AdaptResult(applyMatch(song, cached.match), matched = true)
            }

            is AdaptationCacheLookup.Negative -> {
                if (!forceFreshMisses) return AdaptResult(song, matched = false)
            }

            AdaptationCacheLookup.Missing -> {
                // 继续联网匹配。
            }
        }
        val query =
            TrackMetadataQuery(
                name = song.name,
                artist = song.artist,
                album = song.album,
                durationMs = song.durationMs,
            )
        var attempt = 0
        while (attempt < MAX_ATTEMPTS) {
            try {
                val found = match(query)
                if (found != null && found.score >= TrackMetadataMatcher.ACCEPT_SCORE) {
                    cache.storeMatch(fingerprint, found)
                    return AdaptResult(applyMatch(song, found), matched = true)
                }
                cache.storeNegative(fingerprint)
                return AdaptResult(song, matched = false)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                attempt++
                if (attempt < MAX_ATTEMPTS && retryDelayMs > 0L) sleep(retryDelayMs)
            }
        }
        return AdaptResult(song, matched = false)
    }

    private fun applyMatch(
        song: Song,
        match: TrackMetadataMatch,
    ): Song {
        val candidate = match.candidate
        val displayName = candidate.name.trim().ifBlank { song.name }
        val displayArtist = candidate.artist.trim().ifBlank { song.artist }
        val displayAlbum = candidate.album.trim().ifBlank { song.album }
        val displayCover = candidate.coverUrl?.trim()?.takeIf { it.isNotEmpty() } ?: song.coverUrl
        return song.copy(
            name = displayName,
            artist = displayArtist,
            album = displayAlbum,
            coverUrl = displayCover,
            platform = MusicPlatform.Local,
            sourceId = song.sourceId,
        )
    }

    private data class AdaptResult(
        val song: Song,
        val matched: Boolean,
    )

    internal companion object {
        private const val MAX_ATTEMPTS = 2

        fun isManaged(
            song: Song,
            treeUri: String,
        ): Boolean = song.platform == MusicPlatform.Local && SafTreeUris.isDocumentUnderTree(treeUri, song.sourceId)
    }
}
