package com.kyant.backdrop.catalog

import java.io.File

/**
 * 把已启用的 JS 音源同步成 Node 可直接加载的脚本文件（从 [MusicBridgeImpl.rewriteSources] 抽出）：
 * 文件名为脚本 id 清洗掉非 `[A-Za-z0-9_-]` 字符后加 `.js`；内容未变化时不重写，避免无谓写盘。
 */
internal class SourceScriptWriter(
    private val directory: File,
) {
    fun rewrite(scripts: List<AppConfig.ScriptRecord>) {
        directory.mkdirs()
        scripts.filter { it.enabled }.forEach { script ->
            val safe = script.id.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val file = File(directory, "$safe.js")
            if (!file.exists() || file.readText() != script.content) {
                file.writeText(script.content)
            }
        }
    }
}
