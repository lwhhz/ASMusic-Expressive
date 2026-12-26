package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform

/** 取流失败原因；QQ / 酷狗只走第三方 JS 音源，因此只需要区分是否已启用音源和音源是否返回可用地址。 */
internal enum class StreamFailureReason {
    SourceRequired,
    Unavailable,
}

/** 一次取流结果：成功带链接与实际生效档位；失败带原因。 */
internal data class StreamOutcome(
    val stream: ResolvedStream? = null,
    val failure: StreamFailureReason? = null,
) {
    val isSuccess: Boolean get() = stream != null

    companion object {
        fun success(
            url: String,
            effectiveLevel: String,
        ): StreamOutcome = StreamOutcome(ResolvedStream(url, effectiveLevel))

        fun failure(reason: StreamFailureReason): StreamOutcome = StreamOutcome(failure = reason)
    }
}

internal object PlatformStreamPolicy {
    fun failureMessage(
        platform: MusicPlatform,
        reason: StreamFailureReason?,
        switchingQuality: Boolean = false,
    ): String {
        val prefix = if (switchingQuality) "无法解析当前音质：" else "无法播放："
        return when (reason) {
            StreamFailureReason.SourceRequired -> {
                prefix + "请先导入并启用第三方 JS 音源"
            }

            StreamFailureReason.Unavailable, null -> {
                prefix + platform.label + "无法通过第三方 JS 音源获取可用地址，请检查音源脚本或稍后重试"
            }
        }
    }
}
