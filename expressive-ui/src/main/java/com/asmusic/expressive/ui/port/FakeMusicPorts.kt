package com.asmusic.expressive.ui.port

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.ImageBitmap
import com.asmusic.expressive.ui.folder.FolderPlaylistCapabilities
import com.asmusic.expressive.ui.local.LocalFolderTrack
import com.asmusic.expressive.ui.local.LocalFolderTree
import com.asmusic.expressive.ui.registry.PlaylistCapabilityIds
import com.asmusic.expressive.ui.registry.PlaylistOriginIds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory port used by @Preview and UI tests. It intentionally lives beside the
 * port contracts so the Expressive UI can be exercised without any legacy code.
 */
class FakeMusicState {
    val tracks =
        listOf(
            track("demo:1", "夜航信号", "林间电台", "夜航", 214_000, "demo", "本地示例"),
            track("demo:2", "慢速环线", "北岸合成器", "城市切片", 238_000, "demo", "本地示例"),
            track("demo:3", "雨停之前", "白昼旅馆", "天气札记", 196_000, "demo", "本地示例"),
            track("demo:4", "清晨五号站", "纸飞机乐队", "通勤者", 265_000, "demo", "本地示例"),
            track("demo:5", "海边的频率", "林间电台", "夜航", 222_000, "demo", "本地示例"),
            track("demo:6", "没有回信", "白昼旅馆", "天气札记", 189_000, "demo", "本地示例"),
        )

    val playlists =
        listOf(
            PlaylistUi(101, "每日推荐", "按今天的口味挑选", songCount = 6, stableKey = "playlist:101"),
            PlaylistUi(102, "通勤不降速", "适合路上的节拍", songCount = 4, stableKey = "playlist:102"),
            PlaylistUi(103, "夜色合成器", "慢一点，再慢一点", songCount = 5, stableKey = "playlist:103"),
            PlaylistUi(104, "雨天留声机", "低饱和的午后", songCount = 4, stableKey = "playlist:104"),
        )

    val session = MutableStateFlow(PlayerUiState(loggedIn = true))
    val progress = MutableStateFlow(PlaybackProgress())
    val preferences =
        MutableStateFlow(
            UiPreferences(
                dynamicColor = false,
                searchHistory = listOf("夜航", "合成器", "雨天"),
            ),
        )

    val likedKeys = mutableSetOf<String>()
    val removedDownloadedKeys = mutableSetOf<String>()
    val downloadRequests = mutableListOf<Pair<List<String>, String?>>()
    val scripts = MutableStateFlow<List<ScriptUi>>(emptyList())
    var scriptPickerOpened = 0
    val updateState = MutableStateFlow(AppUpdateStateUi())
    var updateCheckResult: AppUpdateCheckResultUi = AppUpdateCheckResultUi.UpToDate()
    var updateCheckCalls = 0
    val updateDownloadRequests = mutableListOf<AppUpdateInfoUi>()
    var updateHostResumeCalls = 0
    var updateInstallRequests = 0

    /** 测试可替换的导入流程实现；默认立即完成一次示例导入。 */
    var importFlow: ImportFlowPort =
        ImportFlowPort { _, onUpdate ->
            onUpdate(
                ImportFlowUpdate(
                    title = "示例导入",
                    steps = listOf(ImportStepUi("scan", "扫描文件", ImportStepStateUi.Done)),
                    done = 1,
                    total = 1,
                    detail = "扫描完成",
                ),
            )
            ImportFlowResult(
                phase = ImportFlowPhaseUi.Completed,
                message = "已完成示例导入",
                actionLabel = "完成",
            )
        }

    /** 内存版本地歌单，供 CRUD 测试与预览使用；初始预置一个手动歌单。 */
    val localPlaylists =
        mutableListOf(
            FakeLocalPlaylist(
                id = "9001",
                name = "本地收藏",
                originId = PlaylistOriginIds.MANUAL,
                tracks = tracks.take(3).toMutableList(),
            ),
        )

    private var nextLocalPlaylistId = 9002L

    /** 内存版本人创建的网易云歌单，供在线歌单增删 / 重排 / 收藏测试使用。 */
    val onlinePlaylists = mutableListOf<FakeOnlinePlaylist>()
    private var nextOnlinePlaylistId = 5001L
    var onlineWriteSucceeds: Boolean = true
    val subscribedOnlineIds = mutableSetOf<Long>()

    /** 指向 [onlinePlaylists] 中代表「我喜欢的音乐」的在线歌单；null 表示测试未启用该歌单。 */
    var likedPlaylistId: Long? = null

    fun addOnlinePlaylist(
        name: String,
        tracks: List<TrackUi> = emptyList(),
        owned: Boolean = true,
        subscribed: Boolean = false,
    ): FakeOnlinePlaylist =
        FakeOnlinePlaylist(
            id = nextOnlinePlaylistId++,
            name = name,
            owned = owned,
            subscribed = subscribed,
            tracks = tracks.toMutableList(),
        ).also { onlinePlaylists += it }

    fun addLocalPlaylist(
        name: String,
        originId: String = PlaylistOriginIds.MANUAL,
        metadata: Map<String, String> = emptyMap(),
        tracks: List<TrackUi> = emptyList(),
    ): FakeLocalPlaylist =
        FakeLocalPlaylist(
            id = (nextLocalPlaylistId++).toString(),
            name = name,
            originId = originId,
            metadata = metadata,
            tracks = tracks.toMutableList(),
        ).also { localPlaylists += it }

    fun play(
        tracks: List<TrackUi>,
        startKey: String,
    ) {
        if (tracks.isEmpty()) return
        val index = tracks.indexOfFirst { it.key == startKey }.coerceAtLeast(0)
        session.value =
            session.value.copy(
                current = tracks[index],
                isPlaying = true,
                isLiked = tracks[index].key in likedKeys,
                queue = tracks,
                queueIndex = index,
            )
        progress.value = PlaybackProgress(0L, tracks[index].durationMs)
    }

    fun toggle() {
        session.value = session.value.copy(isPlaying = !session.value.isPlaying)
    }

    fun next() {
        val current = session.value
        if (current.queue.isEmpty()) return
        val nextIndex = (current.queueIndex + 1) % current.queue.size
        session.value =
            current.copy(
                current = current.queue[nextIndex],
                queueIndex = nextIndex,
                isPlaying = true,
                isLiked = current.queue[nextIndex].key in likedKeys,
            )
        progress.value = PlaybackProgress(0L, current.queue[nextIndex].durationMs)
    }

    fun previous() {
        val current = session.value
        if (current.queue.isEmpty()) return
        val prevIndex = (current.queueIndex - 1 + current.queue.size) % current.queue.size
        session.value =
            current.copy(
                current = current.queue[prevIndex],
                queueIndex = prevIndex,
                isPlaying = true,
                isLiked = current.queue[prevIndex].key in likedKeys,
            )
        progress.value = PlaybackProgress(0L, current.queue[prevIndex].durationMs)
    }

    private fun track(
        key: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        platformId: String,
        platformLabel: String,
    ): TrackUi {
        val numericId = key.substringAfterLast(':').toLongOrNull() ?: 1L
        return TrackUi(
            key = key,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            platformId = platformId,
            platformLabel = platformLabel,
            albumId = numericId,
            artistId = numericId,
            albumSourceId = "album-$key",
            artistSourceId = "artist-$key",
        )
    }
}

/** Mutable in-memory local playlist used by the fake library port. */
class FakeLocalPlaylist(
    val id: String,
    var name: String,
    var coverUrl: String? = null,
    val originId: String = PlaylistOriginIds.MANUAL,
    var metadata: Map<String, String> = emptyMap(),
    val tracks: MutableList<TrackUi> = mutableListOf(),
) {
    fun toUi(): PlaylistUi =
        PlaylistUi(
            id = id.toLongOrNull() ?: 0L,
            title = name,
            subtitle = if (tracks.isEmpty()) "本地歌单" else "${tracks.size} 首歌曲",
            coverUrl = coverUrl,
            songCount = tracks.size,
            kind = PlaylistKindUi.Local,
            stableKey = "local:$id",
            platformId = "local",
            sourceId = id,
            originId = originId,
            metadata = metadata,
            capabilities = FolderPlaylistCapabilities.fromMetadata(metadata) + ImportedPlaylistCapabilities.fromMetadata(metadata),
        )
}

/** Mutable in-memory online playlist (owned or subscribed) used by the fake library port. */
class FakeOnlinePlaylist(
    val id: Long,
    var name: String,
    var owned: Boolean = true,
    var subscribed: Boolean = false,
    val tracks: MutableList<TrackUi> = mutableListOf(),
    var coverUrl: String? = null,
) {
    fun toUi(): PlaylistUi =
        PlaylistUi(
            id = id,
            title = name,
            subtitle = "我的歌单 · 网易云",
            coverUrl = coverUrl,
            songCount = tracks.size,
            kind = PlaylistKindUi.Playlist,
            stableKey = "playlist:wy:$id",
            platformId = "wy",
            sourceId = id.toString(),
            originId = PlaylistOriginIds.ONLINE,
            capabilities =
                buildSet {
                    if (owned) {
                        add(PlaylistCapabilityIds.EDIT_TRACKS)
                    } else {
                        add(PlaylistCapabilityIds.SUBSCRIBE)
                    }
                },
            platformLabel = "网易云",
            subscribed = subscribed,
        )
}

fun fakePorts(seed: FakeMusicState = FakeMusicState()): MusicPorts {
    val player =
        object : PlayerPort {
            override val session: StateFlow<PlayerUiState> = seed.session.asStateFlow()
            override val progress: StateFlow<PlaybackProgress> = seed.progress.asStateFlow()

            override fun play(
                tracks: List<TrackUi>,
                startKey: String,
            ) = seed.play(tracks, startKey)

            override fun toggle() = seed.toggle()

            override fun next() = seed.next()

            override fun previous() = seed.previous()

            override fun seekTo(positionMs: Long) {
                val p = seed.progress.value
                seed.progress.value = p.copy(positionMs = positionMs.coerceIn(0L, p.durationMs.coerceAtLeast(0L)))
            }

            override fun playQueueIndex(index: Int) {
                val tracks = seed.session.value.queue
                if (index in tracks.indices) seed.play(tracks, tracks[index].key)
            }

            override fun moveQueueItem(
                from: Int,
                to: Int,
            ) {
                val state = seed.session.value
                val mutable = state.queue.toMutableList()
                if (from !in mutable.indices || to !in mutable.indices) return
                val moved = mutable.removeAt(from)
                mutable.add(to, moved)
                val currentKey = state.current?.key
                val newIndex = mutable.indexOfFirst { it.key == currentKey }.coerceAtLeast(0)
                seed.session.value = state.copy(queue = mutable, queueIndex = newIndex)
            }

            override fun setPlayMode(mode: PlayModeUi) {
                seed.session.value = seed.session.value.copy(playMode = mode)
            }

            override suspend fun setLiked(
                track: TrackUi,
                like: Boolean,
            ): Boolean {
                if (like) seed.likedKeys.add(track.key) else seed.likedKeys.remove(track.key)
                if (seed.session.value.current
                        ?.key == track.key
                ) {
                    seed.session.value = seed.session.value.copy(isLiked = like)
                }
                return true
            }

            override fun setPlaybackQuality(level: String?) = Unit

            override fun enterHeartMode(fromHome: Boolean) {
                seed.session.value = seed.session.value.copy(heartMode = true)
            }

            override fun exitHeartMode() {
                seed.session.value = seed.session.value.copy(heartMode = false)
            }

            override fun sendAppToBack() = Unit
        }

    val catalog =
        object : CatalogPort {
            override suspend fun today(): TodayUi =
                TodayUi(
                    daily = seed.tracks,
                    heartPool = seed.tracks.takeLast(3),
                    playlists = seed.playlists,
                    newReleases = seed.playlists.take(2),
                    note = "示例数据，仅用于预览",
                    dailyPlaylist =
                        PlaylistUi(
                            id = -1001L,
                            title = "每日精选",
                            subtitle = "${seed.tracks.size} 首歌曲 · 每日更新",
                            coverUrl = seed.tracks.first().coverUrl,
                            songCount = seed.tracks.size,
                            kind = PlaylistKindUi.Daily,
                            stableKey = "daily:fake",
                            platformId = "demo",
                            sourceId = "daily",
                        ),
                    heartPlaylist =
                        PlaylistUi(
                            id = -1002L,
                            title = "心动模式",
                            subtitle = "红心老歌 + 新歌推荐 · ${seed.tracks.takeLast(3).size} 首",
                            coverUrl = seed.tracks.last().coverUrl,
                            songCount = seed.tracks.takeLast(3).size,
                            kind = PlaylistKindUi.Heart,
                            stableKey = "heart:fake",
                            platformId = "demo",
                            sourceId = "heart",
                        ),
                    hotPlaylists = seed.playlists.drop(1),
                    newAlbums = seed.playlists.take(2),
                    charts = seed.playlists.reversed(),
                )

            override suspend fun newReleases() = seed.playlists

            override suspend fun newAlbums(
                offset: Int,
                limit: Int,
            ) = seed.playlists.drop(offset).take(limit)

            override suspend fun hotPlaylists(
                offset: Int,
                limit: Int,
            ) = seed.playlists.drop(offset).take(limit)

            override suspend fun charts() = seed.playlists.reversed()

            override suspend fun playlistSquare(
                category: String,
                offset: Int,
                limit: Int,
            ): List<PlaylistUi> {
                val all =
                    seed.playlists.mapIndexed { index, item ->
                        item.copy(
                            title = if (category == "全部") item.title else "$category · ${item.title}",
                            stableKey = "square:$category:${item.id}",
                            subtitle = "${item.songCount} 首 · ${1200 + index * 37} 播放",
                        )
                    }
                return all.drop(offset).take(limit)
            }

            override suspend fun search(query: String): SearchUiResult {
                if (query.isBlank()) return SearchUiResult()
                val songs = seed.tracks.filter { it.title.contains(query, true) || it.artist.contains(query, true) }
                val albums =
                    seed.playlists.filter { it.title.contains(query, true) }.map {
                        it.copy(kind = PlaylistKindUi.Album, stableKey = "album:${it.id}")
                    }
                val artists =
                    seed.tracks
                        .map { it.artist }
                        .distinct()
                        .filter { it.contains(query, true) }
                        .mapIndexed { i, name -> ArtistUi(500L + i, name, stableKey = "artist:${500 + i}") }
                return SearchUiResult(songs, albums, artists)
            }

            override suspend fun playlistDetail(playlist: PlaylistUi): DetailUi {
                val online = seed.onlinePlaylists.firstOrNull { it.id == playlist.id }
                if (online != null) {
                    return DetailUi(
                        title = online.name,
                        subtitle = if (online.owned) "我的歌单 · 网易云" else "收藏的歌单 · 网易云",
                        coverUrl = online.coverUrl,
                        tracks = online.tracks.toList(),
                        playlistSubscribed = if (online.owned) null else online.subscribed,
                    )
                }
                return DetailUi(
                    title = playlist.title,
                    subtitle = playlist.subtitle,
                    coverUrl = playlist.coverUrl,
                    description = "一份用于预览版式的示例歌单。",
                    tracks = seed.tracks,
                )
            }

            override suspend fun albumDetail(album: PlaylistUi): DetailUi =
                DetailUi(
                    title = album.title,
                    subtitle = album.subtitle.ifBlank { "示例专辑" },
                    coverUrl = album.coverUrl,
                    description = "专辑简介会显示在这里。",
                    tracks = seed.tracks.take(5),
                )

            override suspend fun artistDetail(artist: ArtistUi): DetailUi =
                DetailUi(
                    title = artist.name,
                    subtitle = "歌手",
                    coverUrl = artist.avatarUrl,
                    description = "热门歌曲与相关专辑。",
                    tracks = seed.tracks.filter { it.artist == artist.name }.ifEmpty { seed.tracks.take(3) },
                )

            override suspend fun artistAlbums(artist: ArtistUi): List<PlaylistUi> =
                seed.playlists.take(2).map {
                    it.copy(kind = PlaylistKindUi.Album, stableKey = "album:${it.id}")
                }

            override fun searchHistory(): List<String> = seed.preferences.value.searchHistory

            override fun recordSearch(query: String) {
                val q = query.trim()
                if (q.isBlank()) return
                seed.preferences.value =
                    seed.preferences.value.copy(
                        searchHistory =
                            (
                                listOf(q) +
                                    seed.preferences.value.searchHistory
                                        .filterNot { it == q }
                            ).take(12),
                    )
            }

            override fun removeSearchHistory(query: String) {
                seed.preferences.value =
                    seed.preferences.value.copy(
                        searchHistory =
                            seed.preferences.value.searchHistory
                                .filterNot { it == query },
                    )
            }

            override fun clearSearchHistory() {
                seed.preferences.value = seed.preferences.value.copy(searchHistory = emptyList())
            }

            override suspend fun setPlaylistSubscribed(
                playlistId: Long,
                subscribe: Boolean,
            ): Boolean {
                if (!seed.onlineWriteSucceeds) return false
                val online = seed.onlinePlaylists.firstOrNull { it.id == playlistId && !it.owned } ?: return false
                online.subscribed = subscribe
                if (subscribe) seed.subscribedOnlineIds += playlistId else seed.subscribedOnlineIds -= playlistId
                return true
            }
        }

    val library =
        object : LibraryPort {
            override suspend fun personalPlaylists() =
                seed.playlists.map { it.copy(originId = PlaylistOriginIds.ONLINE) } +
                    seed.onlinePlaylists
                        .filter { it.id != seed.likedPlaylistId && (it.owned || it.subscribed) }
                        .map { it.toUi() }

            override suspend fun likedPlaylist(): PlaylistUi? =
                seed.likedPlaylistId
                    ?.let { id -> seed.onlinePlaylists.firstOrNull { it.id == id } }
                    ?.toUi()
                    ?.copy(kind = PlaylistKindUi.Liked)

            override suspend fun localPlaylists() = seed.localPlaylists.map { it.toUi() }

            override suspend fun localTracks() =
                seed.tracks.take(2).map {
                    it.copy(
                        key = "local:${it.key}",
                        platformId = "local",
                        platformLabel = "本地",
                        isLocal = true,
                    )
                }

            override suspend fun localFolder(folderId: String?): LocalFolderPageUi =
                LocalFolderTree
                    .build(
                        seed.tracks.take(4).mapIndexed { index, track ->
                            LocalFolderTrack(
                                volumeId = "primary",
                                volumeLabel = "内部存储",
                                folderSegments =
                                    when (index) {
                                        0, 1 -> listOf("音乐", "夜航")
                                        2 -> listOf("音乐", "城市切片")
                                        else -> emptyList()
                                    },
                                track =
                                    track.copy(
                                        key = "local:${track.key}",
                                        platformId = "local",
                                        platformLabel = "本地",
                                        isLocal = true,
                                    ),
                            )
                        },
                    ).page(folderId)

            override suspend fun downloadedTracks() =
                seed.tracks
                    .take(2)
                    .filterNot { it.key in seed.removedDownloadedKeys }
                    .map { it.copy(downloaded = true) }

            override suspend fun recentTracks() = seed.tracks.take(3)

            override suspend fun likedTracks() = seed.tracks.filter { it.key in seed.likedKeys }

            override suspend fun localPlaylistTracks(playlist: PlaylistUi): DetailUi {
                val local = seed.localPlaylists.firstOrNull { it.id == playlist.sourceId }
                return if (local == null) {
                    DetailUi(
                        title = playlist.title,
                        subtitle = playlist.subtitle,
                        coverUrl = playlist.coverUrl,
                        warning = "本地歌单不存在或已被删除",
                    )
                } else {
                    DetailUi(
                        title = local.name,
                        subtitle = "${local.tracks.size} 首歌曲",
                        coverUrl = local.coverUrl,
                        tracks = local.tracks.toList(),
                    )
                }
            }

            override suspend fun createLocalPlaylist(name: String): PlaylistUi? {
                val clean = name.trim()
                if (clean.isEmpty()) return null
                return seed.addLocalPlaylist(clean).toUi()
            }

            override suspend fun renameLocalPlaylist(
                playlistId: String,
                name: String,
            ): Boolean {
                val clean = name.trim()
                if (clean.isEmpty()) return false
                val local = seed.localPlaylists.firstOrNull { it.id == playlistId } ?: return false
                local.name = clean
                return true
            }

            override suspend fun deleteLocalPlaylist(playlistId: String): Boolean = seed.localPlaylists.removeAll { it.id == playlistId }

            override suspend fun addTracksToLocalPlaylist(
                playlistId: String,
                tracks: List<TrackUi>,
            ): Boolean {
                val local = seed.localPlaylists.firstOrNull { it.id == playlistId } ?: return false
                if (tracks.isEmpty()) return false
                val existing = local.tracks.map { it.key }.toMutableSet()
                tracks.forEach { track -> if (existing.add(track.key)) local.tracks += track }
                return true
            }

            override suspend fun removeTracksFromLocalPlaylist(
                playlistId: String,
                trackKeys: Set<String>,
            ): Boolean {
                val local = seed.localPlaylists.firstOrNull { it.id == playlistId } ?: return false
                if (trackKeys.isEmpty()) return false
                local.tracks.removeAll { it.key in trackKeys }
                return true
            }

            override suspend fun reorderLocalPlaylistTracks(
                playlistId: String,
                orderedTrackKeys: List<String>,
            ): Boolean {
                val local = seed.localPlaylists.firstOrNull { it.id == playlistId } ?: return false
                val current = local.tracks.toList()
                val byKey = current.associateBy { it.key }
                val wanted = orderedTrackKeys.toSet()
                val ordered = orderedTrackKeys.mapNotNull { byKey[it] } + current.filterNot { it.key in wanted }
                local.tracks.clear()
                local.tracks += ordered
                return true
            }

            override suspend fun reorderLocalPlaylists(orderedIds: List<String>): Boolean {
                val current = seed.localPlaylists.toList()
                val byId = current.associateBy { it.id }
                val wanted = orderedIds.toSet()
                val ordered = orderedIds.mapNotNull { byId[it] } + current.filterNot { it.id in wanted }
                seed.localPlaylists.clear()
                seed.localPlaylists += ordered
                return true
            }

            override suspend fun createSourcedLocalPlaylist(
                name: String,
                originId: String,
                metadata: Map<String, String>,
                tracks: List<TrackUi>,
            ): PlaylistUi? {
                val cleanName = name.trim()
                val cleanOrigin = originId.trim()
                if (cleanName.isEmpty() || cleanOrigin.isEmpty()) return null
                val created =
                    seed.addLocalPlaylist(
                        name = cleanName,
                        originId = cleanOrigin,
                        metadata = cleanLocalPlaylistMetadata(metadata),
                        tracks = tracks.distinctBy { it.key },
                    )
                return created.toUi()
            }

            override suspend fun replaceLocalPlaylistTracks(
                playlistId: String,
                tracks: List<TrackUi>,
                metadata: Map<String, String>?,
            ): Boolean {
                val local = seed.localPlaylists.firstOrNull { it.id == playlistId } ?: return false
                val replacement = tracks.distinctBy { it.key }
                local.tracks.clear()
                local.tracks += replacement
                if (metadata != null) local.metadata = cleanLocalPlaylistMetadata(metadata)
                if (local.coverUrl == null) local.coverUrl = replacement.firstOrNull()?.coverUrl
                return true
            }

            override suspend fun updateLocalPlaylistMetadata(
                playlistId: String,
                metadata: Map<String, String>,
            ): Boolean {
                val local = seed.localPlaylists.firstOrNull { it.id == playlistId } ?: return false
                local.metadata = cleanLocalPlaylistMetadata(metadata)
                return true
            }

            override suspend fun createOnlinePlaylist(name: String): PlaylistUi? {
                if (!seed.onlineWriteSucceeds) return null
                val clean = name.trim()
                if (clean.isEmpty()) return null
                return seed.addOnlinePlaylist(clean).toUi()
            }

            override suspend fun addTrackToOnlinePlaylist(
                playlistId: Long,
                track: TrackUi,
            ): Boolean {
                if (!seed.onlineWriteSucceeds || track.platformId != "wy") return false
                val playlist = seed.onlinePlaylists.firstOrNull { it.id == playlistId && it.owned } ?: return false
                if (playlist.tracks.none { it.key == track.key }) playlist.tracks += track
                return true
            }

            override suspend fun removeTrackFromOnlinePlaylist(
                playlistId: Long,
                track: TrackUi,
            ): Boolean {
                if (!seed.onlineWriteSucceeds) return false
                val playlist = seed.onlinePlaylists.firstOrNull { it.id == playlistId && it.owned } ?: return false
                return playlist.tracks.removeAll { it.key == track.key }
            }

            override suspend fun reorderOnlinePlaylistTracks(
                playlistId: Long,
                orderedTrackKeys: List<String>,
            ): Boolean {
                if (!seed.onlineWriteSucceeds) return false
                val playlist = seed.onlinePlaylists.firstOrNull { it.id == playlistId && it.owned } ?: return false
                val byKey = playlist.tracks.associateBy { it.key }
                if (orderedTrackKeys.size != playlist.tracks.size || orderedTrackKeys.any { it !in byKey }) return false
                val ordered = orderedTrackKeys.map { byKey.getValue(it) }
                playlist.tracks.clear()
                playlist.tracks += ordered
                return true
            }

            override fun hasLocalPermission() = false

            override suspend fun requestLocalPermission() = false

            override suspend fun downloadQualities(tracks: List<TrackUi>): List<DownloadQualityUi> =
                defaultDownloadQualities(tracks.firstOrNull()?.durationMs ?: 0L)

            override fun download(
                tracks: List<TrackUi>,
                qualityLevel: String?,
            ) {
                seed.downloadRequests.add(tracks.map { it.key } to qualityLevel)
            }

            override suspend fun deleteDownload(track: TrackUi): Boolean = seed.removedDownloadedKeys.add(track.key)
        }

    val lyrics =
        object : LyricsPort {
            override suspend fun lyrics(track: TrackUi): LyricsUi =
                LyricsUi(
                    trackKey = track.key,
                    lines =
                        listOf(
                            LyricLineUi(0, "（示例歌词，仅用于版式预览）", translation = "示例译文：仅用于版式预览"),
                            LyricLineUi(8_000, "${track.title}，沿着灯光慢慢展开", translation = "沿着灯光慢慢展开，直到下一站"),
                            LyricLineUi(16_000, "把今天的声音留在站台", translation = "把今天的声音留在站台"),
                            LyricLineUi(24_000, "下一段旋律会准时到来", translation = "下一段旋律会准时到来"),
                            LyricLineUi(32_000, "我们在回声里认出彼此", translation = "我们在回声里认出彼此"),
                        ),
                )

            override suspend fun comments(track: TrackUi): List<CommentUi> =
                listOf(
                    CommentUi(1, "示例听众", content = "这一页的版式和状态用于预览。", liked = 12, time = "刚刚"),
                    CommentUi(2, "另一位听众", content = "实际内容来自现有音乐服务。", liked = 3, time = "今天"),
                )

            override fun sharePoster(
                track: TrackUi,
                line: String?,
                translation: String?,
            ) = Unit
        }

    var fakeCommentId = 100L
    val fakeComments =
        mutableStateListOf(
            CommentUi(
                id = 1,
                userId = 1L,
                user = "示例听众",
                content = "这一页的版式和状态用于预览。",
                liked = 12,
                time = "刚刚",
                likedByMe = false,
                replyCount = 1,
            ),
            CommentUi(2, "另一位听众", content = "实际内容来自现有音乐服务。", liked = 3, time = "今天"),
        )
    val comments =
        object : CommentsPort {
            override val isLoggedIn: Boolean = true

            override val currentUserId: Long = 1L

            override suspend fun page(
                track: TrackUi,
                offset: Int,
                limit: Int,
            ): CommentPageUi {
                if (offset > 0) return CommentPageUi(total = fakeComments.size)
                return CommentPageUi(
                    total = fakeComments.size,
                    comments = fakeComments.toList(),
                    hotComments = fakeComments.take(1),
                )
            }

            override suspend fun replies(
                track: TrackUi,
                parentId: Long,
                offset: Int,
                limit: Int,
            ): CommentPageUi =
                CommentPageUi(
                    total = 1,
                    comments =
                        listOf(
                            CommentUi(
                                id = 900,
                                user = "回复示例",
                                content = "这是楼中楼回复。",
                                liked = 2,
                                time = "1 小时前",
                                replyToUser = "示例听众",
                            ),
                        ),
                )

            override suspend fun like(
                track: TrackUi,
                commentId: Long,
                like: Boolean,
            ): CommentActionResultUi {
                val index = fakeComments.indexOfFirst { it.id == commentId }
                if (index >= 0) {
                    val item = fakeComments[index]
                    val next = item.copy(likedByMe = like, liked = (item.liked + if (like) 1 else -1).coerceAtLeast(0))
                    fakeComments[index] = next
                    return CommentActionResultUi(ok = true, comment = next)
                }
                return CommentActionResultUi(ok = false, message = "评论不存在")
            }

            override suspend fun post(
                track: TrackUi,
                content: String,
                replyTo: CommentUi?,
            ): CommentActionResultUi {
                if (content.isBlank()) return CommentActionResultUi(ok = false, message = "评论不能为空")
                val item =
                    CommentUi(
                        id = fakeCommentId++,
                        user = "我",
                        content = content.trim(),
                        time = "刚刚",
                        replyToUser = replyTo?.user,
                        replyToContent = replyTo?.content,
                    )
                if (replyTo == null) fakeComments.add(0, item)
                return CommentActionResultUi(ok = true, comment = item)
            }

            override suspend fun delete(
                track: TrackUi,
                commentId: Long,
            ): CommentActionResultUi {
                fakeComments.removeAll { it.id == commentId }
                return CommentActionResultUi(ok = true)
            }
        }

    val accounts =
        object : AccountsPort {
            override suspend fun createQr(platformId: String): QrStartUi = QrStartUi(key = "preview", bitmap = null, error = "预览模式不提供真实登录")

            override suspend fun pollQr(
                platformId: String,
                key: String,
            ): QrPollUi = QrPollUi(QrStateUi.Failed, "预览模式不提供真实登录")

            override fun logout(platformId: String) = Unit

            override suspend fun stats(): StatsUi =
                StatsUi(
                    totalPlays = 1280,
                    todayMinutes = 36,
                    weekMinutes = 410,
                    streakDays = 6,
                    topSongs =
                        listOf(
                            StatRowUi("夜航信号", "林间电台", 28),
                            StatRowUi("慢速环线", "北岸合成器", 21),
                            StatRowUi("雨停之前", "白昼旅馆", 17),
                        ),
                    topArtists =
                        listOf(
                            StatRowUi("林间电台", "", 58),
                            StatRowUi("白昼旅馆", "", 42),
                            StatRowUi("北岸合成器", "", 37),
                        ),
                    hourly = List(24) { hour -> if (hour in 7..23) ((hour * 37) % 11) else 0 },
                    note = "示例统计",
                )

            override suspend fun profile(): ProfileUi? = null
        }

    val settings =
        object : SettingsPort {
            override val preferences: StateFlow<UiPreferences> = seed.preferences.asStateFlow()

            override fun setThemeMode(mode: ThemeModeUi) {
                seed.preferences.value = seed.preferences.value.copy(themeMode = mode)
            }

            override fun setDynamicColor(enabled: Boolean) {
                seed.preferences.value = seed.preferences.value.copy(dynamicColor = enabled)
            }

            override fun setCoverColorMode(mode: CoverColorModeUi) {
                seed.preferences.value = seed.preferences.value.copy(coverColorMode = mode)
            }

            override fun setMotionMode(mode: MotionModeUi) {
                seed.preferences.value = seed.preferences.value.copy(motionMode = mode)
            }

            override fun setPlayerCoverShape(shapeId: String) {
                seed.preferences.value = seed.preferences.value.copy(playerCoverShape = shapeId)
            }

            override fun setPlaylistCoverShapes(shapes: Map<String, String>) {
                seed.preferences.value = seed.preferences.value.copy(playlistCoverShapes = shapes)
            }

            override fun setLyricsImmersive(enabled: Boolean) {
                seed.preferences.value = seed.preferences.value.copy(lyricsImmersive = enabled)
            }

            override fun setHeartPageHeroPlaylistKeys(keys: List<String>) {
                seed.preferences.value = seed.preferences.value.copy(heartPageHeroPlaylistKeys = keys)
            }

            override fun setHeartPageHeroSelectedId(heroId: String) {
                seed.preferences.value = seed.preferences.value.copy(heartPageHeroSelectedId = heroId)
            }

            override fun setLyricFont(sizeSp: Float) {
                seed.preferences.value = seed.preferences.value.copy(lyricFont = sizeSp)
            }

            override fun setShowMiniLyrics(enabled: Boolean) {
                seed.preferences.value = seed.preferences.value.copy(showMiniLyrics = enabled)
            }

            override fun setShowTranslation(enabled: Boolean) {
                seed.preferences.value = seed.preferences.value.copy(showTranslation = enabled)
            }

            override fun setWordByWord(enabled: Boolean) {
                seed.preferences.value = seed.preferences.value.copy(wordByWord = enabled)
            }

            override fun setWeekGoal(minutes: Int) {
                seed.preferences.value = seed.preferences.value.copy(weekGoalMinutes = minutes)
            }

            override fun setWifiQuality(level: String) {
                seed.preferences.value = seed.preferences.value.copy(wifiQuality = level)
            }

            override fun setMobileQuality(level: String) {
                seed.preferences.value = seed.preferences.value.copy(mobileQuality = level)
            }

            override fun setPrefetchNext(enabled: Boolean) {
                seed.preferences.value = seed.preferences.value.copy(prefetchNext = enabled)
            }

            override fun setWaitForCache(enabled: Boolean) {
                seed.preferences.value = seed.preferences.value.copy(waitForCache = enabled)
            }

            override fun setAudioCacheLimit(mb: Int) {
                seed.preferences.value = seed.preferences.value.copy(audioCacheLimitMb = mb)
            }

            override suspend fun cacheInfo(): CacheUi =
                CacheUi(dataBytes = 18_400_000, imageBytes = 42_800_000, audioBytes = 268_400_000, songCount = 24)

            override suspend fun clearCache(scope: CacheScopeUi) = Unit

            override suspend fun fullSelfCheck(): List<SelfCheckRowUi> =
                listOf(
                    SelfCheckRowUi("播放内核", "Media3 已就绪", 0, "播放"),
                    SelfCheckRowUi("网络", "当前使用示例端口", 1, "连接"),
                )

            override suspend fun selfRepair(): List<SelfCheckRowUi> = fullSelfCheck()

            override fun appVersion(): String = "preview"
        }

    val scripts =
        object : ScriptsPort {
            override val scripts: StateFlow<List<ScriptUi>> = seed.scripts.asStateFlow()

            override val catalogCommit: String = "demo123"

            override val catalogSources: List<ScriptSourceUi> =
                listOf(
                    ScriptSourceUi(
                        id = "demo-source",
                        name = "DemoSource",
                        url = "https://example.com/demo-source.js",
                        sha256 = "demo",
                    ),
                )

            override fun openFilePicker() {
                seed.scriptPickerOpened++
            }

            override fun setEnabled(
                id: String,
                enabled: Boolean,
            ) {
                seed.scripts.value =
                    seed.scripts.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
            }

            override fun remove(id: String) {
                seed.scripts.value = seed.scripts.value.filterNot { it.id == id }
            }

            override fun loadSample() {
                val sample =
                    ScriptUi(
                        id = "sample",
                        name = "示例音源",
                        version = "1.0.0",
                        description = "内置示例脚本",
                        enabled = true,
                    )
                seed.scripts.value = seed.scripts.value.filterNot { it.id == sample.id } + sample
            }

            override suspend fun importFromUrl(
                url: String,
                catalogId: String,
                expectedSha256: String,
            ): ScriptUi? {
                if (!url.startsWith("https://") || url.contains("fail")) return null
                val existing =
                    seed.scripts.value.firstOrNull {
                        (catalogId.isNotBlank() && it.catalogId == catalogId) || it.sourceUrl == url
                    }
                val fallbackName =
                    catalogId.ifBlank {
                        url
                            .substringAfterLast('/')
                            .substringBefore('?')
                            .removeSuffix(".js")
                            .ifBlank { "remote" }
                    }
                val info =
                    ScriptUi(
                        id = existing?.id ?: "script-${seed.scripts.value.size + 1}",
                        name = existing?.name ?: fallbackName.replaceFirstChar { it.uppercase() },
                        version = "1.0.0",
                        description = "通过链接导入的示例脚本",
                        enabled = existing?.enabled ?: false,
                        catalogId = catalogId,
                        sourceUrl = url,
                    )
                seed.scripts.value =
                    seed.scripts.value.filterNot {
                        it.id == info.id || it.name == info.name || (catalogId.isNotBlank() && it.catalogId == catalogId)
                    } + info
                return info
            }
        }

    val artwork =
        object : ArtworkPort {
            override suspend fun image(
                url: String,
                maxEdge: Int,
            ): ImageBitmap? = null

            override suspend fun palette(url: String): List<Int>? = null
        }

    val update =
        object : AppUpdatePort {
            override val state: StateFlow<AppUpdateStateUi> = seed.updateState

            override suspend fun checkForUpdate(): AppUpdateCheckResultUi {
                seed.updateCheckCalls++
                val result = seed.updateCheckResult
                seed.updateState.value =
                    when (result) {
                        is AppUpdateCheckResultUi.Available -> {
                            seed.updateState.value.copy(available = result.info, error = null)
                        }

                        else -> {
                            seed.updateState.value.copy(available = null)
                        }
                    }
                return result
            }

            override fun downloadAndInstall(info: AppUpdateInfoUi) {
                seed.updateDownloadRequests += info
                seed.updateState.value =
                    seed.updateState.value.copy(
                        available = info,
                        downloading = true,
                        downloadedBytes = 0L,
                        totalBytes = info.sizeBytes,
                        installRequested = false,
                        error = null,
                    )
            }

            override fun requestInstall() {
                seed.updateInstallRequests++
            }

            override fun onHostResume() {
                seed.updateHostResumeCalls++
            }
        }

    return MusicPorts(
        player = player,
        catalog = catalog,
        library = library,
        lyrics = lyrics,
        comments = comments,
        accounts = accounts,
        settings = settings,
        scripts = scripts,
        artwork = artwork,
        update = update,
        imports =
            object : ImportFlowPort, InteractiveImportFlowPort {
                override suspend fun runImportFlow(
                    request: ImportFlowRequest,
                    onUpdate: (ImportFlowUpdate) -> Unit,
                ): ImportFlowResult = seed.importFlow.runImportFlow(request, onUpdate)

                override fun flowSpecFor(request: ImportFlowRequest): ImportFlowSpec? =
                    (seed.importFlow as? InteractiveImportFlowPort)?.flowSpecFor(request)

                override suspend fun inspectInput(
                    request: ImportFlowRequest,
                    text: String,
                ): ImportInputRecognitionUi =
                    (seed.importFlow as? InteractiveImportFlowPort)?.inspectInput(request, text)
                        ?: ImportInputRecognitionUi()

                override suspend fun saveImportResult(request: ImportSaveRequestUi): ImportFlowResult =
                    (seed.importFlow as? InteractiveImportFlowPort)?.saveImportResult(request)
                        ?: ImportFlowResult(
                            phase = ImportFlowPhaseUi.Failed,
                            message = "当前版本不支持保存导入结果",
                        )
            },
    )
}

private fun cleanLocalPlaylistMetadata(metadata: Map<String, String>): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    metadata.forEach { (key, value) ->
        val cleanKey = key.trim()
        val cleanValue = value.trim()
        if (cleanKey.isNotEmpty() && cleanValue.isNotEmpty()) out[cleanKey] = cleanValue
    }
    return out
}
