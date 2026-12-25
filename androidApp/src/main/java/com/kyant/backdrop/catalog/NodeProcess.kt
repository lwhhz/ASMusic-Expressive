package com.kyant.backdrop.catalog

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.SecureRandom

/**
 * Child Node process; owned by NodeRuntime.
 *
 * P0-1 起只承载内置可信的 QQ / 酷狗上游与 `/health`；用户音源脚本改由
 * QuickJS 隔离运行时执行，不再进入该进程。
 */
internal object NodeProcess {
    private const val PORT = 32123
    private const val ASSET = "node_source_server.js"
    private const val TOKEN_ENV = "ASMUSIC_TOKEN"
    private const val TAG = "NODEJS-MOBILE"
    private const val MAX_LOG_LINE_BYTES = 2048
    private const val MAX_LOG_LINE_CHARS = 1024
    private const val MAX_LOG_LINES_PER_SECOND = 30

    @Volatile private var process: Process? = null

    /** 本次子进程专用的本地 HTTP 鉴权 token；进程停止后清空。 */
    @Volatile var authToken: String? = null
        private set

    /** 当前子进程用的 bundles 根目录；用于发现"升级后还跑着旧包"。 */
    @Volatile var currentRoot: String? = null
        private set

    fun start(
        context: Context,
        root: File?,
    ) {
        synchronized(this) {
            if (process?.isAliveCompat() == true) return
            runCatching {
                val nativeDir = File(context.applicationInfo.nativeLibraryDir)
                val executable = File(nativeDir, "libnode_exec.so").apply { setExecutable(true) }
                if (!executable.exists()) return
                val script = File(context.filesDir, ASSET)
                val asset = context.assets.open(ASSET).use { it.readBytes() }
                if (!script.exists() || !script.readBytes().contentEquals(asset)) {
                    script.writeBytes(asset)
                }
                val sources = File(context.filesDir, "node_sources").apply { mkdirs() }
                // QQ / 酷狗 的上游实现（MIT）由 MusicApiBundle 解压后作为第 4 个参数传入；
                // 解压失败或缺失时为 null，Node 侧会把两个平台标成 missing，播放不受影响。
                val musicApiRoot = root
                val token =
                    ByteArray(32)
                        .also { SecureRandom().nextBytes(it) }
                        .joinToString("") { "%02x".format(it) }
                val builder =
                    ProcessBuilder(
                        executable.absolutePath,
                        script.absolutePath,
                        PORT.toString(),
                        sources.absolutePath,
                        musicApiRoot?.absolutePath ?: "",
                    ).directory(context.filesDir)
                        .redirectErrorStream(true)
                builder.environment()["LD_LIBRARY_PATH"] = nativeDir.absolutePath
                builder.environment()[TOKEN_ENV] = token
                val child = builder.start()
                currentRoot = root?.absolutePath
                runCatching { File(context.filesDir, "music-api/last_node_root.txt").writeText(root?.absolutePath ?: "null") }
                process = child
                authToken = token
                Thread({
                    runCatching {
                        pumpOutput(child.inputStream)
                        child.waitFor()
                    }
                }, "node-log").apply { isDaemon = true }.start()
            }.onFailure { Log.e(TAG, "launch failed", it) }
        }
    }

    /**
     * Drains Node stdout continuously with bounded memory per line and a
     * per-second logcat quota; overflow is summarized instead of flooding
     * logcat or blocking the Node process on a full pipe.
     */
    private fun pumpOutput(stream: InputStream) {
        val limiter =
            NodeLogLimiter(
                maxLinesPerWindow = MAX_LOG_LINES_PER_SECOND,
                windowMs = 1000L,
                maxLineChars = MAX_LOG_LINE_CHARS,
            )
        val input = BufferedInputStream(stream, 8192)
        val buffer = ByteArray(4096)
        val line = ByteArrayOutputStream(MAX_LOG_LINE_BYTES + 32)
        var truncated = false
        var hasContent = false

        fun emitLine() {
            val text = line.toByteArray().toString(Charsets.UTF_8)
            val sanitized = SecretRedactor.redact(text)
            val raw = if (truncated) sanitized.take(MAX_LOG_LINE_CHARS) + "…[truncated]" else sanitized
            limiter.accept(raw, SystemClock.elapsedRealtime()).forEach { Log.i(TAG, it) }
            line.reset()
            truncated = false
            hasContent = false
        }
        while (true) {
            val read = input.read(buffer)
            if (read < 0) {
                if (hasContent || truncated || line.size() > 0) emitLine()
                break
            }
            for (i in 0 until read) {
                val b = buffer[i].toInt() and 0xff
                if (b == '\n'.code) {
                    emitLine()
                } else if (b != '\r'.code) {
                    hasContent = true
                    if (line.size() < MAX_LOG_LINE_BYTES) line.write(b) else truncated = true
                }
            }
        }
    }

    fun isRunning(): Boolean = process?.isAliveCompat() == true

    fun stop() {
        val child = process
        process = null
        authToken = null
        currentRoot = null
        if (child != null) {
            runCatching { child.destroy() }
            runCatching {
                if (!child.waitForCompat(300L)) child.destroyForciblyCompat()
            }
        }
    }

    // Process.isAlive / waitFor(timeout) / destroyForcibly 都是 API 26 才有的方法，
    // minSdk 23 上改用 exitValue() 轮询与 destroy() 兜底。
    private fun Process.isAliveCompat(): Boolean =
        try {
            exitValue()
            false
        } catch (_: IllegalThreadStateException) {
            true
        }

    private fun Process.waitForCompat(timeoutMs: Long): Boolean {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (isAliveCompat()) {
            if (SystemClock.uptimeMillis() >= deadline) return false
            Thread.sleep(10L)
        }
        return true
    }

    private fun Process.destroyForciblyCompat() {
        if (Build.VERSION.SDK_INT >= 26) destroyForcibly() else destroy()
    }
}
