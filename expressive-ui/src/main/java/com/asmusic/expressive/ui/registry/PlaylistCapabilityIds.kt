package com.asmusic.expressive.ui.registry

/** 歌单来源能力标识：动作贡献者按能力显隐，不判断歌单来源枚举。 */
object PlaylistCapabilityIds {
    /** 来源可重新扫描并合并当前歌曲列表。 */
    const val RESCAN: String = "rescan"

    /** 来源可重新选择目录 / 恢复授权。 */
    const val REAUTHORIZE: String = "reauthorize"

    /** 来源支持联网适配歌曲信息。 */
    const val ADAPT_METADATA: String = "adaptMetadata"

    /** 导入歌单保留了未匹配曲目，可经详情页动作重新匹配。 */
    const val REMATCH_UNMATCHED: String = "rematchUnmatched"

    /** 本人创建的在线歌单：支持增删歌曲、重排并同步云端。 */
    const val EDIT_TRACKS: String = "editTracks"

    /** 非本人创建的在线歌单：支持收藏 / 取消收藏并同步云端。 */
    const val SUBSCRIBE: String = "subscribe"
}
