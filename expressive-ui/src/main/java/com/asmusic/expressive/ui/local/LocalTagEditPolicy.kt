package com.asmusic.expressive.ui.local

import com.asmusic.expressive.ui.folder.SafTreeUris

/**
 * 本地歌曲外部标签编辑能力的纯判定：只有本地扫描、非软件内下载、且文件可写的歌曲才可编辑。
 *
 * - 在线歌曲（`isLocal == false` 或平台不是 local）永远不可编辑；
 * - 软件内下载（含历史本地化下载）由 [downloaded] 标记，即使扫描后表现为本地文件也不可编辑；
 * - MediaStore / `file://` 歌曲视为可写候选，写入授权由宿主在调起编辑器前申请；
 * - SAF 文档歌曲只有位于当前持久授权的文档树中（[safAccessible]）才可进入编辑；
 *   若该树只有读权限，宿主会在调起编辑器前引导重新授权补齐写权限。
 */
object LocalTagEditPolicy {
    private const val LOCAL_PLATFORM_ID = "local"

    fun canEdit(
        platformId: String,
        isLocal: Boolean,
        downloaded: Boolean,
        sourceId: String,
        safAccessible: Boolean = false,
    ): Boolean {
        if (!isLocal || platformId.trim().lowercase() != LOCAL_PLATFORM_ID || downloaded) return false
        val uri = sourceId.trim()
        if (uri.isEmpty()) return false
        return when {
            uri.startsWith("content://media/") -> true
            uri.startsWith("file://") -> true
            uri.startsWith("content://") -> SafTreeUris.isDocumentUri(uri) && safAccessible
            else -> false
        }
    }
}
