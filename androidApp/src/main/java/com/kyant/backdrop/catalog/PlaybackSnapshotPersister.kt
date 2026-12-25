package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.PlayMode
import com.kyant.backdrop.catalog.appstore.music.Song

/**
 * 播放快照的按需落盘：把当前歌曲 / 队列 / 播放模式 / 进度 / 音质 / 心动快照拼成
 * [PlaybackSnapshot]，编码后写入配置。
 *
 * 从 [MusicBridgeImpl.writeCurrentPlayback] 抽出：
 * - 没有当前歌曲直接跳过；编码失败也跳过；
 * - 写入时无论 JSON 是否重复都会记录本次时间 [lastPersistAt]，供
 *   [com.kyant.backdrop.catalog.appstore.music.PlaybackPersistencePolicy.shouldPersistProgress] 节流；
 * - JSON 与上次相同则不重复写，避免每次 tick 的无谓落盘；
 * - 冷启动如果恢复了旧版散落字段生成的快照，调用方用 [markRestored] 把上次 JSON 置空，
 *   让紧接着的写回一定发生。
 */
internal class PlaybackSnapshotPersister(
    private val currentSong: () -> Song?,
    private val queue: () -> List<Song>,
    private val queueIndex: () -> Int,
    private val playMode: () -> PlayMode,
    private val positionMs: () -> Long,
    private val qualityOverride: () -> String?,
    private val currentQualityLevel: () -> String?,
    private val source: () -> PlaybackSourceContext,
    private val writeJson: (String) -> Unit,
    private val now: () -> Long,
) {
    var lastPersistAt: Long = 0L
        private set

    private var lastJson: String? = null

    fun markRestored(snapshotJson: String?) {
        lastJson = snapshotJson
    }

    fun write(at: Long = now()) {
        val song = currentSong() ?: return
        val snapshot =
            PlaybackSnapshot(
                currentSong = song,
                queue = queue(),
                queueIndex = queueIndex(),
                playMode = playMode(),
                positionMs = positionMs(),
                qualityOverride = qualityOverride(),
                currentQualityLevel = currentQualityLevel(),
                source = source(),
            )
        val json = runCatching { PlaybackSnapshotCodec.encode(snapshot) }.getOrNull() ?: return
        lastPersistAt = at
        if (json == lastJson) return
        lastJson = json
        writeJson(json)
    }
}
