package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.BoundedCache
import com.kyant.backdrop.catalog.appstore.music.CollectKind
import com.kyant.backdrop.catalog.appstore.music.CollectOutcome
import com.kyant.backdrop.catalog.appstore.music.CollectOutcomePolicy
import com.kyant.backdrop.catalog.appstore.music.CollectRow
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.Playlist
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * 收藏抽屉（P1）：列出「喜欢 + 各网易云歌单 + 本地歌单」的可收藏目标，并执行收藏/取消。
 *
 * 从 [MusicBridgeImpl] 抽出的收藏逻辑。依赖的远端能力（个人歌单、歌单成员、喜欢）
 * 通过回调注入，便于单测；本地歌单一律走 [LocalPlaylistRepository]。
 *
 * 歌单成员列表带 5 分钟 TTL 缓存（收藏抽屉会同时查多个歌单），失败时不写空集合，
 * 避免把“没加载出来”误报成“未包含”。
 */
internal class CollectRepository(
    private val state: MusicState,
    private val localPlaylists: LocalPlaylistRepository,
    private val personalPlaylists: suspend () -> List<Playlist>,
    private val playlistSongsResult: suspend (Long) -> MusicLoadResult<List<Song>>,
    private val likeSong: suspend (Long, Boolean) -> Boolean,
) {
    private val neteasePlaylistMembers = BoundedCache<Long, Pair<Long, Set<Long>>>(PLAYLIST_MEMBERS_MAX)
    private val neteasePlaylistMembersTtl = 5 * 60_000L

    private suspend fun neteasePlaylistMemberIds(playlistId: Long): Set<Long>? {
        val now = System.currentTimeMillis()
        neteasePlaylistMembers[playlistId]?.let { (at, ids) ->
            if (now - at < neteasePlaylistMembersTtl) return ids
        }
        val result = playlistSongsResult(playlistId)
        // 失败时不写入空集合，避免 5 分钟内把“没加载出来”误报成“未包含”。
        if (result.error != null && result.value.isEmpty()) return null
        val ids = result.value.map { it.id }.toSet()
        neteasePlaylistMembers.put(playlistId, now to ids)
        return ids
    }

    fun invalidatePlaylist(playlistId: Long) {
        neteasePlaylistMembers.remove(playlistId)
    }

    suspend fun targets(song: Song): List<CollectRow> =
        withContext(Dispatchers.IO) {
            val rows = ArrayList<CollectRow>()
            if (song.platform != MusicPlatform.Local) {
                val liked = state.likedIds.contains(song.id)
                rows +=
                    CollectRow(
                        kind = CollectKind.Liked,
                        id = song.id,
                        name = "我喜欢的音乐",
                        contains = liked,
                        enabled = song.platform == MusicPlatform.Netease,
                        note = if (song.platform != MusicPlatform.Netease) "该平台不支持喜欢" else "",
                    )
                val playlists = runCatching { personalPlaylists() }.getOrNull().orEmpty()
                val gate = Semaphore(4)
                val members =
                    coroutineScope {
                        playlists
                            .map { p ->
                                async {
                                    gate.withPermit { p.id to neteasePlaylistMemberIds(p.id) }
                                }
                            }.awaitAll()
                    }.toMap()
                playlists.forEach { p ->
                    val member = members[p.id]
                    val contains = member?.contains(song.id) == true
                    rows +=
                        CollectRow(
                            kind = CollectKind.Netease,
                            id = p.id,
                            name = p.name,
                            coverUrl = p.coverUrl,
                            contains = contains,
                            enabled = false,
                            note =
                                when {
                                    member == null -> "成员列表加载失败，请稍后重试"
                                    contains -> "已在歌单中"
                                    else -> "暂不支持写入"
                                },
                        )
                }
            }
            localPlaylists.list().forEach { lp ->
                val contains = lp.songs.any { it.platformKey == song.platformKey }
                rows +=
                    CollectRow(
                        kind = CollectKind.Local,
                        localId = lp.id,
                        name = lp.name,
                        coverUrl = lp.coverUrl,
                        contains = contains,
                        enabled = true,
                        note = "",
                    )
            }
            rows
        }

    suspend fun collectTo(
        song: Song,
        row: CollectRow,
        add: Boolean,
    ): CollectOutcome =
        withContext(Dispatchers.IO) {
            when (row.kind) {
                CollectKind.Liked -> {
                    if (song.platform != MusicPlatform.Netease) return@withContext CollectOutcome.Unsupported
                    if (state.likedIds.contains(song.id) == add) return@withContext CollectOutcome.AlreadyThere
                    CollectOutcomePolicy.forMutation(add, likeSong(song.id, add))
                }

                CollectKind.Netease -> {
                    CollectOutcome.Unsupported
                }

                CollectKind.Local -> {
                    val ok =
                        if (add) {
                            localPlaylists.addSongs(row.localId, listOf(song))
                        } else {
                            localPlaylists.removeSongs(row.localId, setOf(song.platformKey))
                        }
                    CollectOutcomePolicy.forMutation(add, ok)
                }
            }
        }

    companion object {
        /** 歌单成员 TTL 缓存上限（收藏抽屉同时涉及的歌单数量很少）。 */
        const val PLAYLIST_MEMBERS_MAX = 64
    }
}
