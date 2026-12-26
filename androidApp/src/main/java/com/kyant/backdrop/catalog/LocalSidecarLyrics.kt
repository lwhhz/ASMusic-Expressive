package com.kyant.backdrop.catalog

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.asmusic.expressive.ui.folder.SafTreeUris
import java.io.File
import java.io.InputStream

/** 本地同目录同名 `.lrc` 歌词：内嵌歌词缺失时的第二优先级，仅用于有目录/文件访问权限的本地歌曲。 */
internal object LocalSidecarLyrics {
    const val MAX_LYRICS_BYTES: Int = 256 * 1024

    fun siblingLrcName(sourceFileName: String): String = sourceFileName.substringBeforeLast('.', sourceFileName).trim() + ".lrc"

    fun read(
        context: Context,
        sourceUri: String,
    ): String? =
        runCatching {
            val uri = Uri.parse(sourceUri)
            when {
                uri.scheme.equals("file", ignoreCase = true) -> readFileSidecar(uri)
                SafTreeUris.isDocumentUri(sourceUri) -> readSafSidecar(context, uri)
                else -> null
            }
        }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private fun readFileSidecar(uri: Uri): String? {
        val source = uri.path?.let(::File) ?: return null
        val sibling = File(source.parentFile, siblingLrcName(source.name))
        if (!sibling.isFile) return null
        return sibling.inputStream().use(::readLimited)
    }

    private fun readSafSidecar(
        context: Context,
        documentUri: Uri,
    ): String? {
        val documentId = DocumentsContract.getDocumentId(documentUri)
        val separator = documentId.lastIndexOf('/')
        val parentId =
            when {
                separator > 0 -> documentId.substring(0, separator)
                documentId.contains(':') -> documentId.substringBefore(':') + ":"
                else -> return null
            }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(documentUri, parentId)
        val wanted = siblingLrcName(documentId.substringAfterLast('/'))
        val resolver = context.contentResolver
        var matchId: String? = null
        resolver
            .query(
                childrenUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1) ?: continue
                    if (name.equals(wanted, ignoreCase = true)) {
                        matchId = cursor.getString(0)
                        break
                    }
                }
            }
        val childId = matchId ?: return null
        val childUri = DocumentsContract.buildDocumentUriUsingTree(documentUri, childId)
        return resolver.openInputStream(childUri)?.use(::readLimited)
    }

    private fun readLimited(input: InputStream): String? {
        val buffer = ByteArray(16 * 1024)
        val out = java.io.ByteArrayOutputStream()
        while (out.size() <= MAX_LYRICS_BYTES) {
            val read = input.read(buffer)
            if (read <= 0) break
            val allowed = (MAX_LYRICS_BYTES + 1 - out.size()).coerceAtMost(read)
            out.write(buffer, 0, allowed)
            if (out.size() > MAX_LYRICS_BYTES) return null
        }
        return out.toByteArray().toString(Charsets.UTF_8).removePrefix("\uFEFF")
    }
}
