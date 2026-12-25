package com.asmusic.expressive.ui.folder

/** 文件树中的一项（目录或文件），与 Android SAF 解耦，便于纯 JVM 测试。 */
data class FolderDocument(
    val documentId: String,
    val documentUri: String,
    val displayName: String,
    val mimeType: String? = null,
    val sizeBytes: Long = 0L,
    val lastModified: Long = 0L,
    val isDirectory: Boolean = false,
)

/**
 * 文档树读取抽象：生产实现走 SAF `DocumentsContract`，测试注入假实现。
 * [directoryDocumentId] 为 null 表示树根目录。
 */
fun interface FolderTreeReader {
    /**
     * 列出 [treeUri] 下 [directoryDocumentId] 的直接子项。
     * 读取失败时抛出异常，由扫描器计入跳过数量并继续扫描其他目录。
     */
    suspend fun listChildren(
        treeUri: String,
        directoryDocumentId: String?,
    ): List<FolderDocument>
}
