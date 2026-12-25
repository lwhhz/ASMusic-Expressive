package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.AudioQuality
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.PlaybackQualitySwitchGate
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.SongQuality
import com.kyant.backdrop.catalog.appstore.music.platformKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 一次取流结果：链接 + 实际生效音质档位。 */
internal data class ResolvedStream(
    val url: String,
    val effectiveLevel: String,
)

/**
 * 手动切换音质（从 [MusicBridgeImpl.setPlaybackQuality] / `cancelQualitySwitch` 抽出）：
 * - 本地 / 已下载歌曲不切音质，只提示；
 * - 每次请求取消上一次任务并用 [PlaybackQualitySwitchGate] 发号，只有最新序号且仍在播同一首歌
 *   的结果才生效，失败保留旧流 / 旧音质覆盖 / 旧进度不动；
 * - 成功时用就绪的链接在原位置重建播放（暂停态切换仍保持暂停、进度不归零），
 *   然后更新 qualityOverride / currentQuality / position / playing 并写快照。
 */
internal class PlaybackQualitySwitcher(
    private val scope: CoroutineScope,
    private val gate: PlaybackQualitySwitchGate,
    private val currentSong: () -> Song?,
    private val downloadedKeys: () -> Set<String>,
    private val defaultQuality: () -> String,
    private val resolveStream: suspend (Song, String) -> StreamOutcome,
    private val currentPositionMs: () -> Long,
    private val isPlaying: () -> Boolean,
    private val playUrl: (song: Song, url: String, quality: String, autoPlay: Boolean, startPositionMs: Long) -> Unit,
    private val applyResult: (qualityOverride: String?, quality: SongQuality, positionMs: Long, playing: Boolean) -> Unit,
    private val writeSnapshot: () -> Unit,
    private val toast: (String) -> Unit,
    private val failureMessage: (MusicPlatform, StreamFailureReason?) -> String,
) {
    private var job: Job? = null

    fun cancel() {
        gate.invalidate()
        job?.cancel()
        job = null
    }

    fun request(level: String?) {
        val song = currentSong() ?: return
        if (song.platform == MusicPlatform.Local || song.platformKey in downloadedKeys()) {
            toast("本地文件使用保存时的音质")
            return
        }
        val requestedQuality = level ?: defaultQuality()
        job?.cancel()
        val token = gate.begin()
        val newJob =
            scope.launch {
                val outcome =
                    runCatching { resolveStream(song, requestedQuality) }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrNull()
                if (!isActive || !gate.isCurrent(token)) return@launch
                val current = currentSong()
                if (current?.id != song.id || current.platform != song.platform) return@launch
                val stream = outcome?.stream
                if (stream == null) {
                    // Keep the old stream, override and position untouched on failure.
                    toast(failureMessage(song.platform, outcome?.failure))
                    return@launch
                }
                val position = currentPositionMs().coerceAtLeast(0L)
                val wasPlaying = isPlaying()
                // Prepare the replacement stream at the same position and keep the
                // old paused/playing state; a paused switch must not reset progress.
                playUrl(song, stream.url, requestedQuality, wasPlaying, position)
                applyResult(
                    level,
                    SongQuality(AudioQuality.from(stream.effectiveLevel)),
                    position,
                    wasPlaying,
                )
                writeSnapshot()
            }
        job = newJob
        newJob.invokeOnCompletion { if (job === newJob) job = null }
    }
}
