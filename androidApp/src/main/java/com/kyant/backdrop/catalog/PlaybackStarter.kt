package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 起播时对播放器 / 缓存的实际操作；桥接层用 MusicPlayer 适配，单测用假实现。 */
internal interface PlaybackOutput {
    fun stopNow()

    fun playLocal(
        song: Song,
        uri: String,
    )

    fun playCached(
        song: Song,
        quality: String,
    )

    fun playUrl(
        song: Song,
        url: String,
        quality: String,
    )

    fun seek(ms: Long)

    suspend fun hasCompleteCache(
        songId: Long,
        quality: String,
        sizeBytes: Long,
    ): Boolean

    suspend fun prefetchToCache(
        songId: Long,
        quality: String,
        url: String,
    )
}

/**
 * 单曲起播流程（从 [MusicBridgeImpl.start] 抽出）：
 * 1. 同步清理：取消音质切换、上一首解析任务、预取，立刻停掉旧流；
 * 2. 立刻记账：开始播放会话、写当前曲目 / 进度 / 队列快照、清掉待处理的 seek；
 * 3. 异步解析：本地文件直接播；否则先查完整缓存直接播；否则解析 URL（先脚本 / 官方回退），
 *    按 `waitForCache` 选择是否先整首缓冲，再播放并调度下一首预取；
 * 4. 每个 await 之后都用 token 校验是否已被更新的起播取代；失败 / 本地不可读时把
 *    playing 置回 false 并提示用户。
 */
internal class PlaybackStarter(
    private val scope: CoroutineScope,
    private val output: PlaybackOutput,
    private val cancelQualitySwitch: () -> Unit,
    private val cancelPlayJob: () -> Unit,
    private val cancelPrefetch: () -> Unit,
    private val setPlayJob: (Job?) -> Unit,
    private val nextToken: () -> Int,
    private val currentToken: () -> Int,
    private val beginProgressSession: (Song) -> Unit,
    private val markStarted: (Song) -> Unit,
    private val clearPendingSeek: () -> Unit,
    private val takePendingSeek: () -> Long?,
    private val prefetchSong: suspend (Song) -> Unit,
    private val localPlaybackUri: suspend (Song) -> String?,
    private val targetQuality: () -> String,
    private val beforeResolve: (Song) -> Unit,
    private val resolveOutcome: suspend (Song) -> StreamOutcome,
    private val shouldWaitForCache: () -> Boolean,
    private val failureMessage: (Song, StreamFailureReason?) -> String,
    private val onPlaybackUnavailable: (String) -> Unit,
    private val onStreamPlayed: (Song) -> Unit = {},
    private val timingLog: (String) -> Unit,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    fun start(song: Song) {
        // Cancel any pending manual quality switch for the previous track and the
        // previous resolution/probe before starting the new track so rapid skips
        // cannot pile up Node/OkHttp work.
        cancelQualitySwitch()
        cancelPlayJob()
        cancelPrefetch()
        // Switching songs must cut the previous stream at once. Otherwise track A
        // keeps playing until B's URL is resolved, and only then gets interrupted.
        output.stopNow()
        // Start tracking a fresh session; actual playing time is only accumulated
        // after ExoPlayer reports isPlaying=true, so failed resolution writes nothing.
        beginProgressSession(song)
        markStarted(song)
        clearPendingSeek()
        // Warm the cache / lyrics for this song so its detail page opens instantly next time.
        // Play history is recorded by PlaySessionTracker only after a valid playback threshold.
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { prefetchSong(song) } }
        }
        val token = nextToken()
        setPlayJob(
            scope.launch {
                val localUri = localPlaybackUri(song)
                if (!isActive || token != currentToken()) return@launch
                if (localUri != null) {
                    output.playLocal(song, localUri)
                    takePendingSeek()?.let { output.seek(it) }
                    return@launch
                }
                if (song.platform == MusicPlatform.Local) {
                    onPlaybackUnavailable(LocalPlaybackMessages.UNAVAILABLE)
                    return@launch
                }
                beforeResolve(song)
                val t0 = now()
                val quality = targetQuality()
                val cached =
                    withContext(Dispatchers.IO) {
                        output.hasCompleteCache(song.id, quality, song.sizeBytes)
                    }
                if (!isActive || token != currentToken()) return@launch
                timingLog("start song=${song.id} cacheCheck=${now() - t0}ms cached=$cached")
                if (cached) {
                    // Avoid resolving a fresh signed URL just to replay a fully cached
                    // song. Media3 reads all bytes from the cache.
                    output.playCached(song, quality)
                    onStreamPlayed(song)
                    takePendingSeek()?.let { output.seek(it) }
                    return@launch
                }
                val tResolveStart = now()
                val outcome = withContext(Dispatchers.IO) { resolveOutcome(song) }
                val url = outcome.stream?.url
                timingLog(
                    "start song=${song.id} resolve=${now() - tResolveStart}ms url=" +
                        "${if (url.isNullOrBlank()) "null" else "ok"}",
                )
                if (!isActive || token != currentToken()) return@launch
                if (url.isNullOrBlank()) {
                    onPlaybackUnavailable(failureMessage(song, outcome.failure))
                } else {
                    if (shouldWaitForCache()) {
                        // Buffer the whole track first so progress never jumps because of
                        // a half-filled stream buffer.
                        withContext(Dispatchers.IO) {
                            runCatching {
                                withTimeoutOrNull(20_000) {
                                    output.prefetchToCache(song.id, quality, url)
                                }
                            }
                        }
                        if (!isActive || token != currentToken()) return@launch
                    }
                    output.playUrl(song, url, quality)
                    onStreamPlayed(song)
                    // A seek may have arrived while the URL was still resolving
                    // (e.g. tapping a lyric card of a song that was not playing yet).
                    takePendingSeek()?.let { output.seek(it) }
                }
            },
        )
    }
}
