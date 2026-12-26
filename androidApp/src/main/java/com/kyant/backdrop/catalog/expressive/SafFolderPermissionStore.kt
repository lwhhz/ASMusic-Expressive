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

    /**
     * 优先取得并持久化 [uri] 的读写权限（供 Lyrico 外部标签编辑写回原文件）；
     * 提供方只给读权限时回退为只读授权，只要读授权生效就视为选目录成功。
     */
    fun takePersistableAccess(uri: Uri): Boolean {
        val readWrite =
            runCatching {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
                hasPersistedRead(uri.toString())
            }.getOrDefault(false)
        return readWrite || takePersistableRead(uri)
    }

    /** 当前应用持有读写持久授权的文档树 URI；没有写授权的旧授权树不在此列。 */
    private fun persistedWritableTrees(): List<String> =
        runCatching {
            resolver.persistedUriPermissions
                .filter { it.isReadPermission && it.isWritePermission }
                .map { it.uri.toString() }
        }.getOrDefault(emptyList())

    /**
     * [documentUri] 是否属于当前持有持久读授权的文档树（即本地歌单可正常读取的 SAF 歌曲）。
     * 这类歌曲在能力上允许编辑；若尚未持有写权限，调起编辑器前由宿主引导重新授权补齐。
     */
    fun isDocumentAccessible(documentUri: String): Boolean {
        if (!SafTreeUris.isDocumentUri(documentUri)) return false
        return SafTreeUris.isDocumentUnderAnyTree(documentUri, persistedReadTrees())
    }

    /**
     * [documentUri] 是否属于当前持有持久「读 + 写」授权的文档树。
     * 只检查持久授权状态，不打开文件；实际写入仍由系统在外部编辑器打开时校验。
     */
    fun isDocumentWritable(documentUri: String): Boolean {
        if (!SafTreeUris.isDocumentUri(documentUri)) return false
        return SafTreeUris.isDocumentUnderAnyTree(documentUri, persistedWritableTrees())
    }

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
        val uri = Uri.parse(treeUri)
        val readWrite =
            runCatching {
                resolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
                true
            }.getOrDefault(false)
        if (!readWrite) {
            runCatching {
                resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}
