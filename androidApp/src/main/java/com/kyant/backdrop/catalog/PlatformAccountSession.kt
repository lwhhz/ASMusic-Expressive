package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.PlatformAccount
import com.kyant.backdrop.catalog.appstore.music.QrLoginStatus

/**
 * QQ / 酷狗扫码登录确认与登出时的收尾逻辑。
 *
 * 从 [MusicBridgeImpl.onPlatformConfirmed] / [MusicBridgeImpl.onPlatformLogout] 抽出：
 * - 确认登录：QQ / 酷狗把凭据分别写入本地 cookie 字段（网易云 / 本地不写），
 *   再写入一条已登录账号（昵称缺省为「平台名 + 用户」）并提示「xx 登录成功」；
 * - 登出：QQ / 酷狗清空对应 cookie 字段，调用平台登出（写一条未登录账号）并提示「已退出 xx」。
 *
 * cookie 写入、账号写入、平台登出、提示与时间都通过构造参数注入，便于单测覆盖各平台分支。
 */
internal class PlatformAccountSession(
    private val saveCookieTx: (String?) -> Unit,
    private val saveCookieKg: (String?) -> Unit,
    private val upsertAccount: (PlatformAccount) -> Unit,
    private val logoutPlatform: (MusicPlatform) -> Unit,
    private val notify: (String) -> Unit,
    private val now: () -> Long,
) {
    /** QQ / 酷狗 确认登录后的收尾：存凭据、写账号、提示。 */
    fun onConfirmed(
        platform: MusicPlatform,
        status: QrLoginStatus,
    ) {
        when (platform) {
            MusicPlatform.Netease, MusicPlatform.Local -> Unit
            MusicPlatform.QQMusic -> saveCookieTx(status.credential)
            MusicPlatform.Kugou -> saveCookieKg(status.credential)
        }
        upsertAccount(
            PlatformAccount(
                platform = platform,
                loggedIn = true,
                userId = status.userId,
                nickname = status.nickname ?: (platform.label + " 用户"),
                avatarUrl = status.avatarUrl,
                lastLoginAt = now(),
            ),
        )
        notify(platform.label + " 登录成功")
    }

    fun onLogout(platform: MusicPlatform) {
        when (platform) {
            MusicPlatform.Netease, MusicPlatform.Local -> Unit
            MusicPlatform.QQMusic -> saveCookieTx(null)
            MusicPlatform.Kugou -> saveCookieKg(null)
        }
        logoutPlatform(platform)
        notify("已退出 " + platform.label)
    }
}
