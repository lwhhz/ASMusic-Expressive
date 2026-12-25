package com.kyant.backdrop.catalog.expressive

import java.net.URLDecoder

/**
 * 从 SAF 树 URI 推导用于歌单名的显示名称（不依赖 Android 框架，便于纯逻辑测试）。
 *
 * 例如 `content://.../tree/primary%3AMusic%2FAlbums` → `Albums`，
 * `content://.../tree/primary%3A` → `内部存储`；无法识别时回退 `文件夹歌单`。
 */
internal object SafTreeDisplayName {
    private const val FALLBACK = "文件夹歌单"
    private const val PRIMARY_ROOT = "内部存储"

    fun fromTreeUri(treeUri: String): String {
        val raw =
            treeUri
                .substringAfter("/tree/", missingDelimiterValue = "")
                .substringBefore("/document/")
                .substringBefore('?')
                .substringBefore('#')
        if (raw.isBlank()) return FALLBACK
        val encoded = raw.replace("+", "%2B")
        val treeId = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(raw)
        val volume = treeId.substringBefore(':', missingDelimiterValue = "")
        val path = treeId.substringAfter(':', missingDelimiterValue = treeId).trim().trim('/')
        if (path.isBlank()) {
            return when {
                volume == "primary" -> PRIMARY_ROOT
                volume.isNotBlank() -> volume
                else -> FALLBACK
            }
        }
        return path.substringAfterLast('/').trim().ifBlank { FALLBACK }
    }
}
