package com.kyant.backdrop.catalog

import android.content.Context
import android.util.Log
import java.io.BufferedInputStream
import java.io.File
import java.util.zip.ZipInputStream

/**
 * QQ 音乐 / 酷狗音乐 的内置 Node 服务资源包。
 *
 * 设计（D1=B：内置 Node 本地服务）：
 *  - 上游实现（MIT）以 zip 形式随 APK 分发：[ASSET_ZIP]，首次启动解压到
 *    `filesDir/music-api/<VERSION>/`，之后复用（解压完写 `.ready` 标记）。
 *  - 只解压一次：体积约 21 MB / 2400 个文件，设备上耗时 1–3 s，因此仅在版本变化时发生。
 *  - 防 Zip Slip：任何越出目标目录的条目直接跳过。
 *  - 我们自己的宿主胶水 [HOST_ASSET] 在解压后复制进 `qq/`，这样上游代码里
 *    `require('koa')` 之类能按 Node 的解析规则找到自己的 node_modules。
 *
 * 版本升级流程：换掉 assets/music-api.zip + 把 [VERSION] 加一即可（旧目录不删也安全）。
 */
internal object MusicApiBundle {
    private const val TAG = "MusicApiBundle"

    /** 资源包版本；改动 music-api.zip 或宿主胶水时必须同步加一（旧目录已有 .ready 不会覆盖）。 */
    const val VERSION = "6"

    private const val ASSET_ZIP = "music-api.zip"
    private const val HOST_ASSET = "music-api-host/asmusic-host.js"
    private const val QQ_HOST_PATH = "qq/asmusic-host.js"

    /** 解压后的根目录；失败返回 null（调用方应让上游能力降级，不影响播放）。 */
    fun root(context: Context): File? {
        return runCatching {
            val base = File(context.filesDir, "music-api/" + VERSION)
            // 诊断标记：证明这段代码在当前安装包上真的执行过（真机排障用）。
            runCatching { File(context.filesDir, "music-api/last_root.txt").writeText(VERSION) }
            val marker = File(base, ".ready")
            val host = File(base, QQ_HOST_PATH)
            if (marker.exists() && host.exists()) return@runCatching base

            // 版本目录不完整（首次或上次解压中断）：清空重来，避免半包。
            if (base.exists()) base.deleteRecursively()
            if (!base.mkdirs() && !base.isDirectory) return@runCatching null

            val started = System.currentTimeMillis()
            var files = 0
            context.assets.open(ASSET_ZIP).use { raw ->
                ZipInputStream(BufferedInputStream(raw)).use { zip ->
                    val basePath = base.canonicalPath + File.separator
                    var entry = zip.nextEntry
                    while (entry != null) {
                        // 有些打包工具（例如 Windows 的 Compress-Archive）会把条目里的路径分隔符写成
                        // 反斜杠，Android 上会被当成普通文件名字符，导致目录建不出来、上游模块 require 失败。
                        val name = entry.name?.replace('\\', '/')
                        if (name.isNullOrBlank() || name.contains("..") || name.startsWith("/") ||
                            name.startsWith("\\")
                        ) {
                            zip.closeEntry()
                            entry = zip.nextEntry
                            continue
                        }
                        val target = File(base, name)
                        val targetPath = target.canonicalPath
                        if (!targetPath.startsWith(basePath)) {
                            zip.closeEntry()
                            entry = zip.nextEntry
                            continue
                        }
                        if (entry.isDirectory) {
                            target.mkdirs()
                        } else {
                            target.parentFile?.mkdirs()
                            target.outputStream().use { zip.copyTo(it, 64 * 1024) }
                            files++
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            }
            // 宿主胶水：放在 qq/ 下，让上游的相对 require 正常解析。
            host.parentFile?.mkdirs()
            context.assets.open(HOST_ASSET).use { input ->
                host.outputStream().use { input.copyTo(it, 16 * 1024) }
            }
            marker.writeText(VERSION)
            Log.i(
                TAG,
                "extracted music-api v" + VERSION + " files=" + files +
                    " ms=" + (System.currentTimeMillis() - started),
            )
            base
        }.onFailure { Log.e(TAG, "extract failed", it) }.getOrNull()
    }
}
