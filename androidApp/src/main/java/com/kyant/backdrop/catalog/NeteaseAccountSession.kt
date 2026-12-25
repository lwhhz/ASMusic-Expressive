package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.PlatformAccount
import com.kyant.backdrop.catalog.appstore.music.UserProfile

/**
 * 网易云登录凭据生效与登出的收尾逻辑。
 *
 * 从 [MusicBridgeImpl.applyCookie] / [MusicBridgeImpl.logout] 抽出：
 * - 凭据生效：清洗 cookie 后保存、清空旧账号缓存、先置为已登录，再拉取资料；
 *   资料拉取成功用真实昵称 / 头像 / userId，失败则回落「网易云用户」并提示「登录凭证未生效」；
 *   无论资料是否拉到都写入一条已登录账号，最后刷新缓存信息；
 * - 登出：平台登出、清空 cookie 与缓存、清除登录态与展示用昵称 / 头像，最后刷新缓存信息。
 *
 * 读写 cookie、清缓存、拉资料、同步登录态与账号、提示、刷新缓存信息、时间都通过构造参数注入。
 */
internal class NeteaseAccountSession(
    private val saveCookie: (String?) -> Unit,
    private val clearCache: suspend () -> Unit,
    private val fetchProfile: suspend () -> UserProfile?,
    private val setLoggedIn: (Boolean) -> Unit,
    private val setNickname: (String?) -> Unit,
    private val setAvatarUrl: (String?) -> Unit,
    private val upsertAccount: (PlatformAccount) -> Unit,
    private val logoutPlatform: (MusicPlatform) -> Unit,
    private val notify: (String) -> Unit,
    private val refreshCacheInfo: suspend () -> Unit,
    private val now: () -> Long,
) {
    suspend fun applyCookie(cookie: String) {
        saveCookie(cleanCookie(cookie))
        // Cached lists were fetched anonymously / for another account — drop them.
        clearCache()
        setLoggedIn(true)
        val profile = runCatching { fetchProfile() }.getOrNull()
        setNickname(profile?.nickname ?: DEFAULT_NICKNAME)
        setAvatarUrl(profile?.avatarUrl)
        if (profile == null) notify("登录凭证未生效，请重新扫码")
        upsertAccount(
            PlatformAccount(
                platform = MusicPlatform.Netease,
                loggedIn = true,
                userId = profile?.userId?.toString().orEmpty(),
                nickname = profile?.nickname ?: DEFAULT_NICKNAME,
                avatarUrl = profile?.avatarUrl,
                lastLoginAt = now(),
            ),
        )
        refreshCacheInfo()
    }

    suspend fun logout() {
        logoutPlatform(MusicPlatform.Netease)
        saveCookie(null)
        clearCache()
        setLoggedIn(false)
        setNickname(null)
        setAvatarUrl(null)
        refreshCacheInfo()
    }

    private companion object {
        const val DEFAULT_NICKNAME = "网易云用户"
    }
}
