package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.PlatformAccount
import org.json.JSONObject

/**
 * QQ 凭据恢复与账号资料同步。
 *
 * 从 [MusicBridgeImpl.syncQqProfile] 抽出。每次 bundle 版本升级都会重建 qq/ 目录，
 * 上游的 user-info.json 跟着清空，于是「已登录但服务端不认」——头像拿不到、搜索退化成匿名。
 * 这里把本地保存的 QQ 凭据推回 Node 服务（`/asmusic/restore`），再读取 `/asmusic/user`
 * 拿回真实昵称 / 头像 / uin 覆盖账号上的占位资料：
 * - 没有本地凭据时直接返回，不推送也不拉取；
 * - 拉取为空、当前没有 QQ 账号或账号未登录时不写账号；
 * - 上游缺字段时保留账号原有值，只有三个字段有变化才写回。
 */
internal class QqProfileSyncer(
    private val readCookie: () -> String?,
    private val pushCookie: suspend (String) -> Unit,
    private val fetchUser: suspend () -> JSONObject?,
    private val currentAccount: () -> PlatformAccount?,
    private val saveAccount: (PlatformAccount) -> Unit,
) {
    suspend fun sync() {
        val cookie = readCookie() ?: return
        pushCookie(cookie)
        val profile = fetchUser() ?: return
        val nickname = profile.optString("nickname").takeIf { it.isNotBlank() }
        val avatar = profile.optString("avatar").takeIf { it.isNotBlank() }
        val current = currentAccount() ?: return
        if (!current.loggedIn) return
        // 上游没有资料接口时昵称会退化成「QQ 音乐用户」；这里用刚拉到的真实资料覆盖它。
        val nextNickname = nickname ?: current.nickname
        val nextAvatar = avatar ?: current.avatarUrl
        val nextUserId = current.userId.ifBlank { profile.optString("uin") }
        if (nextNickname != current.nickname ||
            nextAvatar != current.avatarUrl ||
            nextUserId != current.userId
        ) {
            saveAccount(
                current.copy(
                    nickname = nextNickname,
                    avatarUrl = nextAvatar,
                    userId = nextUserId,
                ),
            )
        }
    }
}
