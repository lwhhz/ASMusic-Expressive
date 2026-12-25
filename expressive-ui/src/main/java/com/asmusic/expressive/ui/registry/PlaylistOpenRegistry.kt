package com.asmusic.expressive.ui.registry

import com.asmusic.expressive.ui.port.PlaylistUi

/**
 * 歌单卡片点击后的打开方式注册表：共享列表页不判断歌单类型或来源，
 * 由注册的匹配规则决定进入哪个详情页面；先注册的规则优先。
 */
class PlaylistOpenRegistry {
    private val rules = mutableListOf<Pair<(PlaylistUi) -> Boolean, (PlaylistUi) -> Unit>>()

    fun register(
        matches: (PlaylistUi) -> Boolean,
        open: (PlaylistUi) -> Unit,
    ): PlaylistOpenRegistry {
        rules += matches to open
        return this
    }

    /** 按注册顺序匹配并打开歌单；没有任何规则命中时返回 false。 */
    fun open(playlist: PlaylistUi): Boolean {
        val rule = rules.firstOrNull { (matches, _) -> matches(playlist) } ?: return false
        rule.second(playlist)
        return true
    }
}
