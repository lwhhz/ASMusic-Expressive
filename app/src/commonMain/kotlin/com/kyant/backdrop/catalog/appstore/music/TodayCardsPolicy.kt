package com.kyant.backdrop.catalog.appstore.music

/**
 * 「今天」页卡片选择规则。
 *
 * 所有 PlaylistKind 都应可被勾选；这里只做去重和空选择兜底，
 * 不再隐式剔除 NewRelease（新歌速递），否则设置页看起来能选、实际永远存不进去。
 */
object TodayCardsPolicy {
    fun normalize(kinds: List<PlaylistKind>): List<PlaylistKind> = kinds.distinct().ifEmpty { Fixtures.defaultTodayKinds }
}
