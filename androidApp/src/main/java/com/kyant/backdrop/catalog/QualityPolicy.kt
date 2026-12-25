package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.AudioQuality
import com.kyant.backdrop.catalog.appstore.music.SongQuality

/**
 * 播放音质选择策略（纯逻辑，无平台依赖）。
 *
 * - 默认音质按当前网络在 WiFi / 移动网络两档设置间切换；
 * - 手动覆盖（[targetLevel] 的 override）优先于网络默认；
 * - [choose] 选出实际可播放音质并返回是否需要提示「权限受限」：
 *   请求音质存在但不可播放（账号无权限）时为 true；请求档位不存在则为 false。
 */
internal object QualityPolicy {
    fun defaultLevel(
        onWifi: Boolean,
        wifiQuality: String,
        mobileQuality: String,
    ): String = if (onWifi) wifiQuality else mobileQuality

    fun targetLevel(
        override: String?,
        onWifi: Boolean,
        wifiQuality: String,
        mobileQuality: String,
    ): String = override ?: defaultLevel(onWifi, wifiQuality, mobileQuality)

    fun choose(
        qualities: List<SongQuality>,
        targetLevel: String,
    ): Pair<SongQuality?, Boolean> {
        if (qualities.isEmpty()) return null to false
        val targetRank = AudioQuality.from(targetLevel).rank
        val target = qualities.firstOrNull { it.level == targetLevel }
        if (target != null && target.playable) return target to false
        val fallback =
            qualities
                .filter { it.playable && it.rank <= targetRank }
                .maxByOrNull { it.rank }
                ?: qualities.filter { it.playable }.maxByOrNull { it.rank }
        return fallback to (target != null)
    }
}
