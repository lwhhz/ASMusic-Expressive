package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.PlatformAccount
import org.json.JSONArray
import org.json.JSONObject

/**
 * 各平台账号（登录态 / 昵称 / 头像等展示信息，不含登录凭据）的持久化。
 *
 * 从 [MusicBridgeImpl] 抽出的账号集合存储：读取失败或条目损坏时忽略该项，
 * 不能因为一份坏设置阻断启动。
 */
internal class AccountStore(
    private val read: () -> String,
    private val write: (String) -> Unit,
) {
    constructor(config: AppConfig) : this(
        read = { config.accounts },
        write = { config.accounts = it },
    )

    /** 重启后恢复各平台账号；坏数据忽略，不影响启动。 */
    fun restore(state: MusicState) {
        val raw = runCatching { read() }.getOrNull()
        if (raw.isNullOrBlank() || raw == "[]") return
        runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<PlatformAccount>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val platform = MusicPlatform.fromId(o.optString("p")) ?: continue
                list +=
                    PlatformAccount(
                        platform = platform,
                        loggedIn = o.optBoolean("in", false),
                        userId = o.optString("u"),
                        nickname = o.optString("n").takeIf { it.isNotBlank() },
                        avatarUrl = o.optString("a").takeIf { it.isNotBlank() },
                        lastLoginAt = o.optLong("t", 0L),
                        participateInSearch = o.optBoolean("s", true),
                    )
            }
            if (list.isNotEmpty()) {
                state.accounts = list
                state.syncLegacyAccount()
            }
        }
    }

    /** 把当前账号列表写回设置。 */
    fun save(state: MusicState) {
        val arr = JSONArray()
        state.accounts.forEach { a ->
            arr.put(
                JSONObject()
                    .put("p", a.platform.id)
                    .put("in", a.loggedIn)
                    .put("u", a.userId)
                    .put("n", a.nickname ?: "")
                    .put("a", a.avatarUrl ?: "")
                    .put("t", a.lastLoginAt)
                    .put("s", a.participateInSearch),
            )
        }
        runCatching { write(arr.toString()) }
    }
}
