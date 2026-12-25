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

    /** 当前应用持有的只读持久授权树 URI；每次实时读取系统状态，不做缓存。 */
    private fun persistedReadTrees(): List<String> =
        runCatching {
            resolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
        }.getOrDefault(emptyList())

    /**
     * [documentUri] 是否属于当前持久授权的文档树且此刻可打开读取。
     * 授权被撤销、SD 卡拔出或文件不存在时返回 false；调用方应在 IO 线程执行。
     */
    fun isDocumentReadable(documentUri: String): Boolean {
        if (!SafTreeUris.isDocumentUnderAnyTree(documentUri, persistedReadTrees())) return false
        return runCatching {
            resolver.openAssetFileDescriptor(Uri.parse(documentUri), "r")?.use { it.length != 0L } == true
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
