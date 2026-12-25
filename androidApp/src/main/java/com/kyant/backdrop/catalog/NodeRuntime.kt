package com.kyant.backdrop.catalog

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.kyant.backdrop.catalog.appstore.music.NodeLifecyclePolicy
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Starts the child Node resolver on demand and releases it after an idle period. */
internal object NodeRuntime {
    private const val PORT = 32123
    private const val TOKEN_HEADER = "X-ASMusic-Token"
    private const val TAG = "NodeRuntime"

    @Volatile var lastError: String? = null
        private set

    private val scheduler =
        Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "node-idle").apply { isDaemon = true }
        }
    private var idleFuture: ScheduledFuture<*>? = null

    @Volatile private var lastUsedAt = 0L

    fun ensure(context: Context): Boolean =
        synchronized(this) {
            // 先确保 bundles 解压到当前版本目录（升级后会解压到新目录），
            // 再比对正在跑的进程是否用的同一个目录——否则会出现"升级了但还是旧包"。
            val root = runCatching { MusicApiBundle.root(context) }.getOrNull()
            val rootPath = root?.absolutePath
            if (healthy() && NodeProcess.currentRoot == rootPath) {
                touch()
                return true
            }
            runCatching { NodeProcess.stop() }
            runCatching { NodeProcess.start(context, root) }
                .onFailure { lastError = "start node: ${it.message}" }
            val deadline = System.currentTimeMillis() + 12_000L
            while (System.currentTimeMillis() < deadline) {
                if (healthy()) {
                    touch()
                    return true
                }
                try {
                    Thread.sleep(120)
                } catch (_: InterruptedException) {
                    return false
                }
            }
            false
        }

    fun restart(context: Context): Boolean =
        synchronized(this) {
            NodeProcess.stop()
            lastError = null
            ensure(context)
        }

    /**
     * Mark the local Node service as recently used and reschedule the idle release.
     * Called by every bridge request path and by every NodeHttp request.
     */
    fun touch() {
        synchronized(this) {
            if (!NodeProcess.isRunning()) return
            lastUsedAt = SystemClock.elapsedRealtime()
            idleFuture?.cancel(false)
            idleFuture =
                scheduler.schedule(
                    { stopIfIdle() },
                    NodeLifecyclePolicy.IDLE_TIMEOUT_MS,
                    TimeUnit.MILLISECONDS,
                )
        }
    }

    private fun stopIfIdle() =
        synchronized(this) {
            val now = SystemClock.elapsedRealtime()
            if (NodeProcess.isRunning() && NodeLifecyclePolicy.isIdle(now, lastUsedAt)) {
                NodeProcess.stop()
                lastError = null
                idleFuture = null
                Log.i(TAG, "stopped idle node service")
            }
        }

    /** 统一带 token 读取 /health；token 缺失或未授权时返回 null（fail closed）。 */
    fun healthJson(timeoutMs: Int = 300): JSONObject? {
        val token = NodeProcess.authToken ?: return null
        return runCatching {
            val connection = URL("http://127.0.0.1:$PORT/health").openConnection() as HttpURLConnection
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.requestMethod = "GET"
            connection.setRequestProperty(TOKEN_HEADER, token)
            try {
                if (connection.responseCode != 200) return@runCatching null
                val text = connection.inputStream.bufferedReader().use { it.readText() }
                JSONObject(text)
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    private fun healthy(): Boolean = healthJson()?.optBoolean("ok") == true
}
