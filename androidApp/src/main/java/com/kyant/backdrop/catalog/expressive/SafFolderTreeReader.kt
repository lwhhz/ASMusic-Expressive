package com.kyant.backdrop.catalog.expressive

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.asmusic.expressive.ui.folder.FolderDocument
import com.asmusic.expressive.ui.folder.FolderTreeReader

/**
 * 通过 SAF 读取文档树：根目录使用 treeUri 的 treeId，子目录使用
 * [DocumentsContract.buildChildDocumentsUriUsingTree] 查询直接子项。
 */
internal class SafFolderTreeReader(
    context: Context,
) : FolderTreeReader {
    private val resolver = context.applicationContext.contentResolver

    override suspend fun listChildren(
        treeUri: String,
        directoryDocumentId: String?,
    ): List<FolderDocument> {
        val tree = Uri.parse(treeUri)
        val parentId = directoryDocumentId?.takeIf { it.isNotBlank() } ?: DocumentsContract.getTreeDocumentId(tree)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val projection =
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
        val documents = ArrayList<FolderDocument>()
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (cursor.moveToNext()) {
                if (idIndex < 0) continue
                val documentId = cursor.getString(idIndex)?.trim()?.takeIf { it.isNotBlank() } ?: continue
                val mimeType = if (mimeIndex >= 0 && !cursor.isNull(mimeIndex)) cursor.getString(mimeIndex) else null
                val rawName = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) cursor.getString(nameIndex) else null
                val sizeBytes =
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        cursor.getLong(sizeIndex).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                val lastModified =
                    if (modifiedIndex >= 0 && !cursor.isNull(modifiedIndex)) {
                        cursor.getLong(modifiedIndex).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                documents +=
                    FolderDocument(
                        documentId = documentId,
                        documentUri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId).toString(),
                        displayName = rawName.orEmpty().trim(),
                        mimeType = mimeType,
                        sizeBytes = sizeBytes,
                        lastModified = lastModified,
                        isDirectory = mimeType == DocumentsContract.Document.MIME_TYPE_DIR,
                    )
            }
        }
        return documents
    }
}
