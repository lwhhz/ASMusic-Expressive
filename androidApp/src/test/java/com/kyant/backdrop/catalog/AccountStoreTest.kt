package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.PlatformAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 平台账号（登录态展示信息）持久化与重启恢复。
 */
class AccountStoreTest {
    @Test
    fun saveAndRestoreRoundTripsAccountsAndSearchFlags() {
        var raw = ""
        val store = AccountStore({ raw }, { raw = it })
        val state = MusicState()
        state.accounts =
            listOf(
                PlatformAccount(
                    platform = MusicPlatform.QQMusic,
                    loggedIn = true,
                    userId = "10001",
                    nickname = "周杰伦",
                    avatarUrl = "https://q.example/a.jpg",
                    lastLoginAt = 111L,
                    participateInSearch = false,
                ),
                PlatformAccount(
                    platform = MusicPlatform.Kugou,
                    loggedIn = true,
                    userId = "20002",
                    nickname = "酷狗用户",
                    lastLoginAt = 222L,
                ),
                PlatformAccount(
                    platform = MusicPlatform.Netease,
                    loggedIn = true,
                    userId = "30003",
                    nickname = "云村",
                    avatarUrl = "https://n.example/a.jpg",
                    lastLoginAt = 333L,
                ),
            )

        store.save(state)
        assertTrue(raw.contains("\"p\":\"tx\""))
        assertFalse(raw.contains("token="))

        val restored = MusicState()
        store.restore(restored)

        assertEquals(3, restored.accounts.size)
        val qq = restored.accountOf(MusicPlatform.QQMusic)!!
        assertEquals("10001", qq.userId)
        assertEquals("周杰伦", qq.nickname)
        assertEquals("https://q.example/a.jpg", qq.avatarUrl)
        assertEquals(111L, qq.lastLoginAt)
        assertFalse(qq.participateInSearch)
        assertTrue(qq.loggedIn)

        val kugou = restored.accountOf(MusicPlatform.Kugou)!!
        assertEquals("20002", kugou.userId)
        assertNull(kugou.avatarUrl)
        assertEquals(222L, kugou.lastLoginAt)
        assertTrue(kugou.participateInSearch)

        // 旧单账号字段由账号集合投影：优先网易云
        assertTrue(restored.loggedIn)
        assertEquals("云村", restored.nickname)
        assertEquals("https://n.example/a.jpg", restored.avatarUrl)
        assertEquals(
            listOf(MusicPlatform.QQMusic, MusicPlatform.Kugou, MusicPlatform.Netease),
            restored.loggedInPlatforms,
        )
    }

    @Test
    fun restoreFallsBackToFirstLoggedInPlatformForLegacyFields() {
        var raw = ""
        val store = AccountStore({ raw }, { raw = it })
        val state = MusicState()
        state.accounts =
            listOf(
                PlatformAccount(MusicPlatform.Kugou, loggedIn = false, nickname = "已登出"),
                PlatformAccount(
                    MusicPlatform.QQMusic,
                    loggedIn = true,
                    userId = "1",
                    nickname = "QQ 用户",
                    avatarUrl = "https://q.example/1.jpg",
                ),
            )
        store.save(state)

        val restored = MusicState()
        store.restore(restored)

        assertTrue(restored.loggedIn)
        assertEquals("QQ 用户", restored.nickname)
        assertEquals("https://q.example/1.jpg", restored.avatarUrl)
    }

    @Test
    fun restoreIgnoresCorruptJsonAndUnknownPlatforms() {
        val corrupt = MusicState()
        AccountStore({ "{not-json" }, {}).restore(corrupt)
        assertTrue(corrupt.accounts.isEmpty())

        val empty = MusicState()
        AccountStore({ "[]" }, {}).restore(empty)
        assertTrue(empty.accounts.isEmpty())
        assertFalse(empty.loggedIn)

        val mixed =
            MusicState()
        AccountStore(
            {
                """[{"p":"unknown","in":true,"u":"x","n":"坏平台"},{"p":"kg","in":true,"u":"9","n":"酷狗","a":"","t":5}]"""
            },
            {},
        ).restore(mixed)
        assertEquals(1, mixed.accounts.size)
        val kg = mixed.accounts.single()
        assertEquals(MusicPlatform.Kugou, kg.platform)
        assertEquals("9", kg.userId)
        assertEquals("酷狗", kg.nickname)
        assertNull(kg.avatarUrl)
        assertEquals(5L, kg.lastLoginAt)
        assertTrue(kg.participateInSearch)
        assertTrue(mixed.loggedIn)
    }

    @Test
    fun restoreKeepsExistingAccountsWhenReadThrows() {
        val state = MusicState()
        val existing = PlatformAccount(MusicPlatform.Netease, loggedIn = true, nickname = "已有")
        state.accounts = listOf(existing)
        AccountStore({ error("prefs unavailable") }, {}).restore(state)
        assertEquals(listOf(existing), state.accounts)
    }
}
