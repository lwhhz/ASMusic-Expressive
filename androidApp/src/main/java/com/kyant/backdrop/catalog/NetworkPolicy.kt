package com.kyant.backdrop.catalog

/**
 * 网络状态判定与预取触发条件（纯逻辑，无平台依赖）。
 *
 * 从 [MusicBridgeImpl.isWifi] / [MusicBridgeImpl.isUnmeteredNetwork] 与预取网络回调里抽出：
 * - WiFi 判定：WiFi 或有线以太网都算「WiFi 网络」；
 * - 非计费网络：需要同时具备互联网能力且被系统标记为 NOT_METERED（WiFi / 以太网 / 非计费 VPN）；
 * - 网络恢复为非计费网络时，只有「开启预取 + 正在播放 + 有当前歌曲」才需要重新安排下一首预取。
 */
internal object NetworkPolicy {
    fun isWifi(
        hasWifi: Boolean,
        hasEthernet: Boolean,
    ): Boolean = hasWifi || hasEthernet

    fun isUnmetered(
        hasInternet: Boolean,
        notMetered: Boolean,
    ): Boolean = hasInternet && notMetered

    fun shouldReschedulePrefetch(
        prefetchNext: Boolean,
        playing: Boolean,
        hasCurrentSong: Boolean,
    ): Boolean = prefetchNext && playing && hasCurrentSong
}
