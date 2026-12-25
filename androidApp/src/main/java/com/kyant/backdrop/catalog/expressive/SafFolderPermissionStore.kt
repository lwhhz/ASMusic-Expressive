package com.kyant.backdrop.catalog.expressive

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import com.asmusic.expressive.ui.folder.SafTreeUris

/** 系统目录选择器的结果：取消、缺少持久授权、失败与成功分别建模，供导入流程给出对应恢复动作。 */
sealed interface FolderPickResult {
    data object Cancelled : FolderPickResult

    data object PermissionDenied : FolderPickResult

    data class Picked(
        val treeUri: String,
    ) : FolderPickResult

    data class Failed(
        val message: String,
    ) : FolderPickResult
}

/**
 * SAF 持久读取授权管理：只接受 `content://authority/tree/...` 文档树，并持久化只读权限；
 * 不申请 `MANAGE_EXTERNAL_STORAGE`，每次使用前都核对系统里仍存在对应的持久授权。
 */
internal class SafFolderPermissionStore(
    private val resolver: ContentResolver,
) {
    /** 取得并持久化 [uri] 的只读权限；返回系统确认的持久授权是否生效。 */
    fun takePersistableRead(uri: Uri): Boolean =
        runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            hasPersistedRead(uri.toString())
        }.getOrDefault(false)

    /** [treeUri] 是否仍是当前应用持有的、只读可用的持久化文档树授权。 */
    fun hasPersistedRead(treeUri: String): Boolean {
        if (!SafTreeUris.isTreeUri(treeUri)) return false
        return runCatching {
            val uri = Uri.parse(treeUri)
            resolver.persistedUriPermissions.any { permission -> permission.uri == uri && permission.isReadPermission }
        }.getOrDefault(false)
    }

    /** 释放指定文档树的持久授权；用于歌单删除或重新选择文件夹后的清理。 */
    fun release(treeUri: String) {
        if (!SafTreeUris.isTreeUri(treeUri)) return
        runCatching {
            resolver.releasePersistableUriPermission(
                Uri.parse(treeUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }
}
