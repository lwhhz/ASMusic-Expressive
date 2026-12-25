package com.kyant.backdrop.catalog

/**
 * 进度条寻址（从 [MusicBridgeImpl.seek] 抽出）：
 * ExoPlayer 会把「寻址到最末尾」钳回最后一个可解码采样，导致进度条回跳；
 * 因此时长足够（> 600ms）时把目标位置限制在结束前 500ms，让歌曲自然播完。
 * 目标位置先记入待处理寻址、交给播放器，再落盘当前播放快照。
 */
internal class PlaybackSeeker(
    private val durationMs: () -> Long,
    private val onPendingSeek: (Long) -> Unit,
    private val applySeek: (Long) -> Unit,
    private val persist: () -> Unit,
) {
    fun seek(ms: Long) {
        val target = clamp(ms, durationMs())
        onPendingSeek(target)
        applySeek(target)
        persist()
    }

    companion object {
        fun clamp(
            ms: Long,
            durationMs: Long,
        ): Long {
            val upper = if (durationMs > 600L) durationMs - 500L else Long.MAX_VALUE
            return ms.coerceIn(0L, upper)
        }
    }
}
