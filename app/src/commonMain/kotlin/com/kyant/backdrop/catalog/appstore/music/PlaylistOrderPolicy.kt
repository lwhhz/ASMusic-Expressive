package com.kyant.backdrop.catalog.appstore.music

/**
 * 合并歌单的重排顺序：只重排客户端已加载的歌曲，云端存在但未加载（下架 / 无权限）的曲目
 * 保留在原槽位，避免一次拖动把不可见歌曲从歌单里抹掉。
 */
object PlaylistOrderPolicy {
    fun mergeOrder(
        cloudTrackIds: List<Long>,
        orderedLoadedIds: List<Long>,
    ): List<Long> {
        if (cloudTrackIds.isEmpty() || orderedLoadedIds.isEmpty()) return cloudTrackIds
        val available = cloudTrackIds.groupingBy { it }.eachCount().toMutableMap()
        val desired = ArrayList<Long>(orderedLoadedIds.size)
        orderedLoadedIds.forEach { id ->
            val left = available[id] ?: 0
            if (left > 0) {
                desired += id
                available[id] = left - 1
            }
        }
        if (desired.isEmpty()) return cloudTrackIds
        val queue = ArrayDeque(desired)
        val desiredCounts = desired.groupingBy { it }.eachCount()
        val seen = HashMap<Long, Int>()
        return cloudTrackIds.map { id ->
            val used = seen[id] ?: 0
            val wanted = desiredCounts[id] ?: 0
            if (used < wanted) {
                seen[id] = used + 1
                queue.removeFirstOrNull() ?: id
            } else {
                id
            }
        }
    }

    /** 把已按展示顺序排列的歌曲映射为用户真正拥有 / 订阅的合集键（用于校验）。 */
    fun hasSameMultiset(
        cloudTrackIds: List<Long>,
        orderedLoadedIds: List<Long>,
    ): Boolean {
        val cloudSet = cloudTrackIds.toSet()
        val loadedSet = orderedLoadedIds.toSet()
        return loadedSet.isNotEmpty() && loadedSet.all { it in cloudSet }
    }
}