package com.kyant.backdrop.catalog.lyrics

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** 判断当前是否有可用网络；离线时引擎直接回退持久歌词库，不再空等网络预算。 */
internal object LyricConnectivity {
    fun isOnline(context: Context): Boolean =
        runCatching {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (manager == null) {
                true
            } else {
                val network = manager.activeNetwork ?: return@runCatching false
                val caps = manager.getNetworkCapabilities(network) ?: return@runCatching false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
        }.getOrDefault(true)
}
