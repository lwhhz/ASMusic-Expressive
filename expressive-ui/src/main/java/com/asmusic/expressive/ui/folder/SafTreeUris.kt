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

    /** 是否是标准树 URI `content://authority/tree/<treeId>`；带 `/document/...` 的文档 URI 不算树 URI。 */
    fun isTreeUri(uri: String): Boolean {
        val parsed = parse(uri) ?: return false
        val segments = parsed.segments
        return segments.size == 2 && segments[0] == "tree" && segments[1].isNotBlank()
    }

    fun isDocumentUri(uri: String): Boolean {
        val parsed = parse(uri) ?: return false
        val segments = parsed.segments
        return segments.size >= 4 &&
            segments[0] == "tree" &&
            segments[2] == "document" &&
            segments[3].isNotBlank()
    }

    /** 从文档 URI 还原它所属授权树的树 URI；不是 `content://authority/tree/<treeId>/document/<docId>` 时返回 null。 */
    fun treeUriOfDocument(documentUri: String): String? {
        val parsed = parse(documentUri) ?: return null
        val segments = parsed.segments
        if (segments.size < 4 || segments[0] != "tree" || segments[2] != "document" || segments[3].isBlank()) {
            return null
        }
        return "content://${parsed.authority}/tree/${segments[1]}"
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

    /**
     * [documentUri] 是否属于 [treeUris] 中任意一棵当前持久授权的文档树。
     *
     * [treeUris] 里的条目必须是 tree URI（普通文档 URI、`file://` 或空串都会被忽略），
     * 用来把“可播放的 SAF 文档”限定在当前仍然持有读授权的树内。
     */
    fun isDocumentUnderAnyTree(
        documentUri: String,
        treeUris: Collection<String>,
    ): Boolean =
        isDocumentUri(documentUri) &&
            treeUris.any { treeUri -> isTreeUri(treeUri) && isDocumentUnderTree(treeUri, documentUri) }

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
