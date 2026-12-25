package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.QrStatus

/**
 * 网易云扫码登录的待兑换 key 管理与「启动补兑换」流程。
 *
 * 从 [MusicBridgeImpl.rememberQrKey] / [MusicBridgeImpl.redeemQr] 抽出：
 * - 扫码拿到 key 时记到本地，供下次启动时补查；
 * - 补兑换：没有 key 直接 false；查状态失败 / 未确认 / 确认但没有 cookie 时返回 false 且保留 key；
 *   确认成功后先用 cookie 生效登录态（applyCookie），再清掉 key 并返回 true。
 */
internal class QrRedeemSession(
    private val readKey: () -> String?,
    private val saveKey: (String?) -> Unit,
    private val checkQr: suspend (String) -> QrStatus?,
    private val applyCookie: suspend (String) -> Unit,
) {
    fun remember(key: String) = saveKey(key)

    suspend fun redeem(): Boolean {
        val key = readKey() ?: return false
        val status = runCatching { checkQr(key) }.getOrNull() ?: return false
        val cookie = status.cookie
        if (!status.isSuccess || cookie == null) return false
        applyCookie(cookie)
        saveKey(null)
        return true
    }
}
