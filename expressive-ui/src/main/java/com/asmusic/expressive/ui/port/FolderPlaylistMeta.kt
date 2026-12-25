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

    /** 读取文件树 URI；不是文件夹来源或未保存时返回 null。 */
    fun treeUriOf(metadata: Map<String, String>): String? = metadata[KEY_TREE_URI]?.takeIf { it.isNotBlank() }

    /** 最近一次扫描是否因授权失效而失败；用于展示重新授权入口。 */
    fun isPermissionRevoked(metadata: Map<String, String>): Boolean = metadata[KEY_LAST_SCAN_STATUS] == STATUS_PERMISSION_REVOKED
}
