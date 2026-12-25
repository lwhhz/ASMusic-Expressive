package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.PlatformAccount
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QQ 登录态恢复：本地 cookie → /asmusic/restore → /asmusic/user 资料回填账号。
 */
class QqProfileSyncerTest {
    private fun qqAccount(
        loggedIn: Boolean = true,
        userId: String = "",
        nickname: String? = "QQ 音乐用户",
        avatarUrl: String? = null,
    ) = PlatformAccount(
        platform = MusicPlatform.QQMusic,
        loggedIn = loggedIn,
        userId = userId,
        nickname = nickname,
        avatarUrl = avatarUrl,
    )

    @Test
    fun syncPushesCookieBeforeFetchingProfileAndUpdatesAccount() =
        runBlocking {
            val steps = ArrayList<String>()
            var saved: PlatformAccount? = null
            val syncer =
                QqProfileSyncer(
                    readCookie = { " uin=10001; qqmusic_key=KEY" },
                    pushCookie = { cookie ->
                        steps += "push:$cookie"
                    },
                    fetchUser = {
                        steps += "fetch"
                        JSONObject("""{"uin":"10001","nickname":"真昵称","avatar":"https://q.example/a.jpg"}""")
                    },
                    currentAccount = { qqAccount() },
                    saveAccount = { saved = it },
                )

            syncer.sync()

            assertEquals(
                listOf("push: uin=10001; qqmusic_key=KEY", "fetch"),
                steps,
            )
            val account = saved!!
            assertEquals("真昵称", account.nickname)
            assertEquals("https://q.example/a.jpg", account.avatarUrl)
            assertEquals("10001", account.userId)
            assertTrue(account.loggedIn)
        }

    @Test
    fun syncWithoutLocalCookieDoesNothing() =
        runBlocking {
            var pushed = 0
            var fetched = 0
            var saved = 0
            val syncer =
                QqProfileSyncer(
                    readCookie = { null },
                    pushCookie = { pushed++ },
                    fetchUser = {
                        fetched++
                        null
                    },
                    currentAccount = { qqAccount() },
                    saveAccount = { saved++ },
                )

            syncer.sync()

            assertEquals(0, pushed)
            assertEquals(0, fetched)
            assertEquals(0, saved)
        }

    @Test
    fun syncSkipsSavingWhenProfileFetchFailsOrAccountMissingOrLoggedOut() =
        runBlocking {
            var saved = 0

            fun syncer(account: PlatformAccount?) =
                QqProfileSyncer(
                    readCookie = { " uin=1; qqmusic_key=K" },
                    pushCookie = {},
                    fetchUser = { null },
                    currentAccount = { account },
                    saveAccount = { saved++ },
                )

            syncer(qqAccount()).sync()
            syncer(null).sync()
            assertEquals(0, saved)

            // 拉得到资料但账号未登录时也不写回
            val loggedOut =
                QqProfileSyncer(
                    readCookie = { " uin=1; qqmusic_key=K" },
                    pushCookie = {},
                    fetchUser = { JSONObject("""{"nickname":"真昵称","uin":"1"}""") },
                    currentAccount = { qqAccount(loggedIn = false) },
                    saveAccount = { saved++ },
                )
            loggedOut.sync()
            assertEquals(0, saved)

            val noAccount =
                QqProfileSyncer(
                    readCookie = { " uin=1; qqmusic_key=K" },
                    pushCookie = {},
                    fetchUser = { JSONObject("""{"nickname":"真昵称","uin":"1"}""") },
                    currentAccount = { null },
                    saveAccount = { saved++ },
                )
            noAccount.sync()
            assertEquals(0, saved)
        }

    @Test
    fun syncKeepsExistingFieldsWhenUpstreamBlanksThem() =
        runBlocking {
            var saved: PlatformAccount? = null
            val current =
                qqAccount(
                    userId = "42",
                    nickname = "旧昵称",
                    avatarUrl = "https://q.example/old.jpg",
                )
            val syncer =
                QqProfileSyncer(
                    readCookie = { " uin=42; qqmusic_key=K" },
                    pushCookie = {},
                    fetchUser = { JSONObject("""{"uin":"","nickname":"","avatar":""}""") },
                    currentAccount = { current },
                    saveAccount = { saved = it },
                )

            syncer.sync()

            assertNull(saved)
            assertEquals("旧昵称", current.nickname)
            assertEquals("https://q.example/old.jpg", current.avatarUrl)
            assertEquals("42", current.userId)
        }

    @Test
    fun syncFillsUserIdFromProfileWhenAccountHasNone() =
        runBlocking {
            var saved: PlatformAccount? = null
            val current = qqAccount(userId = "", nickname = "QQ 音乐用户")
            val syncer =
                QqProfileSyncer(
                    readCookie = { " uin=7788; qqmusic_key=K" },
                    pushCookie = {},
                    fetchUser = { JSONObject("""{"uin":"7788"}""") },
                    currentAccount = { current },
                    saveAccount = { saved = it },
                )

            syncer.sync()

            assertEquals("7788", saved!!.userId)
            assertEquals("QQ 音乐用户", saved!!.nickname)
            assertNull(saved!!.avatarUrl)
        }
}
