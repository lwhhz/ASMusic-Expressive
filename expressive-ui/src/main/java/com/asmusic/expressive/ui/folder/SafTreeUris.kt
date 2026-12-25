package com.asmusic.expressive.ui.folder

/**
 * SAF 文档 URI 的纯字符串判定（不依赖 Android `Uri`），用于校验持久授权文件树与文档的归属。
 *
 * 只接受 `content://<authority>/tree/<treeId>/document/<documentId>` 形式且 treeId 与授权树一致
 * 的文档 URI；普通 `/document/...` 或其它 tree、其它 authority 的 URI 一律拒绝。
 */
object SafTreeUris {
    private data class Parsed(
        val authority: String,
        val segments: List<String>,
    )

    /** 返回树 URI 中的 treeId；不是 `content://authority/tree/...` 形式时返回 null。 */
    fun treeDocumentId(treeUri: String): String? {
        val parsed = parse(treeUri) ?: return null
        val segments = parsed.segments
        if (segments.size < 2 || segments[0] != "tree") return null
        return segments[1].takeIf { it.isNotBlank() }
    }

    fun isTreeUri(uri: String): Boolean = treeDocumentId(uri) != null

    fun isDocumentUri(uri: String): Boolean {
        val parsed = parse(uri) ?: return false
        val segments = parsed.segments
        return segments.size >= 4 &&
            segments[0] == "tree" &&
            segments[2] == "document" &&
            segments[3].isNotBlank()
    }

    /** [documentUri] 是否属于 [treeUri] 指向的同一棵授权树。 */
    fun isDocumentUnderTree(
        treeUri: String,
        documentUri: String,
    ): Boolean {
        val tree = parse(treeUri) ?: return false
        val document = parse(documentUri) ?: return false
        if (tree.authority != document.authority) return false
        val treeSegments = tree.segments
        if (treeSegments.size < 2 || treeSegments[0] != "tree") return false
        val treeId = treeSegments[1]
        val documentSegments = document.segments
        return documentSegments.size >= 4 &&
            documentSegments[0] == "tree" &&
            documentSegments[1] == treeId &&
            documentSegments[2] == "document" &&
            documentSegments[3].isNotBlank()
    }

    private fun parse(uri: String): Parsed? {
        val trimmed = uri.trim()
        if (!trimmed.startsWith("content://")) return null
        val rest = trimmed.removePrefix("content://")
        val withoutQuery = rest.substringBefore('?').substringBefore('#')
        val authority = withoutQuery.substringBefore('/', missingDelimiterValue = "")
        if (authority.isBlank()) return null
        val path = withoutQuery.substringAfter('/', missingDelimiterValue = "")
        val segments = path.split('/').filter { it.isNotBlank() }
        return Parsed(authority, segments)
    }
}
