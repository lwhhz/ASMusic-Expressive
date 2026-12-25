package com.asmusic.expressive.ui.port

/**
 * 文件夹来源本地歌单的元数据键与状态值。
 *
 * 这些键写入 [PlaylistUi.metadata]（宿主侧持久化到 `LocalPlaylist.metadata`），
 * 共享界面只把 metadata 交给来源能力或注册表处理，不直接判断来源枚举。
 */
object FolderPlaylistMeta {
    /** 目录选择器授权并持久化的文件树 URI。 */
    const val KEY_TREE_URI = "folderTreeUri"

    /** 最近一次扫描完成时间（毫秒时间戳）。 */
    const val KEY_LAST_SCAN_AT = "folderLastScanAt"

    /** 最近一次扫描统计：发现的音频总数、新增数、移除数、跳过数。 */
    const val KEY_SCAN_TOTAL = "folderScanTotal"
    const val KEY_SCAN_ADDED = "folderScanAdded"
    const val KEY_SCAN_REMOVED = "folderScanRemoved"
    const val KEY_SCAN_SKIPPED = "folderScanSkipped"

    /** 最近一次扫描结果状态，取值为下面的 STATUS_* 常量。 */
    const val KEY_LAST_SCAN_STATUS = "folderLastScanStatus"

    const val STATUS_OK = "ok"
    const val STATUS_EMPTY = "empty"
    const val STATUS_PERMISSION_REVOKED = "permissionRevoked"
    const val STATUS_FAILED = "failed"

    /** 文件指纹辅助数据：JSON 对象，键为文档 URI，值为 lastModified 毫秒时间戳。 */
    const val KEY_TRACK_STAMPS = "folderTrackStamps"

    /** 联网适配状态与统计：状态取值为下面的 ADAPT_* 常量，total / matched 为受管文件夹歌曲计数。 */
    const val KEY_ADAPT_STATUS = "folderAdaptStatus"
    const val KEY_ADAPT_TOTAL = "folderAdaptTotal"
    const val KEY_ADAPT_MATCHED = "folderAdaptMatched"
    const val KEY_ADAPT_UPDATED_AT = "folderAdaptUpdatedAt"

    const val ADAPT_PENDING = "pending"
    const val ADAPT_RUNNING = "adapting"
    const val ADAPT_COMPLETED = "adapted"
    const val ADAPT_PARTIAL = "partial"
    const val ADAPT_UNMATCHED = "unmatched"
    const val ADAPT_FAILED = "failed"

    /** 读取文件树 URI；不是文件夹来源或未保存时返回 null。 */
    fun treeUriOf(metadata: Map<String, String>): String? = metadata[KEY_TREE_URI]?.takeIf { it.isNotBlank() }

    /** 最近一次扫描是否因授权失效而失败；用于展示重新授权入口。 */
    fun isPermissionRevoked(metadata: Map<String, String>): Boolean = metadata[KEY_LAST_SCAN_STATUS] == STATUS_PERMISSION_REVOKED

    /**
     * 联网适配状态文案：适配中 / 已适配 / 部分未匹配 / 未匹配 / 待适配 / 适配失败；
     * 没有受管歌曲（total <= 0）或没有适配元数据时返回 null。
     */
    fun adaptStatusLabel(metadata: Map<String, String>): String? {
        val status = metadata[KEY_ADAPT_STATUS] ?: return null
        val total = metadata[KEY_ADAPT_TOTAL]?.toIntOrNull() ?: 0
        if (total <= 0) return null
        val matched = metadata[KEY_ADAPT_MATCHED]?.toIntOrNull() ?: 0
        return when (status) {
            ADAPT_RUNNING -> "适配中"
            ADAPT_COMPLETED -> "已适配"
            ADAPT_PARTIAL -> if (matched > 0) "部分未匹配" else "未匹配"
            ADAPT_UNMATCHED -> "未匹配"
            ADAPT_PENDING -> "待适配"
            ADAPT_FAILED -> "适配失败"
            else -> null
        }
    }

    /** 在歌曲数量等描述后追加适配状态；无状态时返回原描述。 */
    fun withAdaptStatus(
        base: String,
        metadata: Map<String, String>,
    ): String {
        val label = adaptStatusLabel(metadata) ?: return base
        return "$base · $label"
    }
}
