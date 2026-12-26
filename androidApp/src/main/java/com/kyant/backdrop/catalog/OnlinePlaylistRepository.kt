package com.kyant.backdrop.catalog

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 在线歌单写操作仓库：创建歌单、个人歌单歌曲增删 / 重排、非本人歌单收藏 / 取消收藏。
 *
 * 所有写操作都要求已登录，并在同一把互斥锁内串行执行，避免连续拖动 / 快速点击让云端顺序错乱；
 * 写成功后由回调清理本地缓存（歌单歌曲缓存、个人歌单列表、收藏成员缓存），失败不清理。
 */
internal class OnlinePlaylistRepository(
    private val loggedIn: () -> Boolean,
    private val createPlaylistInCloud: suspend (String) -> Long?,
    private val addSongInCloud: suspend (Long, Long) -> Boolean,
    private val removeSongInCloud: suspend (Long, Long) -> Boolean,
    private val reorderSongsInCloud: suspend (Long, List<Long>) -> Boolean,
    private val setSubscribedInCloud: suspend (Long, Boolean) -> Boolean,
    private val fetchSubscribed: suspend (Long) -> Boolean?,
    private val invalidatePlaylist: suspend (Long) -> Unit,
    private val invalidatePersonalPlaylists: suspend () -> Unit,
) {
    private val mutex = Mutex()

    suspend fun create(name: String): Long? {
        val clean = name.trim()
        if (clean.isEmpty() || !loggedIn()) return null
        return mutex.withLock {
            if (!loggedIn()) return@withLock null
            val id = createPlaylistInCloud(clean)?.takeIf { it > 0L } ?: return@withLock null
            invalidatePersonalPlaylists()
            id
        }
    }

    suspend fun addSong(
        playlistId: Long,
        songId: Long,
    ): Boolean {
        if (playlistId <= 0L || songId <= 0L || !loggedIn()) return false
        return mutex.withLock {
            if (!loggedIn()) return@withLock false
            val ok = addSongInCloud(playlistId, songId)
            if (ok) invalidatePlaylist(playlistId)
            ok
        }
    }

    suspend fun removeSong(
        playlistId: Long,
        songId: Long,
    ): Boolean {
        if (playlistId <= 0L || songId <= 0L || !loggedIn()) return false
        return mutex.withLock {
            if (!loggedIn()) return@withLock false
            val ok = removeSongInCloud(playlistId, songId)
            if (ok) invalidatePlaylist(playlistId)
            ok
        }
    }

    suspend fun reorder(
        playlistId: Long,
        orderedSongIds: List<Long>,
    ): Boolean {
        if (playlistId <= 0L || orderedSongIds.isEmpty() || !loggedIn()) return false
        if (orderedSongIds.any { it <= 0L }) return false
        return mutex.withLock {
            if (!loggedIn()) return@withLock false
            val ok = reorderSongsInCloud(playlistId, orderedSongIds)
            if (ok) invalidatePlaylist(playlistId)
            ok
        }
    }

    suspend fun setSubscribed(
        playlistId: Long,
        subscribed: Boolean,
    ): Boolean {
        if (playlistId <= 0L || !loggedIn()) return false
        return mutex.withLock {
            if (!loggedIn()) return@withLock false
            val ok = setSubscribedInCloud(playlistId, subscribed)
            if (ok) {
                invalidatePlaylist(playlistId)
                invalidatePersonalPlaylists()
            }
            ok
        }
    }

    suspend fun subscribed(playlistId: Long): Boolean? {
        if (playlistId <= 0L || !loggedIn()) return null
        return fetchSubscribed(playlistId)
    }
}
