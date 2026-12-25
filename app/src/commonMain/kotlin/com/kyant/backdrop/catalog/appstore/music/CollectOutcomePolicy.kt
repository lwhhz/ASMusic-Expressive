package com.kyant.backdrop.catalog.appstore.music

/** 收藏 / 取消收藏操作结果的判定与文案，供 Bridge 与收藏抽屉共用。 */
object CollectOutcomePolicy {
    /** 写操作执行成功时，按本次是加入还是移除返回对应结果。 */
    fun forMutation(
        add: Boolean,
        ok: Boolean,
    ): CollectOutcome =
        when {
            !ok -> CollectOutcome.Failed
            add -> CollectOutcome.Added
            else -> CollectOutcome.Removed
        }

    /** 收藏抽屉里操作完成后的 toast 文案。 */
    fun message(
        outcome: CollectOutcome,
        playlistName: String,
    ): String =
        when (outcome) {
            CollectOutcome.Added -> "已加入「$playlistName」"
            CollectOutcome.Removed -> "已从「$playlistName」移除"
            CollectOutcome.AlreadyThere -> "「$playlistName」已是目标状态"
            CollectOutcome.Unsupported -> "该歌单暂不支持写入"
            CollectOutcome.Failed -> "操作失败，请稍后重试"
        }
}
