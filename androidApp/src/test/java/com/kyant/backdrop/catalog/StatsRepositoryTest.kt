package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.ArtistStat
import com.kyant.backdrop.catalog.appstore.music.PlayStats
import com.kyant.backdrop.catalog.appstore.music.SongStat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 统计页聚合规则：本机日志与网易云周榜的合并、登录状态提示、空远端回退。
 */
class StatsRepositoryTest {
    private fun local(
        plays: Int = 12,
        artists: List<ArtistStat> = listOf(ArtistStat("本机歌手", 3)),
    ) = PlayStats(
        totalPlays = plays,
        todayMinutes = 8,
        weekMinutes = 45,
        streakDays = 2,
        topSongs = listOf(SongStat("本机歌", "a", 5)),
        topArtists = artists,
        hourly = listOf(1, 2, 3),
        local = true,
    )

    private fun remote(artists: List<ArtistStat> = listOf(ArtistStat("周榜歌手", 9))) =
        PlayStats(
            totalPlays = 0,
            todayMinutes = 0,
            weekMinutes = 0,
            streakDays = 0,
            topSongs = listOf(SongStat("周榜歌", "b", 100)),
            topArtists = artists,
            hourly = emptyList(),
            local = false,
        )

    @Test
    fun remoteNullUsesLocalWithLoginHint() =
        runBlocking {
            val repo = StatsRepository({ local() }, { null }, { false })

            val result = repo.stats()

            assertEquals(12, result.totalPlays)
            assertEquals("本机统计 · 登录网易云后可同步账号榜单", result.note)
            assertEquals(listOf(SongStat("本机歌", "a", 5)), result.topSongs)
        }

    @Test
    fun remoteWithoutTopSongsTreatedAsUnavailable() =
        runBlocking {
            val emptyRemote = remote().copy(topSongs = emptyList())
            val repo = StatsRepository({ local() }, { emptyRemote }, { true })

            val result = repo.stats()

            assertEquals(12, result.totalPlays)
            assertEquals("本机统计 · 仅统计在本应用内的播放", result.note)
        }

    @Test
    fun localPlaysMergeRemoteSongsAndKeepLocalWhenRemoteArtistsEmpty() =
        runBlocking {
            val repo = StatsRepository({ local() }, { remote(artists = emptyList()) }, { true })

            val result = repo.stats()

            assertEquals(12, result.totalPlays)
            assertEquals(45, result.weekMinutes)
            assertEquals(listOf(SongStat("周榜歌", "b", 100)), result.topSongs)
            assertEquals(listOf(ArtistStat("本机歌手", 3)), result.topArtists)
            assertTrue(result.local)
            assertEquals("播放次数与时长来自本机 · 榜单来自网易云周榜", result.note)
        }

    @Test
    fun localPlaysPreferRemoteArtistsWhenPresent() =
        runBlocking {
            val repo = StatsRepository({ local() }, { remote() }, { true })

            val result = repo.stats()

            assertEquals(listOf(ArtistStat("周榜歌手", 9)), result.topArtists)
            assertTrue(result.local)
        }

    @Test
    fun zeroLocalPlaysShowsRemoteStats() =
        runBlocking {
            val zeroLocal = local(plays = 0)
            val repo = StatsRepository({ zeroLocal }, { remote() }, { true })

            val result = repo.stats()

            assertEquals(0, result.totalPlays)
            assertFalse(result.local)
            assertEquals(listOf(SongStat("周榜歌", "b", 100)), result.topSongs)
            assertEquals("数据来自网易云账号周榜 · 播放时长在播放后开始统计", result.note)
        }
}
