package com.kyant.backdrop.catalog

import android.content.Context

internal data class NodeScriptResult(
    val id: String,
    val url: String?,
    val error: String?,
    val latencyMs: Long,
)

/**
 * 用户音源解析入口（保留旧类名以兼容 [MusicBridgeImpl]）。
 *
 * 用户脚本已不再进入 Node `vm`：从 P0-1 起统一交由 [QuickJsSourceResolver] 的
 * QuickJS 独立运行时执行；Node 子进程只继续承载内置 QQ / 酷狗可信上游。
 */
internal object NodeSourceResolver {
    @Suppress("UNUSED_PARAMETER")
    suspend fun resolve(
        context: Context,
        sources: List<Pair<String, String>>,
        songJson: String,
        quality: String,
    ): List<NodeScriptResult>? =
        QuickJsSourceResolver.resolve(
            sources = sources,
            songJson = songJson,
            quality = quality,
        )
}
