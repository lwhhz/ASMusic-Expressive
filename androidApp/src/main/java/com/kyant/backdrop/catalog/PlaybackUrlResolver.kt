package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song

/**
 * 取流并同步播放品质状态（从 [MusicBridgeImpl.resolveUrl] 抽出）：
 * 未显式指定音质时用当前目标音质；取流失败且在更新播放状态时清空 currentQuality；
 * 成功且在更新播放状态时把实际命中的档位写回状态；预热等场景可关闭状态更新，只拿地址。
 * 起播 / 切换音质需要具体失败原因时用 [resolveOutcome]。
 */
internal class PlaybackUrlResolver(
    private val targetQuality: () -> String,
    private val resolveStream: suspend (Song, String) -> StreamOutcome,
    private val onQualityUnavailable: () -> Unit,
    private val onResolvedQuality: (String) -> Unit,
) {
    suspend fun resolve(
        song: Song,
        updatePlaybackQuality: Boolean = true,
        qualityLevel: String? = null,
    ): String? = resolveOutcome(song, updatePlaybackQuality, qualityLevel).stream?.url

    suspend fun resolveOutcome(
        song: Song,
        updatePlaybackQuality: Boolean = true,
        qualityLevel: String? = null,
    ): StreamOutcome {
        val requestedQuality = qualityLevel ?: targetQuality()
        val outcome = resolveStream(song, requestedQuality)
        val stream = outcome.stream
        if (stream == null) {
            if (updatePlaybackQuality) onQualityUnavailable()
            return outcome
        }
        if (updatePlaybackQuality) onResolvedQuality(stream.effectiveLevel)
        return outcome
    }
}
