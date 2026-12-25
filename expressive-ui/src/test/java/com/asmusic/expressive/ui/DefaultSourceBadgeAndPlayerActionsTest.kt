package com.asmusic.expressive.ui

import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.port.fakePorts
import com.asmusic.expressive.ui.registry.BadgeSubject
import com.asmusic.expressive.ui.registry.BadgeTone
import com.asmusic.expressive.ui.registry.PlayerActionContext
import com.asmusic.expressive.ui.screens.toBadgeSubject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultSourceBadgeAndPlayerActionsTest {
    private val controller = AppController(fakePorts(), CoroutineScope(Dispatchers.Unconfined))
    private val registries = buildExpressiveRegistries(controller)

    @Test
    fun defaultSourceBadgeMergesLabelsAndSkipsNeteaseAndLocal() {
        val merged =
            registries.badges.badgesFor(
                BadgeSubject(
                    key = "tx:1",
                    platformId = "tx",
                    platformLabel = "QQ 音乐",
                    sourceLabels = listOf("QQ 音乐", "酷狗音乐", "QQ 音乐"),
                ),
            )
        val source = merged.single { it.id == "platform-source" }
        assertEquals("QQ 音乐 · 酷狗音乐", source.text)
        assertEquals(BadgeTone.Source, source.tone)
        assertEquals("来源：QQ 音乐、酷狗音乐", source.contentDescription)

        assertTrue(
            registries.badges
                .badgesFor(BadgeSubject(key = "wy:1", platformId = "wy", platformLabel = "网易云音乐"))
                .isEmpty(),
        )
        assertTrue(
            registries.badges
                .badgesFor(
                    BadgeSubject(
                        key = "track:1",
                        platformId = "tx",
                        platformLabel = "QQ 音乐",
                        sourceLabels = listOf("QQ 音乐"),
                        attributes = mapOf("subjectKind" to "track"),
                    ),
                ).single { it.id == "platform-source" }
                .contentDescription == "非网易云歌曲，来源：QQ 音乐",
        )

        val localPlaylist = PlaylistUi(id = 1, title = "本地收藏", kind = PlaylistKindUi.Local, stableKey = "local:1")
        assertEquals(listOf("local"), registries.badges.badgesFor(localPlaylist.toBadgeSubject()).map { it.id })
        val qqAlbum =
            PlaylistUi(
                id = 2,
                title = "专辑",
                kind = PlaylistKindUi.Album,
                stableKey = "album:tx:mid",
                platformId = "tx",
                platformLabel = "QQ 音乐",
                sourceLabels = listOf("QQ 音乐"),
            )
        assertEquals(
            "QQ 音乐",
            registries.badges
                .badgesFor(qqAlbum.toBadgeSubject())
                .single()
                .text,
        )
    }

    @Test
    fun defaultPlayerActionsHideCommentsForQqAndKugouOnly() {
        val netease = TrackUi(key = "wy:1", title = "歌", artist = "人", platformId = "wy", platformLabel = "网易云音乐")
        assertEquals(
            listOf("comments", "lyrics", "download", "share-lyrics-poster"),
            registries.playerActions.visibleActionsFor(PlayerActionContext(track = netease)).map { it.id },
        )

        val qq = netease.copy(key = "tx:1", platformId = "tx", platformLabel = "QQ 音乐", sourceLabel = "QQ 音乐")
        val qqActions = registries.playerActions.visibleActionsFor(PlayerActionContext(track = qq))
        assertEquals(listOf("lyrics", "download", "share-lyrics-poster"), qqActions.map { it.id })
        assertFalse(qqActions.any { it.contentDescription == "查看评论" })
        assertTrue(
            registries.playerActions.actionsFor(PlayerActionContext(track = qq)).any { it.id == "comments" && !it.isVisible },
        )

        val kugou = netease.copy(key = "kg:1", platformId = "kg", platformLabel = "酷狗音乐", sourceLabel = "酷狗音乐")
        assertEquals(
            listOf("lyrics", "download", "share-lyrics-poster"),
            registries.playerActions.visibleActionsFor(PlayerActionContext(track = kugou)).map { it.id },
        )

        val local = netease.copy(key = "local:1", platformId = "local", platformLabel = "本地", isLocal = true)
        assertTrue(registries.playerActions.visibleActionsFor(PlayerActionContext(track = local)).any { it.id == "comments" })
    }
}
