package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.AudioQuality
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform

/**
 * QQ / 酷狗的原生取流音质策略（纯逻辑，无网络依赖）。
 *
 * 用户只维护一套网易云音质设置（Wi-Fi / 移动网络 + 手动覆盖），这里把它映射为
 * 平台档位请求顺序，只允许向下回退、绝不越级升档：
 *  - 标准 / 较高：128（实际上报 standard）
 *  - 极高：320 → 128（实际上报 exhigh）
 *  - 无损 / Hi-Res / 高清环绕声 / 沉浸环绕声 / 超清母带：flac → 320 → 128
 *    （平台最高只有 flac，实际上报 lossless）。
 */
internal object PlatformQualityPolicy {
    fun ladder(targetLevel: String): List<String> =
        when (AudioQuality.from(targetLevel).rank) {
            1, 2 -> listOf("128")
            3 -> listOf("320", "128")
            else -> listOf("flac", "320", "128")
        }

    /** 把平台档位映射回 App 内部使用的网易云档位等级名。 */
    fun effectiveLevel(platformQuality: String): String =
        when (platformQuality.trim().lowercase()) {
            "flac", "sq" -> "lossless"
            "320", "hq" -> "exhigh"
            else -> "standard"
        }

    fun supports(platform: MusicPlatform): Boolean = platform == MusicPlatform.QQMusic || platform == MusicPlatform.Kugou
}
