package com.asmusic.expressive.ui.registry

/** 歌单来源能力标识：动作贡献者按能力显隐，不判断歌单来源枚举。 */
object PlaylistCapabilityIds {
    /** 来源可重新扫描并合并当前歌曲列表。 */
    const val RESCAN: String = "rescan"

    /** 来源可重新选择目录 / 恢复授权。 */
    const val REAUTHORIZE: String = "reauthorize"

    /** 来源支持联网适配歌曲信息。 */
    const val ADAPT_METADATA: String = "adaptMetadata"
}
