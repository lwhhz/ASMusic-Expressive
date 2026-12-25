package com.kyant.backdrop.catalog

import android.util.Log
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import org.json.JSONObject

/**
 * Node 音源服务的就绪探测：确保内置 Node 在跑，再轮询 `/health` 等目标平台上游就绪。
 *
 * 从 [MusicBridgeImpl.ensureMusicApiReady] 抽出。`NodeRuntime.ensure` 会顺带解压
 * music-api.zip，而 QQ / 酷狗两个上游 HTTP 服务是异步启动的，所以需要按固定间隔轮询，
 * 直到对应字段变成 `ready`；`down` / `missing` 说明服务起不来，立即失败不再空等。
 * 网易云与本地不依赖 Node 上游，拿到一次健康响应即视为就绪。
 *
 * 环境探测、健康请求、QQ 资料同步、酷狗设备注册（dfid）与等待都通过构造参数注入，便于单测覆盖各状态分支。
 */
internal class NodeReadinessChecker(
    private val ensureNode: () -> Boolean,
    private val nodeLastError: () -> String?,
    private val fetchHealth: suspend () -> JSONObject?,
    private val syncQqProfile: suspend () -> Unit,
    private val prepareKugou: suspend () -> Unit = {},
    private val delay: suspend (Long) -> Unit,
    private val maxAttempts: Int = 40,
    private val pollIntervalMs: Long = 500L,
) {
    suspend fun awaitReady(platform: MusicPlatform): Boolean {
        if (!ensureNode()) {
            Log.w(TAG, "node runtime unavailable: " + nodeLastError())
            return false
        }
        repeat(maxAttempts) {
            val health = fetchHealth()
            val state =
                when (platform) {
                    MusicPlatform.QQMusic -> health?.optString("tx")
                    MusicPlatform.Kugou -> health?.optString("kg")
                    MusicPlatform.Netease, MusicPlatform.Local -> "ready"
                }
            when (state) {
                "ready" -> {
                    // 首次就绪时补齐该平台上下文：QQ 恢复 cookie，酷狗注册/复用 dfid。
                    // 失败都不阻塞就绪（搜索本身可降级），由平台请求按自身错误提示。
                    when (platform) {
                        MusicPlatform.QQMusic -> runCatching { syncQqProfile() }
                        MusicPlatform.Kugou -> runCatching { prepareKugou() }
                        MusicPlatform.Netease, MusicPlatform.Local -> Unit
                    }
                    return true
                }

                "down", "missing" -> {
                    return false
                }
            }
            delay(pollIntervalMs)
        }
        return false
    }

    private companion object {
        const val TAG = "MusicBridgeImpl"
    }
}
