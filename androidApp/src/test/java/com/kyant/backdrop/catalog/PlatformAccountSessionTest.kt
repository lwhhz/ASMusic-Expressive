package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.PlatformAccount
import com.kyant.backdrop.catalog.appstore.music.QrLoginStatus
import com.kyant.backdrop.catalog.appstore.music.QrState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QQ / 酷狗确认登录与登出：凭据写入 / 清理、账号写入与提示。
 */
class PlatformAccountSessionTest {
    private class Harness {
        var cookieTx: String? = "old-tx"
        var cookieKg: String? = "old-kg"
        var savedAccount: PlatformAccount? = null
        val loggedOutPlatforms = ArrayList<MusicPlatform>()
        val messages = ArrayList<String>()

        val session =
            PlatformAccountSession(
                saveCookieTx = { cookieTx = it },
                saveCookieKg = { cookieKg = it },
                upsertAccount = { savedAccount = it },
                logoutPlatform = { loggedOutPlatforms += it },
                notify = { messages += it },
                now = { 1_700_000_000_000L },
            )
    }

    private fun confirmed(
        credential: String,
        nickname: String? = null,
        avatarUrl: String? = null,
        userId: String = "",
    ) = QrLoginStatus(
        state = QrState.Confirmed,
        message = "登录成功",
        credential = credential,
        nickname = nickname,
        avatarUrl = avatarUrl,
        userId = userId,
    )

    @Test
    fun qqConfirmationSavesCookieAndAccount() {
        val h = Harness()

        h.session.onConfirmed(
            MusicPlatform.QQMusic,
            confirmed(
                credential = " uin=10001; qqmusic_key=KEY",
                nickname = "周杰伦",
                avatarUrl = "https://q.example/a.jpg",
                userId = "10001",
            ),
        )

        assertEquals(" uin=10001; qqmusic_key=KEY", h.cookieTx)
        assertEquals("old-kg", h.cookieKg)
        val account = h.savedAccount!!
        assertEquals(MusicPlatform.QQMusic, account.platform)
        assertTrue(account.loggedIn)
        assertEquals("10001", account.userId)
        assertEquals("周杰伦", account.nickname)
        assertEquals("https://q.example/a.jpg", account.avatarUrl)
        assertEquals(1_700_000_000_000L, account.lastLoginAt)
        assertEquals(listOf("QQ 音乐 登录成功"), h.messages)
        assertTrue(h.loggedOutPlatforms.isEmpty())
    }

    @Test
    fun kugouConfirmationSavesCookieWithFallbackNickname() {
        val h = Harness()

        h.session.onConfirmed(
            MusicPlatform.Kugou,
            confirmed(credential = "token=t1;userid=42", nickname = null, userId = "42"),
        )

        assertEquals("token=t1;userid=42", h.cookieKg)
        assertEquals("old-tx", h.cookieTx)
        val account = h.savedAccount!!
        assertEquals(MusicPlatform.Kugou, account.platform)
        assertEquals("酷狗音乐 用户", account.nickname)
        assertNull(account.avatarUrl)
        assertEquals("42", account.userId)
        assertEquals(listOf("酷狗音乐 登录成功"), h.messages)
    }

    @Test
    fun neteaseConfirmationOnlyUpsertsAccount() {
        val h = Harness()

        h.session.onConfirmed(
            MusicPlatform.Netease,
            confirmed(credential = "MUSIC_U=secret", nickname = "云村", userId = "30003"),
        )

        assertEquals("old-tx", h.cookieTx)
        assertEquals("old-kg", h.cookieKg)
        assertEquals(MusicPlatform.Netease, h.savedAccount!!.platform)
        assertTrue(h.savedAccount!!.loggedIn)
        assertEquals(listOf("网易云音乐 登录成功"), h.messages)
    }

    @Test
    fun logoutClearsPlatformCookieAndDelegatesPlatformLogout() {
        val h = Harness()

        h.session.onLogout(MusicPlatform.QQMusic)

        assertNull(h.cookieTx)
        assertEquals("old-kg", h.cookieKg)
        assertEquals(listOf(MusicPlatform.QQMusic), h.loggedOutPlatforms)
        assertEquals(listOf("已退出 QQ 音乐"), h.messages)
        assertNull(h.savedAccount)

        h.session.onLogout(MusicPlatform.Kugou)
        assertNull(h.cookieKg)
        assertEquals(listOf(MusicPlatform.QQMusic, MusicPlatform.Kugou), h.loggedOutPlatforms)
        assertEquals("已退出 酷狗音乐", h.messages.last())
    }

    @Test
    fun neteaseLogoutDoesNotTouchPlatformCookies() {
        val h = Harness()

        h.session.onLogout(MusicPlatform.Netease)

        assertEquals("old-tx", h.cookieTx)
        assertEquals("old-kg", h.cookieKg)
        assertEquals(listOf(MusicPlatform.Netease), h.loggedOutPlatforms)
        assertEquals(listOf("已退出 网易云音乐"), h.messages)
        assertFalse(h.messages.isEmpty())
    }
}
