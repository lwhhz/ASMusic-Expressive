package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.SongSocial
import com.kyant.backdrop.catalog.appstore.music.UserProfile
import org.json.JSONObject

/**
 * 歌曲互动数据（喜欢/评论数）与账号资料（头像/昵称/VIP）的缓存层。
 *
 * 从 [MusicBridgeImpl.songSocial]、[MusicBridgeImpl.profile] 抽出：
 * - 歌曲互动：非网易云合成 id 返回 null；一天 TTL 内命中缓存直接返回并后台刷新
 *   （刷新保留空结果，不覆盖有效缓存）；拉取失败或为空时回落任意旧缓存；
 * - 账号资料：一小时 TTL 内命中缓存直接返回并后台刷新；拉取到新资料写缓存；
 *   拉取为空时回落旧缓存；每次解析出资料都通过回调同步到全局状态（头像/昵称）。
 */
internal class SocialProfileRepository(
    private val readCache: suspend (String, Long) -> JSONObject?,
    private val writeCache: suspend (String, JSONObject) -> Unit,
    private val refreshSocialInBackground: (String, suspend () -> SongSocial?) -> Unit,
    private val refreshProfileInBackground: (String, suspend () -> UserProfile?) -> Unit,
    private val isForeignSong: (Long) -> Boolean,
    private val fetchSongSocial: suspend (Long) -> SongSocial?,
    private val fetchProfile: suspend () -> UserProfile?,
    private val onProfileResolved: (UserProfile) -> Unit,
) {
    suspend fun songSocial(id: Long): SongSocial? {
        if (isForeignSong(id)) return null
        val key = "social:$id"
        readCache(key, TTL_DAY)?.let { cached ->
            val value = socialFromJson(cached)
            if (value != null) {
                refreshSocialInBackground(key) { fetchSongSocial(id) }
                return value
            }
        }
        val fresh = runCatching { fetchSongSocial(id) }.getOrNull()
        if (fresh != null) {
            writeCache(key, socialToJson(fresh))
            return fresh
        }
        return readCache(key, Long.MAX_VALUE)?.let { socialFromJson(it) }
    }

    suspend fun profile(): UserProfile? {
        val key = "profile"
        readCache(key, TTL_HOUR)?.let { cached ->
            refreshProfileInBackground(key) { fetchProfile() }
            profileFromJson(cached)?.let { p ->
                onProfileResolved(p)
                return p
            }
        }
        val fresh = fetchProfile()
        if (fresh != null) {
            writeCache(key, profileToJson(fresh))
            onProfileResolved(fresh)
            return fresh
        }
        return readCache(key, Long.MAX_VALUE)?.let { stale ->
            profileFromJson(stale)?.let { p ->
                onProfileResolved(p)
                p
            }
        }
    }

    private companion object {
        const val TTL_HOUR = 3_600_000L
        const val TTL_DAY = 24 * 3_600_000L
    }
}
