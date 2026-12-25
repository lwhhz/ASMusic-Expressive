package com.kyant.backdrop.catalog

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 网络判定与预取触发条件：WiFi / 以太网都算 WiFi 网络；非计费需要联网且 NOT_METERED；
 * 网络变化后只有「开启预取 + 正在播放 + 有当前歌曲」三者同时满足才重新安排预取。
 */
class NetworkPolicyTest {
    @Test
    fun wifiOrEthernetCountsAsWifiNetwork() {
        assertTrue(NetworkPolicy.isWifi(hasWifi = true, hasEthernet = false))
        assertTrue(NetworkPolicy.isWifi(hasWifi = false, hasEthernet = true))
        assertTrue(NetworkPolicy.isWifi(hasWifi = true, hasEthernet = true))
        assertFalse(NetworkPolicy.isWifi(hasWifi = false, hasEthernet = false))
    }

    @Test
    fun unmeteredRequiresInternetAndNotMetered() {
        assertTrue(NetworkPolicy.isUnmetered(hasInternet = true, notMetered = true))
        assertFalse(NetworkPolicy.isUnmetered(hasInternet = true, notMetered = false))
        assertFalse(NetworkPolicy.isUnmetered(hasInternet = false, notMetered = true))
        assertFalse(NetworkPolicy.isUnmetered(hasInternet = false, notMetered = false))
    }

    @Test
    fun reschedulesOnlyWhenPrefetchEnabledPlayingAndHasCurrentSong() {
        assertTrue(NetworkPolicy.shouldReschedulePrefetch(prefetchNext = true, playing = true, hasCurrentSong = true))
        assertFalse(NetworkPolicy.shouldReschedulePrefetch(prefetchNext = false, playing = true, hasCurrentSong = true))
        assertFalse(NetworkPolicy.shouldReschedulePrefetch(prefetchNext = true, playing = false, hasCurrentSong = true))
        assertFalse(NetworkPolicy.shouldReschedulePrefetch(prefetchNext = true, playing = true, hasCurrentSong = false))
        assertFalse(NetworkPolicy.shouldReschedulePrefetch(prefetchNext = false, playing = false, hasCurrentSong = false))
    }
}
