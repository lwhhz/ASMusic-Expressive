package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.AppConfig.DeviceProfile

/**
 * 只读一次、只生成一次的设备身份（nuid / wnmcid / deviceId）。
 *
 * 首次并发读取很常见：搜索、播放、登录会同时起多个 IO 协程，而它们都要拿
 * `config.deviceProfile`。如果不加锁，每个线程都会各自生成一套身份并互相覆盖，
 * 结果是“同一台设备每次请求报不同 id”，服务端会话/风控都会漂移。
 *
 * 因此读取与生成整体放进同一把锁：后到的线程直接命中刚写下的值。锁放在伴生对象里，
 * 即使同一进程里出现多个实例（或它们共享同一个 [SettingsPrefs]）也只会生成一份。
 */
internal class DeviceProfileStore(
    private val prefs: SettingsPrefs,
) {
    fun current(): DeviceProfile = synchronized(LOCK) { loadOrCreate() }

    private fun loadOrCreate(): DeviceProfile {
        prefs.getString(KEY, null)?.let { stored ->
            val parts = stored.split(",")
            if (parts.size == 4) {
                return DeviceProfile(
                    nuid = parts[0],
                    wnmcid = parts[1],
                    deviceId = parts[2],
                    createdAt = parts[3].toLongOrNull() ?: System.currentTimeMillis(),
                )
            }
        }
        val hex = "0123456789abcdef"

        fun rand(n: Int) = buildString { repeat(n) { append(hex.random()) } }
        val profile =
            DeviceProfile(
                nuid = rand(32),
                wnmcid = buildString { repeat(6) { append(('a'..'z').random()) } },
                deviceId = rand(16),
                createdAt = System.currentTimeMillis(),
            )
        prefs
            .edit()
            .putString(KEY, "${profile.nuid},${profile.wnmcid},${profile.deviceId},${profile.createdAt}")
            .apply()
        return profile
    }

    companion object {
        const val KEY = "device_profile"
        private val LOCK = Any()
    }
}
