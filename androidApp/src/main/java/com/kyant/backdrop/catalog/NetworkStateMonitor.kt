package com.kyant.backdrop.catalog

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build

/**
 * 网络状态查询与「回到非计费网络」回调。
 *
 * 从 [MusicBridgeImpl] 的 isWifi / isUnmeteredNetwork / registerPrefetchNetworkCallback /
 * unregisterPrefetchNetworkCallback 抽出。判定规则在 [NetworkPolicy] 里，这里只负责和
 * ConnectivityManager 打交道：
 * - 查询失败时 WiFi 判定默认 true（按 WiFi 默认音质），非计费判定默认 false（不预取）；
 * - 回调只在网络被标记为 NOT_METERED 时触发 [onUnmeteredNetwork]，重复注册会被忽略，
 *   注销后可再次注册。
 */
internal class NetworkStateMonitor(
    private val context: Context,
    private val onUnmeteredNetwork: () -> Unit,
) {
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun isWifi(): Boolean =
        runCatching {
            val cm = connectivityManager() ?: return@runCatching true
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching true
            NetworkPolicy.isWifi(
                hasWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                hasEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
            )
        }.getOrDefault(true)

    /** Background prefetch only runs on unmetered networks (Wi-Fi / Ethernet / unmetered VPN). */
    fun isUnmeteredNetwork(): Boolean =
        runCatching {
            val cm = connectivityManager() ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
            NetworkPolicy.isUnmetered(
                hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                notMetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            )
        }.getOrDefault(false)

    fun registerPrefetchCallback() {
        if (callback != null) return
        val cm = connectivityManager() ?: return
        val listener =
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities,
                ) {
                    if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) return
                    onUnmeteredNetwork()
                }
            }
        runCatching {
            if (Build.VERSION.SDK_INT >= 24) {
                cm.registerDefaultNetworkCallback(listener)
            } else {
                @Suppress("DEPRECATION")
                cm.registerNetworkCallback(NetworkRequest.Builder().build(), listener)
            }
            callback = listener
        }
    }

    fun unregisterPrefetchCallback() {
        val listener = callback ?: return
        callback = null
        val cm = connectivityManager()
        runCatching { cm?.unregisterNetworkCallback(listener) }
    }

    private fun connectivityManager(): ConnectivityManager? = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
}
