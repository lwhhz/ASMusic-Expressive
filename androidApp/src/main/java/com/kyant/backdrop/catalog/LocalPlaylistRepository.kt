package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylistOrigin
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 本地歌单仓库：加载 / 落盘 / 增删改排全部收在这里。
 *
 * 从 `MusicBridgeImpl` 拆出来的第一块。原来这些操作和搜索、播放、脚本混在同一个
 * 3000 行类里，任何改动都要重新理解整类；这里的职责只有一件事：让
 * [MusicState.localPlaylists] 与磁盘上的 JSON 保持一致。
 *
 * 约定：
 * - 只有一个 [mutex]，所有读改写都串行化，避免“面板刚建完就被另一次保存覆盖”。
 * - 首次加载只做一次（[loaded]），后续直接读内存里的 observable list。
 * - 写盘失败时返回 false 且**不改内存**，UI 不会出现“显示成功但重启丢失”。
 */
internal class LocalPlaylistRepository(
    private val store: LocalPlaylistStore,
    private val state: MusicState,
    private val legacyJson: suspend () -> String?,
) {
    private val mutex = Mutex()

    @Volatile
    private var loaded = false

    /** 首次访问时从磁盘加载（可迁移旧版本的 JSON），之后直接返回内存值。 */
    suspend fun list(): List<LocalPlaylist> {
        if (loaded) return state.localPlaylists
        return mutex.withLock {
            if (loaded) return@withLock state.localPlaylists
            val list = withContext(Dispatchers.IO) { loadFromDisk() }
            state.localPlaylists = list
            loaded = true
            list
        }
    }

    suspend fun create(name: String): LocalPlaylist? =
        createSourced(
            name = name,
            originId = LocalPlaylistOrigin.MANUAL,
            metadata = emptyMap(),
            songs = emptyList(),
        )

    /**
     * 创建带来源的本地歌单（文件夹、导入等）。
     * 名称为空或来源为空返回 null；[songs] 按 [platformKey] 去重保序，[metadata] 过滤空键空值；
     * 封面优先使用显式传入的 [coverUrl]，否则回退首曲封面。
     */
    suspend fun createSourced(
        name: String,
        originId: String,
        metadata: Map<String, String>,
        songs: List<Song>,
        coverUrl: String? = null,
    ): LocalPlaylist? =
        withContext(Dispatchers.IO) {
            val cleanName = name.trim()
            val cleanOrigin = originId.trim()
            if (cleanName.isBlank() || cleanOrigin.isBlank()) return@withContext null
            mutex.withLock {
                val list = ensureLoadedLocked()
                val now = System.currentTimeMillis()
                val normalizedSongs = normalizeSongs(songs)
                val created =
                    LocalPlaylist(
                        id = nextPlaylistId(list, now),
                        name = cleanName,
                        coverUrl = coverUrl?.trim()?.takeIf { it.isNotEmpty() } ?: normalizedSongs.firstOrNull()?.coverUrl,
                        songs = normalizedSongs,
                        createdAt = now,
                        order = (list.maxOfOrNull { it.order } ?: -1) + 1,
                        originId = cleanOrigin,
                        metadata = normalizeMetadata(metadata),
                    )
                if (persistLocked(list + created)) created else null
            }
        }

    /** 整体替换歌曲列表（重扫 / 导入用）；[metadata] 非空时同时替换来源元数据，来源标识保持不变。 */
    suspend fun replaceSongs(
        id: String,
        songs: List<Song>,
        metadata: Map<String, String>? = null,
    ): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val list = ensureLoadedLocked()
                if (list.none { it.id == id }) return@withLock false
                val normalized = normalizeSongs(songs)
                persistLocked(
                    list.map { p ->
                        if (p.id == id) {
                            p.copy(
                                songs = normalized,
                                coverUrl = normalized.firstOrNull()?.coverUrl,
                                metadata = if (metadata != null) normalizeMetadata(metadata) else p.metadata,
                            )
                        } else {
                            p
                        }
                    },
                )
            }
        }

    /** 只替换来源元数据（授权失效、扫描统计等），不修改歌曲、封面与顺序。 */
    suspend fun updateMetadata(
        id: String,
        metadata: Map<String, String>,
    ): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val list = ensureLoadedLocked()
                if (list.none { it.id == id }) return@withLock false
                val normalized = normalizeMetadata(metadata)
                persistLocked(list.map { if (it.id == id) it.copy(metadata = normalized) else it })
            }
        }

    suspend fun rename(
        id: String,
        name: String,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val clean = name.trim()
            if (clean.isBlank()) return@withContext false
            mutex.withLock {
                val list = ensureLoadedLocked()
                if (list.none { it.id == id }) return@withLock false
                persistLocked(list.map { if (it.id == id) it.copy(name = clean) else it })
            }
        }

    suspend fun delete(id: String): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val list = ensureLoadedLocked()
                if (list.none { it.id == id }) return@withLock false
                persistLocked(list.filterNot { it.id == id }.mapIndexed { i, p -> p.copy(order = i) })
            }
        }

    /** 追加歌曲；同一首（[platformKey] 相同）不会重复写入。 */
    suspend fun addSongs(
        id: String,
        songs: List<Song>,
    ): Boolean =
        withContext(Dispatchers.IO) {
            if (songs.isEmpty()) return@withContext false
            mutex.withLock {
                val list = ensureLoadedLocked()
                val target = list.firstOrNull { it.id == id } ?: return@withLock false
                val seen = target.songs.map { it.platformKey }.toMutableSet()
                val merged = target.songs.toMutableList()
                songs.forEach { song ->
                    if (seen.add(song.platformKey)) merged += song.copy(variants = emptyList())
                }
                persistLocked(
                    list.map { p ->
                        if (p.id == id) {
                            p.copy(songs = merged, coverUrl = p.coverUrl ?: merged.firstOrNull()?.coverUrl)
                        } else {
                            p
                        }
                    },
                )
            }
        }

    suspend fun removeSongs(
        id: String,
        songKeys: Set<String>,
    ): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val list = ensureLoadedLocked()
                val target = list.firstOrNull { it.id == id } ?: return@withLock false
                val remaining = target.songs.filterNot { it.platformKey in songKeys }
                persistLocked(
                    list.map {
                        if (it.id == id) it.copy(songs = remaining, coverUrl = remaining.firstOrNull()?.coverUrl) else it
                    },
                )
            }
        }

    suspend fun reorder(
        id: String,
        orderedSongKeys: List<String>,
    ): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val list = ensureLoadedLocked()
                val target = list.firstOrNull { it.id == id } ?: return@withLock false
                val byKey = target.songs.associateBy { it.platformKey }
                val wanted = orderedSongKeys.toSet()
                val ordered = orderedSongKeys.mapNotNull { byKey[it] } + target.songs.filterNot { it.platformKey in wanted }
                persistLocked(
                    list.map {
                        if (it.id == id) it.copy(songs = ordered, coverUrl = ordered.firstOrNull()?.coverUrl) else it
                    },
                )
            }
        }

    /** 重排分组顺序；未出现在 [orderedIds] 里的歌单排在最后，order 重新编号。 */
    suspend fun reorderPlaylists(orderedIds: List<String>): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val list = ensureLoadedLocked()
                val byId = list.associateBy { it.id }
                val wanted = orderedIds.toSet()
                val ordered = orderedIds.mapNotNull { byId[it] } + list.filterNot { it.id in wanted }
                persistLocked(ordered.mapIndexed { i, p -> p.copy(order = i) })
            }
        }

    /** 供详情页“是否已在歌单里”用；不触发磁盘加载。 */
    fun contains(
        id: String,
        song: Song,
    ): Boolean =
        state.localPlaylists
            .firstOrNull { it.id == id }
            ?.songs
            ?.any { it.platformKey == song.platformKey } == true

    private suspend fun loadFromDisk(): List<LocalPlaylist> = store.load(runCatching { legacyJson() }.getOrNull())

    private fun nextPlaylistId(
        list: List<LocalPlaylist>,
        now: Long,
    ): String {
        val base = "local-" + now.toString(36)
        var id = base
        var suffix = 1
        while (list.any { it.id == id }) id = "$base-${suffix++}"
        return id
    }

    private fun normalizeSongs(songs: List<Song>): List<Song> {
        val seen = HashSet<String>()
        return songs.mapNotNull { song ->
            if (seen.add(song.platformKey)) song.copy(variants = emptyList()) else null
        }
    }

    private fun normalizeMetadata(metadata: Map<String, String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        metadata.forEach { (key, value) ->
            val cleanKey = key.trim()
            val cleanValue = value.trim()
            if (cleanKey.isNotEmpty() && cleanValue.isNotEmpty()) out[cleanKey] = cleanValue
        }
        return out
    }

    /** 调用方必须已持有 [mutex]。 */
    private suspend fun ensureLoadedLocked(): List<LocalPlaylist> {
        if (loaded) return state.localPlaylists
        val list = runCatching { loadFromDisk() }.getOrDefault(emptyList())
        state.localPlaylists = list
        loaded = true
        return list
    }

    /** 写盘成功才更新内存；失败时保持旧值，避免“看着成功、重启回滚”。 */
    private fun persistLocked(list: List<LocalPlaylist>): Boolean {
        if (!store.save(list)) return false
        state.localPlaylists = list
        return true
    }
}
