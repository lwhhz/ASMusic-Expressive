package com.kyant.backdrop.catalog

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.kyant.backdrop.catalog.appstore.music.CacheEvictionPolicy
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.SongStorageInfo
import com.kyant.backdrop.catalog.appstore.music.platformKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

@androidx.annotation.OptIn(UnstableApi::class)
private class AudioTapRenderersFactory(
    context: Context,
    private val analyzer: LegacyAudioAnalyzer,
) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink =
        DefaultAudioSink
            .Builder(context)
            .setAudioProcessors(arrayOf(analyzer))
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .build()
}

/** Real playback via Media3/ExoPlayer + a 200ms position ticker for the lyric cards. */
@androidx.annotation.OptIn(UnstableApi::class)
class MusicPlayer(
    context: Context,
    private val state: MusicState,
    private val onError: (String) -> Unit,
    private val onEnded: () -> Unit = {},
    cacheLimitBytes: Long = 512L * 1024 * 1024,
) {
    private val appContext = context
    val exoPlayer: ExoPlayer get() = player

    /**
     * Set by the bridge after construction. When a network/IO error interrupted
     * playback, [toggle] calls this so the URL is resolved and prepared again
     * instead of a bare [ExoPlayer.play] on a dead media item.
     */
    @Volatile var resumeRetry: (() -> Unit)? = null

    /** Reports actual ExoPlayer playing transitions (not desired UI state) for play-session tracking. */
    @Volatile var onPlayingChanged: ((Boolean) -> Unit)? = null

    /** Called on each 500ms ticker tick while playing; used for threshold checkpointing. */
    @Volatile var onPlaybackTick: (() -> Unit)? = null

    /** 由桥接层注入：加载歌曲封面的本地 JPEG（供系统 MediaSession / 通知 / 锁屏读取）。 */
    @Volatile var artworkLoader: (suspend (Song) -> PlayerArtwork?)? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var artworkJob: Job? = null

    @Volatile private var needsReload = false
    private val downloadsDir = File(context.filesDir, "downloads").apply { mkdirs() }
    private val cacheUrlPrefs = context.getSharedPreferences("audio_cache_urls", Context.MODE_PRIVATE)
    private val cacheManifest = AudioCacheManifest(context)
    private val cacheEvictor = ConfigurableCacheEvictor(cacheLimitBytes)
    private val audioCache =
        SimpleCache(
            File(context.filesDir, "audio_cache"),
            cacheEvictor,
            StandaloneDatabaseProvider(context),
        )
    private val cacheDataSourceFactory =
        CacheDataSource
            .Factory()
            .setCache(audioCache)
            .setUpstreamDataSourceFactory(DefaultHttpDataSource.Factory())
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    private val localDataSourceFactory = DefaultDataSource.Factory(context, DefaultHttpDataSource.Factory())

    // Streams go through CacheDataSource; local content/file URIs bypass the audio cache.
    private val mediaDataSourceFactory =
        SchemeDispatchDataSourceFactory(
            cacheDataSourceFactory,
            localDataSourceFactory,
        )

    /** Latest decoded-audio energy window; Expressive visuals poll this without extra permissions. */
    val audioAnalyzer = LegacyAudioAnalyzer()

    private val playbackAudioAttributes =
        AudioAttributes
            .Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
    private val player =
        ExoPlayer
            .Builder(context, AudioTapRenderersFactory(context, audioAnalyzer))
            .setMediaSourceFactory(DefaultMediaSourceFactory(mediaDataSourceFactory))
            // Let ExoPlayer request/abandon audio focus (handleAudioFocus = true) and pause
            // when headphones or Bluetooth disconnect.
            .setAudioAttributes(playbackAudioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            // Keep CPU/Wi-Fi active for network streams while playing with the screen off.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
    private val handler = Handler(Looper.getMainLooper())
    private var tickerRunning = false
    private var released = false

    private val ticker =
        object : Runnable {
            override fun run() {
                if (!tickerRunning) return
                state.positionMs = player.currentPosition.coerceAtLeast(0L)
                val d = player.duration
                if (d > 0) state.durationMs = d
                onPlaybackTick?.invoke()
                if (tickerRunning) handler.postDelayed(this, 500L)
            }
        }

    /** The ticker only runs while audio is actually playing (saves idle wakeups). */
    private fun startTicker() {
        if (!tickerRunning) {
            tickerRunning = true
            handler.post(ticker)
        }
    }

    private fun stopTicker() {
        tickerRunning = false
        handler.removeCallbacks(ticker)
        if (released) return
        state.positionMs = player.currentPosition.coerceAtLeast(0L)
        val d = player.duration
        if (d > 0) state.durationMs = d
    }

    init {
        // Older builds cached Netease encrypted streams under song_* keys. Those
        // cannot be decoded from disk; drop them once and namespace JS streams.
        if (cacheUrlPrefs.getInt("cache_policy_version", 0) < 2) {
            runCatching {
                audioCache.keys.toList().forEach { key ->
                    if (!key.startsWith("js_")) audioCache.removeResource(key)
                }
            }
            cacheUrlPrefs
                .edit()
                .clear()
                .putInt("cache_policy_version", 2)
                .apply()
            cacheManifest.clear()
        }
        cacheEvictor.setLimit(audioCache, cacheLimitBytes)
        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    state.playing = isPlaying
                    if (isPlaying) {
                        startTicker()
                        onPlayingChanged?.invoke(true)
                    } else {
                        // Refresh state.positionMs before notifying so pause persistence saves
                        // the exact current position rather than the previous ticker sample.
                        stopTicker()
                        onPlayingChanged?.invoke(false)
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (!released && playbackState == Player.STATE_ENDED) onEnded()
                }

                override fun onPlayerError(error: PlaybackException) {
                    // A network hiccup leaves the media item unusable; the next play
                    // press must re-resolve / re-prepare instead of just play().
                    needsReload = true
                    state.playing = false
                    stopTicker()
                    onPlayingChanged?.invoke(false)
                    onError("播放失败：${error.message ?: "音源不可访问"}")
                }
            },
        )
    }

    fun playLocal(
        song: Song,
        uri: String,
    ) = startMedia(uri, null, song)

    fun playUrl(
        song: Song,
        url: String,
        quality: String,
        autoPlay: Boolean = true,
        startPositionMs: Long = 0L,
    ) {
        val cacheKey = cacheKey(song.id, quality)
        cacheUrlPrefs.edit().putString(cacheKey, url).apply()
        startMedia(url, cacheKey, song, autoPlay, startPositionMs)
    }

    /** Streams [url] into the playback cache so a later play/seek needs no network. */
    fun prefetchToCache(
        songId: Long,
        quality: String,
        url: String,
    ) {
        val key = cacheKey(songId, quality)
        // A previous entry must not stay marked complete while a new prefetch is
        // in flight or only partially written.
        cacheManifest.remove(key)
        runCatching {
            cacheUrlPrefs.edit().putString(key, url).apply()
            val dataSource = cacheDataSourceFactory.createDataSource()
            val spec =
                DataSpec
                    .Builder()
                    .setUri(Uri.parse(url))
                    .setKey(key)
                    .build()
            var reachedEof = false
            var total = 0L
            try {
                dataSource.open(spec)
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = dataSource.read(buffer, 0, buffer.size)
                    if (read == -1) {
                        reachedEof = true
                        break
                    }
                    total += read
                    if (total > MAX_PREFETCH_BYTES) break
                }
            } finally {
                runCatching { dataSource.close() }
            }
            if (reachedEof && total > 0L &&
                runCatching { audioCache.isCached(key, 0L, total) }.getOrDefault(false)
            ) {
                cacheManifest.markComplete(key, url, total)
            }
        }.onFailure { cacheManifest.remove(key) }
    }

    /** 播放器里是否已经装了一个媒体项（冷启动恢复的歌曲还没装，需要先起播）。 */
    fun hasMediaItem(): Boolean = player.mediaItemCount > 0

    /** 冷启动时预热 SimpleCache 索引：首次 isCached 会触发磁盘扫描。 */
    fun warmCache() {
        runCatching { audioCache.isCached("__warm__", 0L, 1L) }
    }

    fun hasCompleteCache(
        songId: Long,
        quality: String,
        expectedBytes: Long,
    ): Boolean {
        val key = cacheKey(songId, quality)
        // expectedBytes from search APIs may describe another quality or be missing;
        // only the manifest recorded by a completed prefetch is authoritative.
        val entry = cacheManifest.get(key) ?: return false
        if (!entry.complete || entry.totalBytes <= 0L) return false
        val complete =
            runCatching {
                audioCache.isCached(key, 0L, entry.totalBytes)
            }.getOrDefault(false)
        // Spans can be evicted while the manifest entry survives; drop stale index
        // rows so the next check does not keep trusting them.
        if (!complete) cacheManifest.remove(key)
        return complete
    }

    /** Play a fully cached song without resolving a fresh, signed stream URL. */
    fun playCached(
        song: Song,
        quality: String,
    ) {
        val key = cacheKey(song.id, quality)
        val cachedUrl =
            cacheUrlPrefs.getString(key, null)
                ?: cacheManifest.get(key)?.url
                ?: "https://cache.local/js_${song.id}.mp3"
        startMedia(cachedUrl, key, song)
    }

    private fun createMediaItem(
        song: Song,
        uri: String,
        cacheKey: String?,
        artwork: PlayerArtwork? = null,
    ): MediaItem {
        val metadataBuilder =
            MediaMetadata
                .Builder()
                .setTitle(song.name)
                .setArtist(song.artist)
                .setAlbumTitle(song.album)
                .setIsBrowsable(false)
                .setIsPlayable(true)
        if (artwork != null) {
            metadataBuilder
                .setArtworkData(artwork.bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                .setArtworkUri(artwork.uri)
        } else {
            // 远端封面 URL 仅作占位兜底；本地封面就绪后会通过 replaceMediaItem 替换为 artworkData + FileProvider URI。
            metadataBuilder.setArtworkUri(song.coverUrl?.let { Uri.parse(it) })
        }
        return MediaItem
            .Builder()
            .setMediaId(song.platformKey)
            .setUri(uri)
            .setCustomCacheKey(cacheKey)
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    /** Build a MediaItem for system resumption; network items use the same cache key as normal playback. */
    fun buildMediaItem(
        song: Song,
        uri: String,
        quality: String?,
        artwork: PlayerArtwork? = null,
    ): MediaItem = createMediaItem(song, uri, quality?.let { cacheKey(song.id, it) }, artwork)

    /** 封面加载完成后只更新当前 MediaItem 的 metadata，不重启播放、不改变进度。 */
    private fun requestArtwork(song: Song) {
        artworkJob?.cancel()
        val loader = artworkLoader ?: return
        val mediaId = song.platformKey
        artworkJob =
            scope.launch {
                val artwork =
                    try {
                        loader(song)
                    } catch (_: Throwable) {
                        null
                    } ?: return@launch
                if (released) return@launch
                val current = player.currentMediaItem ?: return@launch
                if (current.mediaId != mediaId) return@launch
                val index = player.currentMediaItemIndex
                val metadata =
                    current.mediaMetadata
                        .buildUpon()
                        .setArtworkData(artwork.bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                        .setArtworkUri(artwork.uri)
                        .build()
                player.replaceMediaItem(index, current.buildUpon().setMediaMetadata(metadata).build())
                PlaybackService.refresh(song)
            }
    }

    fun cachedUrl(
        songId: Long,
        quality: String,
    ): String? {
        val key = cacheKey(songId, quality)
        return cacheUrlPrefs.getString(key, null) ?: cacheManifest.get(key)?.url
    }

    fun cachedFallbackUrl(songId: Long): String = "https://cache.local/js_$songId.mp3"

    private fun startMedia(
        uri: String,
        cacheKey: String?,
        song: Song,
        autoPlay: Boolean = true,
        startPositionMs: Long = 0L,
    ) {
        val item = createMediaItem(song, uri, cacheKey)
        player.setMediaItem(item)
        if (startPositionMs > 0L) player.seekTo(startPositionMs)
        needsReload = false
        player.prepare()
        if (autoPlay) player.play() else state.playing = false
        if (autoPlay) state.playing = true
        appContext.startService(Intent(appContext, PlaybackService::class.java))
        PlaybackService.refresh(song)
        requestArtwork(song)
        if (autoPlay) startTicker()
    }

    private companion object {
        const val MAX_PREFETCH_BYTES = 300L * 1024L * 1024L
    }

    private fun cacheKey(
        songId: Long,
        quality: String,
    ): String = "js_${songId}_$quality"

    fun setAudioCacheLimit(bytes: Long) {
        cacheEvictor.setLimit(audioCache, bytes.coerceAtLeast(0L))
    }

    fun audioCacheBytes(): Long = runCatching { audioCache.getCacheSpace() }.getOrDefault(0L)

    fun clearAudioCache() {
        runCatching { audioCache.keys.toList().forEach { audioCache.removeResource(it) } }
        cacheUrlPrefs
            .edit()
            .clear()
            .putInt("cache_policy_version", 2)
            .apply()
        cacheManifest.clear()
    }

    /** Local cache/download size. Future download support only needs to write <id>.* here. */
    fun songStorageInfo(songId: Long): SongStorageInfo {
        val downloaded =
            runCatching {
                downloadsDir
                    .listFiles { file ->
                        file.isFile && file.name.substringBefore('.').toLongOrNull() == songId
                    }?.sumOf { it.length() } ?: 0L
            }.getOrDefault(0L)
        val cached =
            runCatching {
                audioCache
                    .getKeys()
                    .filter { it.startsWith("js_${songId}_") }
                    .sumOf { key ->
                        audioCache.getCachedSpans(key).sumOf { span ->
                            if (span.isCached) span.length else 0L
                        }
                    }
            }.getOrDefault(0L)
        return SongStorageInfo(
            cachedBytes = cached.coerceAtLeast(0L),
            downloadedBytes = downloaded,
            downloaded = downloaded > 0L,
        )
    }

    fun toggle() {
        if (player.isPlaying) {
            player.pause()
        } else {
            resumePlay()
        }
    }

    /** Play (or retry a failed network stream). Used by the system media session too. */
    fun resumePlay() {
        val retry = resumeRetry
        if (needsReload && retry != null) {
            needsReload = false
            retry()
        } else {
            player.play()
        }
    }

    fun pause() {
        player.pause()
    }

    /**
     * Stop immediately and drop the current media item. Used when switching songs:
     * the previous track must not keep playing while the new URL is being resolved.
     */
    fun stopNow() {
        runCatching {
            player.pause()
            player.stop()
            player.clearMediaItems()
        }
        state.playing = false
        onPlayingChanged?.invoke(false)
        state.positionMs = 0L
        needsReload = false
        stopTicker()
    }

    /** Single-song repeat: restart the current stream without resolving a new URL. */
    fun replay() {
        player.seekTo(0)
        player.play()
        state.positionMs = 0L
    }

    fun seek(ms: Long) {
        player.seekTo(ms.coerceAtLeast(0L))
        state.positionMs = ms.coerceAtLeast(0L)
    }

    fun release() {
        released = true
        artworkJob?.cancel()
        scope.cancel()
        tickerRunning = false
        handler.removeCallbacks(ticker)
        player.release()
        audioCache.release()
    }
}

/** Routes http(s) streams through the cache and local/content URIs through DefaultDataSource. */
@UnstableApi
private class SchemeDispatchDataSourceFactory(
    private val cachedFactory: DataSource.Factory,
    private val localFactory: DataSource.Factory,
) : DataSource.Factory {
    override fun createDataSource(): DataSource = SchemeDispatchDataSource(cachedFactory, localFactory)
}

@UnstableApi
private class SchemeDispatchDataSource(
    private val cachedFactory: DataSource.Factory,
    private val localFactory: DataSource.Factory,
) : DataSource {
    private val listeners = ArrayList<TransferListener>()
    private var delegate: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners.add(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme?.lowercase()
        val factory = if (scheme == "http" || scheme == "https") cachedFactory else localFactory
        val source = factory.createDataSource()
        listeners.forEach { source.addTransferListener(it) }
        delegate = source
        return source.open(dataSpec)
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int = delegate?.read(buffer, offset, length) ?: 0

    override fun getUri(): Uri? = delegate?.uri

    override fun close() {
        val source = delegate
        delegate = null
        source?.close()
    }
}

/** LRU evictor with a runtime-adjustable byte limit (512MB..5GB in the UI). */
@UnstableApi
private class ConfigurableCacheEvictor(
    @Volatile private var maxBytes: Long,
) : CacheEvictor {
    private val tracker = ApproxLruTracker()
    private val seedLock = Any()

    @Volatile
    private var seeded = false

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() = Unit

    override fun onStartFile(
        cache: Cache,
        key: String,
        position: Long,
        length: Long,
    ) {
        ensureSeeded(cache)
        tracker.touch(key)
        evict(cache)
    }

    override fun onSpanAdded(
        cache: Cache,
        span: CacheSpan,
    ) {
        ensureSeeded(cache)
        tracker.touch(span.key)
        evict(cache)
    }

    override fun onSpanRemoved(
        cache: Cache,
        span: CacheSpan,
    ) = Unit

    override fun onSpanTouched(
        cache: Cache,
        oldSpan: CacheSpan,
        newSpan: CacheSpan,
    ) {
        ensureSeeded(cache)
        tracker.touch(oldSpan.key)
    }

    fun setLimit(
        cache: Cache,
        bytes: Long,
    ) {
        maxBytes = bytes.coerceAtLeast(0L)
        evict(cache)
    }

    /** Seeds the LRU order once from the persisted cache; later updates are O(1). */
    private fun ensureSeeded(cache: Cache) {
        if (seeded) return
        synchronized(seedLock) {
            if (seeded) return
            val initial =
                runCatching {
                    cache.keys
                        .mapNotNull { key ->
                            val spans =
                                runCatching { cache.getCachedSpans(key) }.getOrNull()
                                    ?: return@mapNotNull null
                            val newest =
                                spans.maxOfOrNull { span ->
                                    maxOf(
                                        span.lastTouchTimestamp,
                                        runCatching { span.file?.lastModified() ?: 0L }.getOrDefault(0L),
                                    )
                                } ?: return@mapNotNull null
                            key to newest
                        }.sortedBy { it.second }
                }.getOrDefault(emptyList())
            tracker.seed(initial)
            seeded = true
        }
    }

    private fun evict(cache: Cache) {
        val limit = maxBytes
        val space = cache.cacheSpace
        if (!CacheEvictionPolicy.shouldEvict(limit, space)) return
        val target = CacheEvictionPolicy.targetBytes(limit)
        if (space <= target) return

        // Walk keys from least recently used and only inspect as many as needed to
        // cover the overage; each batch lands around 90% of the limit.
        val excess = space - target
        var estimated = 0L
        val selected = ArrayList<String>()
        for (key in tracker.snapshotOldestFirst()) {
            if (estimated >= excess) break
            val spans = runCatching { cache.getCachedSpans(key) }.getOrNull()
            if (spans == null || spans.isEmpty()) {
                tracker.remove(key)
                continue
            }
            val cachedBytes = spans.filter { it.isCached && it.length > 0L }.sumOf { it.length }
            if (cachedBytes <= 0L) continue
            selected.add(key)
            estimated += cachedBytes
        }
        for (key in selected) {
            if (cache.cacheSpace <= target) break
            val spans = runCatching { cache.getCachedSpans(key) }.getOrNull() ?: emptyList()
            for (span in spans) {
                if (span.isCached) runCatching { cache.removeSpan(span) }
            }
            tracker.remove(key)
        }

        // Safety net if LRU metadata was incomplete (e.g. external span changes).
        if (cache.cacheSpace > target) {
            val spans =
                runCatching {
                    cache.keys
                        .flatMap { key -> cache.getCachedSpans(key) }
                        .filter { it.isCached && it.length > 0L }
                        .sortedWith(
                            compareBy<CacheSpan> { it.lastTouchTimestamp }
                                .thenBy { span ->
                                    runCatching { span.file?.lastModified() ?: 0L }.getOrDefault(0L)
                                },
                        )
                }.getOrDefault(emptyList())
            for (span in spans) {
                if (cache.cacheSpace <= target) break
                runCatching { cache.removeSpan(span) }
                tracker.remove(span.key)
            }
        }
    }
}
