package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicLoadError
import com.kyant.backdrop.catalog.appstore.music.MusicLoadErrorKind

/**
 * Turns HTTP / Netease response codes into user-facing failure kinds.
 * Kept pure so the mapping can be covered without hitting the network.
 */
internal object NeteaseErrorClassifier {
    fun network(): MusicLoadError = MusicLoadError(MusicLoadErrorKind.Network, "网络不可用，请检查网络后重试")

    fun classify(
        httpCode: Int?,
        bodyCode: Int?,
        bodyMessage: String = "",
    ): MusicLoadError? {
        if (httpCode != null) {
            if (httpCode == 401 || httpCode == 403) {
                return MusicLoadError(MusicLoadErrorKind.LoginRequired, "登录已失效，请重新登录网易云")
            }
            if (httpCode == 429 || httpCode == 503) {
                return MusicLoadError(MusicLoadErrorKind.RiskControl, "平台请求过于频繁或触发风控，请稍后重试")
            }
            if (httpCode !in 200..299) {
                return MusicLoadError(MusicLoadErrorKind.Unknown, "服务异常（$httpCode），请稍后重试")
            }
        }
        return when (bodyCode) {
            null, 0, 200 -> {
                null
            }

            301 -> {
                MusicLoadError(MusicLoadErrorKind.LoginRequired, "登录已失效，请重新登录网易云")
            }

            -460, -462, 405, 429 -> {
                MusicLoadError(
                    MusicLoadErrorKind.RiskControl,
                    "平台触发风控，请稍后重试",
                )
            }

            else -> {
                MusicLoadError(
                    MusicLoadErrorKind.Unknown,
                    bodyMessage.takeIf { it.isNotBlank() } ?: "请求失败（$bodyCode），请稍后重试",
                )
            }
        }
    }
}
