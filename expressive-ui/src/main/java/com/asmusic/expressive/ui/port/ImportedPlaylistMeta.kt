package com.asmusic.expressive.ui.port

/**
 * 链接导入本地歌单的元数据键。
 *
 * 这些键写入 [PlaylistUi.metadata]（宿主侧持久化到 `LocalPlaylist.metadata`），
 * 供详情页后续提供“重新匹配未匹配项”等来源能力使用；共享界面不直接解析平台。
 */
object ImportedPlaylistMeta {
    /** 原歌单链接或从分享文案中提取出的规范化链接。 */
    const val KEY_SOURCE_URL = "importSourceUrl"

    /** 来源平台标识（如 wy / spotify）与展示名。 */
    const val KEY_SOURCE_PLATFORM = "importSourcePlatform"
    const val KEY_SOURCE_PLATFORM_NAME = "importSourcePlatformName"
    const val KEY_SOURCE_PLAYLIST_ID = "importSourcePlaylistId"

    /** 原歌单标题；用户保存时改名也不会覆盖它。 */
    const val KEY_SOURCE_PLAYLIST_TITLE = "importSourcePlaylistTitle"

    /** 导入完成时间（毫秒时间戳）。 */
    const val KEY_IMPORTED_AT = "importedAt"

    /** 匹配统计：已写入、低信度跳过与未匹配（含重复去重）的曲目数量。 */
    const val KEY_MATCHED_COUNT = "importMatchedCount"
    const val KEY_LOW_CONFIDENCE_COUNT = "importLowConfidenceCount"
    const val KEY_UNMATCHED_COUNT = "importUnmatchedCount"

    /** 未写入歌曲的摘要（低信度跳过 / 未匹配 / 重复的原因）。 */
    const val KEY_UNMATCHED_SUMMARY = "importUnmatchedSummary"

    /** 歌单过长只读取首批曲目时为 "true"。 */
    const val KEY_TRUNCATED = "importTruncated"

    /**
     * 尚未写入歌单的源曲目（低信度跳过 / 未匹配 / 重复跳过），JSON 数组。
     * 保存该键时详情页可通过 `PlaylistCapabilityIds.REMATCH_UNMATCHED` 提供“重新匹配未匹配项”；
     * 重新匹配完成后清空或改写为剩余未匹配曲目。
     */
    const val KEY_PENDING_ENTRIES = "importPendingEntries"

    /** 最近一次重新匹配完成时间（毫秒时间戳）。 */
    const val KEY_LAST_REMATCH_AT = "importLastRematchAt"

    /** 是否仍有可重新匹配的未匹配曲目记录。 */
    fun hasPendingEntries(metadata: Map<String, String>): Boolean = !metadata[KEY_PENDING_ENTRIES].isNullOrBlank()
}
