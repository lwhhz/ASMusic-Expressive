package com.asmusic.expressive.ui.folder

/** 文件夹歌单重扫的合并结果与统计。 */
data class FolderRescanMerge(
    /** 合并后的完整歌曲 key 顺序：保留的旧项原位置不变，新扫描到的追加末尾。 */
    val orderedKeys: List<String>,
    /** 旧歌单中仍存在的文件夹音频 key（按原顺序）。 */
    val keptKeys: List<String>,
    /** 本次扫描新发现的音频 key（按扫描顺序）。 */
    val addedKeys: List<String>,
    /** 旧歌单中已消失的文件夹音频 key（按原顺序）。 */
    val removedKeys: List<String>,
)

/**
 * 重扫合并规则：保留仍在文件与用户顺序、新文件追加末尾、消失文件移除。
 *
 * 只管理 [isManaged] 判定为文件夹来源的条目；用户手动加入歌单的其他歌曲（如在线歌曲或其他目录的
 * 本地歌曲）保持原位置不动。
 */
object FolderRescanMergePlanner {
    fun merge(
        existingKeys: List<String>,
        scannedKeys: List<String>,
        isManaged: (String) -> Boolean,
    ): FolderRescanMerge {
        val scannedSet = scannedKeys.toSet()
        val existingSet = existingKeys.toSet()
        val keptAll = existingKeys.filter { it in scannedSet || !isManaged(it) }.distinct()
        val added = scannedKeys.filterNot { it in existingSet }.distinct()
        val kept = existingKeys.filter { it in scannedSet }.distinct()
        val removed = existingKeys.filter { isManaged(it) && it !in scannedSet }.distinct()
        return FolderRescanMerge(
            orderedKeys = keptAll + added,
            keptKeys = kept,
            addedKeys = added,
            removedKeys = removed,
        )
    }
}
