package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.PlayStats

/**
 * 「统计」页数据聚合：本机播放日志与网易云账号周榜的合并规则。
 *
 * 从 [MusicBridgeImpl.stats] 抽出：
 * - 没有远端榜单（未登录或拉取为空）时只用本机数据，提示随登录状态变化；
 * - 本机有播放记录时保留本机次数/时长，榜单替换为远端，歌手榜远端为空则保留本机；
 * - 本机没有任何播放记录时直接展示远端周榜，并标注来源。
 */
internal class StatsRepository(
    private val localStats: suspend () -> PlayStats,
    private val remoteStats: suspend () -> PlayStats?,
    private val loggedIn: () -> Boolean,
) {
    suspend fun stats(): PlayStats {
        val local = localStats()
        val remote = remoteStats()
        if (remote == null || remote.topSongs.isEmpty()) {
            return local.copy(
                note =
                    if (!loggedIn()) {
                        "本机统计 · 登录网易云后可同步账号榜单"
                    } else {
                        "本机统计 · 仅统计在本应用内的播放"
                    },
            )
        }
        return if (local.totalPlays > 0) {
            local.copy(
                topSongs = remote.topSongs,
                topArtists = remote.topArtists.ifEmpty { local.topArtists },
                note = "播放次数与时长来自本机 · 榜单来自网易云周榜",
                local = true,
            )
        } else {
            remote.copy(
                note = "数据来自网易云账号周榜 · 播放时长在播放后开始统计",
                local = false,
            )
        }
    }
}
