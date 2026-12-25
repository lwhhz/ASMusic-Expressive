package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Fixtures
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.Playlist
import com.kyant.backdrop.catalog.appstore.music.PlaylistKind
import com.kyant.backdrop.catalog.appstore.music.Song

/**
 * 「今天」页卡片拼装：每日推荐、私人 FM、红心歌曲、精选、随机个人歌单、新歌速递。
 *
 * 从 [MusicBridgeImpl.todayCards] 抽出。只负责根据 [MusicState.todayKinds] 与已拉取的
 * 歌单 / 新碟 / 每日推荐数据组装卡片，不直接访问网络或缓存：
 * - 未登录直接返回空列表（页面显示登录提示，不展示演示卡片）；
 * - 私人 FM 没有可用接口，轮换每日推荐列表模拟；
 * - 「随机个人歌单」在一次会话内保持稳定，避免每次刷新卡片都换歌单。
 */
internal class TodayCardsRepository(
    private val state: MusicState,
    private val fetchDaily: suspend () -> List<Song>,
    private val fetchPersonalPlaylists: suspend () -> List<Playlist>,
    private val fetchNewReleases: suspend () -> List<Playlist>,
) {
    /** Stable random pick for the “随机个人歌单” Today card (one per session). */
    private var randomCustomCard: Playlist? = null

    suspend fun todayCards(): List<Playlist> {
        val kinds = state.todayKinds
        // 未登录或接口全失败时返回空列表，由页面显示登录 / 错误提示；不再展示演示卡片。
        if (!state.loggedIn) return emptyList()

        val daily = fetchDaily()
        val mine = fetchPersonalPlaylists()
        val releases = fetchNewReleases()
        // The "我喜欢的音乐" playlist is a real list; parse kind by specialType.
        val liked = mine.firstOrNull { it.kind == PlaylistKind.Liked } ?: mine.firstOrNull()
        val customs = mine.filter { it.kind != PlaylistKind.Liked }
        val randomCustom =
            randomCustomCard?.takeIf { rc -> customs.any { it.id == rc.id } }
                ?: (customs.randomOrNull() ?: liked)?.also { randomCustomCard = it }
        val newSongs = releases.flatMap { it.songs }.distinctBy { it.id }

        fun pick(index: Int): Playlist? = customs.getOrNull(index) ?: customs.firstOrNull() ?: liked

        return kinds.mapNotNull { kind ->
            when (kind) {
                PlaylistKind.Daily -> {
                    if (daily.isEmpty()) {
                        null
                    } else {
                        Playlist(
                            id = Fixtures.DAILY_CARD_ID,
                            name = "每日推荐",
                            subtitle = "根据你的口味生成 · ${daily.size} 首",
                            coverUrl = daily.firstOrNull()?.coverUrl,
                            songCount = daily.size,
                            kind = kind,
                            songs = daily,
                        )
                    }
                }

                PlaylistKind.PrivateFm -> {
                    // No dedicated FM endpoint that survives risk control; rotate the
                    // daily list so the card still plays real, personal tracks.
                    val fm = if (daily.size > 1) daily.drop(1) + daily.take(1) else daily
                    if (fm.isEmpty()) {
                        null
                    } else {
                        Playlist(
                            id = Fixtures.FM_CARD_ID,
                            name = "私人 FM",
                            subtitle = "私人漫游 · ${fm.size} 首",
                            coverUrl = fm.firstOrNull()?.coverUrl,
                            songCount = fm.size,
                            kind = kind,
                            songs = fm,
                        )
                    }
                }

                PlaylistKind.Liked -> {
                    liked?.copy(
                        kind = PlaylistKind.Liked,
                        subtitle = "红心歌曲 · ${liked.songCount} 首",
                    )
                }

                PlaylistKind.Exclusive -> {
                    pick(1)?.copy(
                        kind = PlaylistKind.Exclusive,
                        subtitle = "共 ${pick(1)?.songCount ?: 0} 首",
                    )
                }

                PlaylistKind.Custom -> {
                    randomCustom?.let { rc ->
                        rc.copy(
                            kind = PlaylistKind.Custom,
                            name = "随机个人歌单",
                            subtitle = "随机自「${rc.name}」 · ${rc.songCount} 首",
                        )
                    }
                }

                PlaylistKind.NewRelease -> {
                    if (newSongs.isEmpty()) {
                        null
                    } else {
                        Playlist(
                            id = Fixtures.NEW_CARD_ID,
                            name = "新歌速递",
                            subtitle = "本周新上架 · ${newSongs.size} 首",
                            coverUrl = newSongs.firstOrNull()?.coverUrl,
                            songCount = newSongs.size,
                            kind = kind,
                            songs = newSongs,
                        )
                    }
                }
            }
        }
    }
}
