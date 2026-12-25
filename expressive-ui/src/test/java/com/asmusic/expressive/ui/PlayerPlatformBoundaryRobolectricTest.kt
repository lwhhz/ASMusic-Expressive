package com.asmusic.expressive.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.asmusic.expressive.ui.port.ArtistUi
import com.asmusic.expressive.ui.port.CatalogPort
import com.asmusic.expressive.ui.port.DetailUi
import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.MusicPorts
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.SearchUiResult
import com.asmusic.expressive.ui.port.TrackSourceUi
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.port.fakePorts
import com.asmusic.expressive.ui.registry.BadgeSpec
import com.asmusic.expressive.ui.registry.BadgeTone
import com.asmusic.expressive.ui.registry.ExpressiveRegistries
import com.asmusic.expressive.ui.registry.PlayerActionSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-560dpi")
class PlayerPlatformBoundaryRobolectricTest {
    @get:Rule
    val rule = createComposeRule()

    private fun waitForText(text: String) {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForDescription(description: String) {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun qqTrack(): TrackUi {
        val base = FakeMusicState().tracks.first()
        return base.copy(
            key = "tx:qqMid",
            title = "QQ 夜航",
            artist = "QQ 歌手",
            album = "QQ 专辑",
            platformId = "tx",
            platformLabel = "QQ 音乐",
            sourceLabel = "QQ 音乐",
            sources = listOf(TrackSourceUi("tx", "QQ 音乐")),
            albumSourceId = "albumMid",
            artistSourceId = "singerMid",
            platformExtra = "qqSongId",
            albumId = 0L,
            artistId = 0L,
        )
    }

    private fun openPlayer(
        seed: FakeMusicState,
        ports: MusicPorts,
        track: TrackUi,
        registries: ExpressiveRegistries? = null,
    ) {
        seed.session.value = seed.session.value.copy(current = track, queue = listOf(track), isPlaying = false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ExpressiveApp(ports = ports, systemMotionReduced = true, registries = registries)
        }
        waitForText(track.title)
        rule.onAllNodesWithText(track.title).onLast().performSemanticsAction(SemanticsActions.OnClick)
        waitForText("正在播放")
    }

    private fun customCatalogPorts(
        seed: FakeMusicState,
        seen: MutableList<String>,
    ): MusicPorts {
        val base = fakePorts(seed)
        return base.copy(
            catalog =
                object : CatalogPort by base.catalog {
                    override suspend fun albumDetail(album: PlaylistUi): DetailUi {
                        seen += "album:${album.platformId}:${album.sourceId}"
                        return DetailUi(
                            title = album.title,
                            subtitle = "专辑路由",
                            description = "路由 ${album.platformId}:${album.sourceId}",
                            tracks = seed.tracks.take(1),
                        )
                    }

                    override suspend fun artistDetail(artist: ArtistUi): DetailUi {
                        seen += "artist:${artist.platformId}:${artist.sourceId}"
                        return DetailUi(
                            title = artist.name,
                            subtitle = "歌手路由",
                            description = "路由 ${artist.platformId}:${artist.sourceId}",
                            tracks = seed.tracks.take(1),
                        )
                    }
                },
        )
    }

    @Test
    fun qqPlayerShowsSourceTagAndHidesCommentsEntry() {
        val seed = FakeMusicState()
        val track = qqTrack()
        openPlayer(seed, fakePorts(seed), track)

        rule.onNodeWithContentDescription("非网易云歌曲，来源：QQ 音乐").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithContentDescription("查看评论").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithContentDescription("查看完整歌词").assertIsDisplayed()
        rule.onNodeWithContentDescription("下载歌曲").assertIsDisplayed()
        rule.onNodeWithContentDescription("分享歌词海报").assertIsDisplayed()
    }

    @Test
    fun neteasePlayerStillOpensCommentsAndShowsNoPlatformTag() {
        val seed = FakeMusicState()
        val track =
            FakeMusicState().tracks.first().copy(
                key = "wy:1",
                title = "网易云夜航",
                platformId = "wy",
                platformLabel = "网易云音乐",
                sourceLabel = "",
                sources = emptyList(),
            )
        openPlayer(seed, fakePorts(seed), track)

        assertTrue(
            rule.onAllNodesWithContentDescription("非网易云歌曲，来源：网易云音乐").fetchSemanticsNodes().isEmpty(),
        )
        rule.onNodeWithContentDescription("查看评论").performSemanticsAction(SemanticsActions.OnClick)
        waitForDescription("关闭评论")
    }

    @Test
    fun qqPlayerOpensAlbumAndArtistWithStringSourceIds() {
        val seed = FakeMusicState()
        val seen = mutableListOf<String>()
        openPlayer(seed, customCatalogPorts(seed, seen), qqTrack())

        rule.onNodeWithContentDescription("查看专辑：QQ 专辑").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("路由 tx:albumMid")
        assertEquals(listOf("album:tx:albumMid"), seen)
    }

    @Test
    fun qqPlayerOpensArtistWithStringSourceId() {
        val seed = FakeMusicState()
        val seen = mutableListOf<String>()
        openPlayer(seed, customCatalogPorts(seed, seen), qqTrack())

        rule.onNodeWithContentDescription("查看歌手：QQ 歌手").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("路由 tx:singerMid")
        assertEquals(listOf("artist:tx:singerMid"), seen)
    }

    @Test
    fun searchShowsCoverDotForQqSongAndSourceBadgeForQqAlbum() {
        val seed = FakeMusicState()
        val qq = qqTrack()
        val album =
            PlaylistUi(
                id = 1L,
                title = "QQ 专辑",
                subtitle = "QQ 歌手",
                kind = PlaylistKindUi.Album,
                stableKey = "album:tx:albumMid",
                platformId = "tx",
                platformLabel = "QQ 音乐",
                sourceLabels = listOf("QQ 音乐"),
            )
        val artist =
            ArtistUi(
                id = 0L,
                name = "QQ 歌手",
                subtitle = "QQ 音乐",
                platformLabel = "QQ 音乐",
                stableKey = "artist:tx:singerMid",
                platformId = "tx",
                sourceId = "singerMid",
            )
        val base = fakePorts(seed)
        val ports =
            base.copy(
                catalog =
                    object : CatalogPort by base.catalog {
                        override suspend fun search(query: String): SearchUiResult =
                            SearchUiResult(songs = listOf(qq), albums = listOf(album), artists = listOf(artist))
                    },
            )
        rule.mainClock.autoAdvance = false
        rule.setContent { ExpressiveApp(ports = ports, systemMotionReduced = true) }
        waitForText("每日精选")
        rule.onAllNodesWithContentDescription("搜索").onFirst().performClick()
        rule.waitUntil(timeoutMillis = 8_000) {
            rule.mainClock.advanceTimeBy(64)
            rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNode(hasSetTextAction()).performTextInput("QQ")
        waitForText("QQ 夜航")
        // 歌曲来源用封面左下角纯色圆点（读屏名称为平台名），不新增文字 tag。
        rule.onNodeWithContentDescription("QQ 音乐").assertIsDisplayed()
        // 专辑卡标题区走数据驱动来源 badge。
        rule.onNodeWithContentDescription("来源：QQ 音乐").assertIsDisplayed()
        rule.onAllNodesWithText("QQ 歌手").onFirst().assertIsDisplayed()
        // 进入专辑详情后 DetailHero 继续展示来源 badge。
        rule.onNodeWithText("QQ 专辑").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("专辑简介会显示在这里。")
        rule.onNodeWithContentDescription("来源：QQ 音乐").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-560dpi", fontScale = 2.0f)
    fun sourceTagStaysVisibleOnNarrowLargeFontPlayer() {
        val seed = FakeMusicState()
        openPlayer(seed, fakePorts(seed), qqTrack())

        rule.onNodeWithContentDescription("非网易云歌曲，来源：QQ 音乐").assertIsDisplayed()
        rule.onNodeWithText("QQ 专辑").assertIsDisplayed()
        rule.onNodeWithContentDescription("收起播放页").assertIsDisplayed()
    }

    @Test
    fun fakeBadgeAndPlayerActionRenderAndClickWithoutModifyingSharedComponents() {
        val seed = FakeMusicState()
        val ports = fakePorts(seed)
        val controller = AppController(ports, CoroutineScope(Dispatchers.Unconfined))
        var clicked = false
        val registries =
            buildExpressiveRegistries(controller).apply {
                badges.register {
                    listOf(
                        BadgeSpec(
                            id = "fake-badge",
                            text = "实验标签",
                            tone = BadgeTone.Neutral,
                            priority = 99,
                        ),
                    )
                }
                playerActions.register {
                    listOf(
                        PlayerActionSpec(
                            id = "fake-action",
                            icon = Icons.Rounded.Favorite,
                            label = "假播放动作",
                            priority = 99,
                            onClick = { clicked = true },
                        ),
                    )
                }
            }
        openPlayer(seed, ports, qqTrack(), registries)

        rule.onNodeWithContentDescription("实验标签").assertIsDisplayed()
        rule.onNodeWithContentDescription("假播放动作").performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(clicked)
    }

    @Test
    fun invalidPlatformIdsLeaveCreditChipsNonClickable() {
        val seed = FakeMusicState()
        val track = qqTrack().copy(albumSourceId = "", artistSourceId = "")
        openPlayer(seed, fakePorts(seed), track)

        rule.onNodeWithText("QQ 专辑").assertIsDisplayed()
        rule.onNodeWithText("QQ 歌手").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithContentDescription("查看专辑：QQ 专辑").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithContentDescription("查看歌手：QQ 歌手").fetchSemanticsNodes().isEmpty())
    }
}
