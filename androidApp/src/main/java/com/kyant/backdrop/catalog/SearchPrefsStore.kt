package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicState

/**
 * 搜索相关偏好的持久化：搜索历史、参与聚合搜索的平台、头像来源。
 *
 * 从 [MusicBridgeImpl] 抽出的轻量偏好存储；读写通过回调注入，便于单测。
 * 所有写入都吞掉存储异常（设置写失败不应打断搜索/头像切换）。
 */
internal class SearchPrefsStore(
    private val readHistory: () -> List<String>,
    private val writeHistory: (List<String>) -> Unit,
    private val readPlatforms: () -> String?,
    private val writePlatforms: (String) -> Unit,
    private val writeAvatarSource: (String) -> Unit,
) {
    constructor(config: AppConfig) : this(
        readHistory = { config.searchHistory },
        writeHistory = { config.searchHistory = it },
        readPlatforms = { config.searchPlatforms },
        writePlatforms = { config.searchPlatforms = it },
        writeAvatarSource = { config.avatarSource = it },
    )

    /** 启动时恢复搜索历史与参与平台；坏数据忽略。 */
    fun restore(state: MusicState) {
        state.searchHistory = runCatching { readHistory() }.getOrElse { emptyList() }
        val raw = runCatching { readPlatforms() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            state.searchPlatformIds =
                raw
                    .split(",")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .toSet()
            state.searchPlatformsConfigured = true
        }
    }

    fun persistHistory(state: MusicState) {
        runCatching { writeHistory(state.searchHistory) }
    }

    fun persistPlatforms(state: MusicState) {
        runCatching { writePlatforms(state.searchPlatformIds.joinToString(",")) }
    }

    fun persistAvatarSource(encoded: String) {
        runCatching { writeAvatarSource(encoded) }
    }
}
