package com.asmusic.expressive.ui.port

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * 歌曲命中的非网易云来源（跨平台聚合搜索合并后的平台集合）。
 * 只由宿主映射层根据平台元数据填写，Expressive UI 不硬编码平台名称。
 */
@Immutable
data class TrackSourceUi(
    val platformId: String,
    val label: String,
)

/** 不提供评论能力的平台 id（与宿主 MusicPlatform 的 id 对齐）；只在端口能力属性里集中维护。 */
private val COMMENT_UNSUPPORTED_PLATFORM_IDS = setOf("tx", "qq", "kg", "kugou")

@Immutable
data class TrackUi(
    val key: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val platformId: String = "",
    val platformLabel: String = "",
    val albumId: Long = 0L,
    val artistId: Long = 0L,
    val isLocal: Boolean = false,
    val downloaded: Boolean = false,
    /** 本地歌曲的文件当前不可读取（授权撤销、存储移除或文件不存在）；界面显示“文件不可用”。 */
    val unavailable: Boolean = false,
    /** 当前歌曲平台来源展示名；仅第三方（QQ 音乐 / 酷狗音乐）由映射层填写，播放页只展示当前变体来源。 */
    val sourceLabel: String = "",
    /** 跨平台合并命中的非网易云来源集合，用于数据驱动的来源 badge。 */
    val sources: List<TrackSourceUi> = emptyList(),
    /** 专辑的平台字符串 ID（QQ albummid / 酷狗 AlbumID；网易云回退数字 albumId）。 */
    val albumSourceId: String = "",
    /** 歌手的平台字符串 ID（QQ singer.mid / 酷狗 SingerId；网易云回退数字 artistId）。 */
    val artistSourceId: String = "",
    /** 平台私有附加 ID（QQ songid / 酷狗 MixSongID），用于重新还原歌曲时保留。 */
    val platformExtra: String = "",
    /** 本地标签扩展字段（曲目/碟号用于目录内排序，其余供歌曲信息按需展示）。 */
    val trackNo: Int = 0,
    val trackTotal: Int = 0,
    val discNo: Int = 0,
    val discTotal: Int = 0,
    val albumArtist: String = "",
    val year: Int = 0,
    val composer: String = "",
    val lyricist: String = "",
    val hasEmbeddedArtwork: Boolean = false,
    val hasEmbeddedLyrics: Boolean = false,
    /**
     * 本地标签外部编辑能力：仅本地扫描且文件可写的歌曲为 true；
     * 在线歌曲、软件内下载（含历史本地化下载）与只读文件夹歌曲保持 false，动作菜单据此显隐。
     */
    val canEditLocalTags: Boolean = false,
) {
    /**
     * 评论区能力：QQ 音乐 / 酷狗上游不提供评论，界面不显示入口且数据层不发起请求；
     * 网易云与本地歌曲保持既有行为。动作显隐统一读取该能力，不在工具栏写平台分支。
     */
    val supportsComments: Boolean
        get() = platformId.trim().lowercase() !in COMMENT_UNSUPPORTED_PLATFORM_IDS
    val durationText: String
        get() {
            val total = (durationMs / 1000).coerceAtLeast(0)
            val minutes = total / 60
            val seconds = total % 60
            return "$minutes:${seconds.toString().padStart(2, '0')}"
        }
}

/** One selectable download quality tier shown in the download-quality sheet. */
@Immutable
data class DownloadQualityUi(
    val level: String,
    val label: String,
    val shortLabel: String = "",
    /** e.g. "320 kbps · 约 8.4 MB" or "需要会员". */
    val detail: String = "",
    val available: Boolean = true,
)

/**
 * Fallback tiers used when a song's real availability cannot be queried (other platforms,
 * offline, or batches mixing several songs). Levels match the AudioQuality protocol levels.
 */
fun defaultDownloadQualities(durationMs: Long = 0L): List<DownloadQualityUi> {
    val tiers =
        listOf(
            Triple("hires", "Hi-Res", "HR") to 1600,
            Triple("lossless", "无损", "SQ") to 900,
            Triple("exhigh", "极高", "320K") to 320,
            Triple("standard", "标准", "128K") to 128,
        )
    return tiers.map { (tier, kbps) ->
        val (level, label, short) = tier
        DownloadQualityUi(
            level = level,
            label = label,
            shortLabel = short,
            detail = listOf("$kbps kbps", estimatedSizeText(durationMs, kbps)).filter { it.isNotBlank() }.joinToString(" · "),
            available = true,
        )
    }
}

private fun estimatedSizeText(
    durationMs: Long,
    kbps: Int,
): String {
    if (durationMs <= 0L) return ""
    val bytes = durationMs / 1000.0 * kbps * 1000.0 / 8.0
    return "约 " + String.format(java.util.Locale.ROOT, "%.1f", bytes / (1024.0 * 1024.0)) + " MB"
}

enum class PlaylistKindUi {
    Playlist,
    Album,
    Artist,
    NewRelease,
    Chart,
    Liked,
    Local,
    Daily,
    Heart,
}

@Immutable
data class PlaylistUi(
    val id: Long,
    val title: String,
    val subtitle: String = "",
    val coverUrl: String? = null,
    val songCount: Int = 0,
    val kind: PlaylistKindUi = PlaylistKindUi.Playlist,
    val stableKey: String = "playlist:$id",
    val platformId: String = "wy",
    val sourceId: String = "",
    /**
     * 来源标识：本地歌单为 manual / folder / imported，在线歌单为 online；空表示未声明。
     * 界面只把该值交给注册表查询来源能力，不直接判断字符串。
     */
    val originId: String = "",
    /** 来源自定义元数据（文件夹 URI、导入链接等）；界面不解析，只传递给对应来源能力贡献者。 */
    val metadata: Map<String, String> = emptyMap(),
    /** 来源能力集合（如重扫、重新授权、联网适配）；由来源映射填写，界面只据此向注册表查询动作。 */
    val capabilities: Set<String> = emptySet(),
    /** 跨平台专辑等第三方的来源展示名；由映射层填写，网易云 / 本地为空。 */
    val sourceLabels: List<String> = emptyList(),
    /** 平台展示名；用于 BadgeSubject 的数据回填。 */
    val platformLabel: String = "",
    /** 当前账号是否已收藏（订阅）这张在线歌单；详情加载后以云端状态刷新。 */
    val subscribed: Boolean = false,
)

@Immutable
data class ArtistUi(
    val id: Long,
    val name: String,
    val subtitle: String = "",
    val avatarUrl: String? = null,
    val platformLabel: String = "",
    val stableKey: String = "artist:$id",
    val platformId: String = "wy",
    val sourceId: String = "",
)

@Immutable
data class TodayUi(
    val daily: List<TrackUi> = emptyList(),
    val heartPool: List<TrackUi> = emptyList(),
    val playlists: List<PlaylistUi> = emptyList(),
    val newReleases: List<PlaylistUi> = emptyList(),
    val note: String = "",
    val dailyPlaylist: PlaylistUi? = null,
    val heartPlaylist: PlaylistUi? = null,
    val hotPlaylists: List<PlaylistUi> = emptyList(),
    val newAlbums: List<PlaylistUi> = emptyList(),
    val charts: List<PlaylistUi> = emptyList(),
)

@Immutable
data class SearchUiResult(
    val songs: List<TrackUi> = emptyList(),
    val albums: List<PlaylistUi> = emptyList(),
    val artists: List<ArtistUi> = emptyList(),
    val warnings: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

@Immutable
data class PageData<T>(
    val value: T,
    val warning: String? = null,
)

@Immutable
data class DetailUi(
    val title: String,
    val subtitle: String = "",
    val coverUrl: String? = null,
    val description: String = "",
    val tracks: List<TrackUi> = emptyList(),
    val warning: String? = null,
    /** 在线歌单详情的云端收藏（订阅）状态；非订阅动作歌单或未取到时为 null。 */
    val playlistSubscribed: Boolean? = null,
)

@Immutable
data class LyricWordUi(
    val timeMs: Long,
    val durationMs: Long,
    val text: String,
)

@Immutable
data class LyricLineUi(
    val timeMs: Long,
    val text: String,
    val translation: String? = null,
    /** Karaoke timings when the source (Netease yrc / Kugou KRC) provides them. */
    val words: List<LyricWordUi> = emptyList(),
)

@Immutable
data class LyricsUi(
    val trackKey: String,
    val lines: List<LyricLineUi> = emptyList(),
    val message: String? = null,
)

@Immutable
data class CommentUi(
    val id: Long,
    val user: String,
    val avatarUrl: String? = null,
    val content: String,
    val liked: Int = 0,
    val time: String = "",
    val userId: Long = 0L,
    val likedByMe: Boolean = false,
    val timeMs: Long = 0L,
    val replyCount: Int = 0,
    val replyToUser: String? = null,
    val replyToContent: String? = null,
)

@Immutable
data class CommentPageUi(
    val total: Int = 0,
    val comments: List<CommentUi> = emptyList(),
    val hotComments: List<CommentUi> = emptyList(),
    val hasMore: Boolean = false,
    val warning: String? = null,
)

@Immutable
data class CommentActionResultUi(
    val ok: Boolean = false,
    val message: String? = null,
    val comment: CommentUi? = null,
)

enum class PlayModeUi(
    val label: String,
) {
    Sequential("顺序播放"),
    LoopAll("列表循环"),
    RepeatOne("单曲循环"),
    Shuffle("随机播放"),
    ;

    fun next(): PlayModeUi = entries[(ordinal + 1) % entries.size]
}

@Immutable
data class AccountUi(
    val platformId: String,
    val label: String,
    val loggedIn: Boolean = false,
    val nickname: String? = null,
    val avatarUrl: String? = null,
)

@Immutable
data class PlayerUiState(
    val current: TrackUi? = null,
    val isPlaying: Boolean = false,
    val isLiked: Boolean = false,
    val queue: List<TrackUi> = emptyList(),
    val queueIndex: Int = 0,
    val playMode: PlayModeUi = PlayModeUi.LoopAll,
    val loggedIn: Boolean = false,
    val nickname: String? = null,
    val avatarUrl: String? = null,
    val accounts: List<AccountUi> = emptyList(),
    val downloadedKeys: Set<String> = emptySet(),
    val motionReduced: Boolean = false,
    val heartMode: Boolean = false,
)

@Immutable
data class PlaybackProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
)

/** One ~30ms analysis window of the currently playing audio, normalised to 0..1 per band. */
@Immutable
data class AudioEnergyFrame(
    val level: Float = 0f,
    val bass: Float = 0f,
    val mid: Float = 0f,
    val treble: Float = 0f,
    val timestampNanos: Long = 0L,
) {
    val isSilent: Boolean get() = level <= 0.01f
}

/**
 * Read-only tap of decoded playback audio. Implementations must be cheap and allocation-free to
 * call from the UI frame loop; the platform adapter publishes the latest window into a volatile
 * snapshot, while previews/tests can leave the default silent implementation in place.
 */
fun interface AudioReactivePort {
    fun sample(): AudioEnergyFrame

    companion object {
        val Silent: AudioReactivePort = AudioReactivePort { AudioEnergyFrame() }
    }
}

enum class ThemeModeUi(
    val label: String,
) {
    System("跟随系统"),
    Light("浅色"),
    Dark("深色"),
}

enum class MotionModeUi(
    val label: String,
) {
    System("跟随系统"),
    Full("完整动效"),
    Reduced("减少动态"),
}

enum class CoverColorModeUi(
    val label: String,
) {
    Off("关闭"),
    Global("全局"),
    PlayerOnly("仅播放页"),
}

@Immutable
data class UiPreferences(
    val themeMode: ThemeModeUi = ThemeModeUi.System,
    val dynamicColor: Boolean = false,
    val coverColorMode: CoverColorModeUi = CoverColorModeUi.Off,
    val motionMode: MotionModeUi = MotionModeUi.Full,
    val lyricFont: Float = 23f,
    val showMiniLyrics: Boolean = false,
    val showTranslation: Boolean = true,
    val wordByWord: Boolean = true,
    val weekGoalMinutes: Int = 700,
    val wifiQuality: String = "exhigh",
    val mobileQuality: String = "exhigh",
    val prefetchNext: Boolean = true,
    val waitForCache: Boolean = true,
    val audioCacheLimitMb: Int = 1024,
    val searchHistory: List<String> = emptyList(),
    /** Selected player artwork shape id; "auto" follows the per-track shape. */
    val playerCoverShape: String = "auto",
    /**
     * 用户为歌单自定义的封面轮廓：`PlaylistUi.stableKey -> PlaylistCoverShapeOption.id`。
     * 只保存非默认选项；缺少 key 时跟随歌单默认形状。
     */
    val playlistCoverShapes: Map<String, String> = emptyMap(),
    /** Remember the last lyrics presentation (false = normal, true = immersive). */
    val lyricsImmersive: Boolean = false,
    /**
     * 心动页 hero 条里用户添加的歌单模块，按 [PlaylistUi.stableKey] 保存，顺序即展示顺序。
     * 支持本地歌单（手动 / 文件夹 / 导入）与在线个人歌单；删除歌单后对应 key 会被忽略。
     */
    val heartPageHeroPlaylistKeys: List<String> = emptyList(),
    /**
     * 心动页 hero 条当前选中的 hero：心动模式为 "heart"，歌单模块为 `PlaylistUi.stableKey` 推出的 hero id。
     * 关闭/重开页面与转屏后据此恢复上次停留的 hero。
     */
    val heartPageHeroSelectedId: String = HEART_PAGE_DEFAULT_HERO_ID,
)

const val HEART_PAGE_DEFAULT_HERO_ID: String = "heart"

@Immutable
data class CacheUi(
    val dataBytes: Long = 0L,
    val imageBytes: Long = 0L,
    val audioBytes: Long = 0L,
    val songCount: Int = 0,
) {
    val totalBytes: Long get() = dataBytes + imageBytes + audioBytes
}

enum class CacheScopeUi {
    All,
    Data,
    Images,
    Audio,
}

@Immutable
data class StatRowUi(
    val name: String,
    val subtitle: String = "",
    val value: Int,
)

@Immutable
data class StatsUi(
    val totalPlays: Int = 0,
    val todayMinutes: Int = 0,
    val weekMinutes: Int = 0,
    val streakDays: Int = 0,
    val topSongs: List<StatRowUi> = emptyList(),
    val topArtists: List<StatRowUi> = emptyList(),
    val hourly: List<Int> = List(24) { 0 },
    val note: String = "",
)

@Immutable
data class ProfileUi(
    val nickname: String,
    val avatarUrl: String? = null,
    val vip: Boolean = false,
)

enum class QrStateUi {
    Waiting,
    Scanned,
    Confirmed,
    Expired,
    Failed,
}

@Immutable
data class QrStartUi(
    val key: String,
    val bitmap: ImageBitmap?,
    val error: String? = null,
)

@Immutable
data class QrPollUi(
    val state: QrStateUi,
    val message: String,
    val nickname: String? = null,
)

@Immutable
data class SelfCheckRowUi(
    val label: String,
    val detail: String,
    val level: Int,
    val group: String = "",
)

@Immutable
data class ScriptUi(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val enabled: Boolean,
    val catalogId: String = "",
    val sourceUrl: String = "",
)

@Immutable
data class ScriptSourceUi(
    val id: String,
    val name: String,
    val url: String,
    val sha256: String,
)

interface PlayerPort {
    val session: StateFlow<PlayerUiState>
    val progress: StateFlow<PlaybackProgress>

    fun play(
        tracks: List<TrackUi>,
        startKey: String,
    )

    fun toggle()

    fun next()

    fun previous()

    fun seekTo(positionMs: Long)

    fun playQueueIndex(index: Int)

    fun moveQueueItem(
        from: Int,
        to: Int,
    )

    fun setPlayMode(mode: PlayModeUi)

    suspend fun setLiked(
        track: TrackUi,
        like: Boolean,
    ): Boolean

    fun setPlaybackQuality(level: String?)

    fun enterHeartMode(fromHome: Boolean)

    fun exitHeartMode()

    fun sendAppToBack()
}

interface CatalogPort {
    suspend fun today(): TodayUi

    suspend fun newReleases(): List<PlaylistUi>

    suspend fun newAlbums(
        offset: Int = 0,
        limit: Int = 12,
    ): List<PlaylistUi>

    suspend fun hotPlaylists(
        offset: Int = 0,
        limit: Int = 12,
    ): List<PlaylistUi> = emptyList()

    suspend fun charts(): List<PlaylistUi>

    /** 分类歌单广场（发现页）：按分类与偏移分页。 */
    suspend fun playlistSquare(
        category: String,
        offset: Int,
        limit: Int = 20,
    ): List<PlaylistUi> = emptyList()

    suspend fun search(query: String): SearchUiResult

    suspend fun playlistDetail(playlist: PlaylistUi): DetailUi

    suspend fun albumDetail(album: PlaylistUi): DetailUi

    suspend fun artistDetail(artist: ArtistUi): DetailUi

    suspend fun artistAlbums(artist: ArtistUi): List<PlaylistUi>

    fun searchHistory(): List<String>

    fun recordSearch(query: String)

    fun removeSearchHistory(query: String)

    fun clearSearchHistory()

    /** 非本人创建的网易云歌单：收藏 / 取消收藏并同步云端。 */
    suspend fun setPlaylistSubscribed(
        playlistId: Long,
        subscribe: Boolean,
    ): Boolean = false
}

@Immutable
data class LocalFolderCrumbUi(
    /** `null` 指向入口根页；单存储卷时即该卷根目录。 */
    val id: String? = null,
    val label: String,
)

@Immutable
data class LocalFolderEntryUi(
    val id: String,
    val name: String,
    val songCount: Int,
)

/**
 * 本地音乐目录页快照。只包含通往歌曲的目录路径；[folders] 是当前层的子目录，
 * [tracks] 是当前目录直属歌曲，[allTracks] 用于“播放全部”。
 */
@Immutable
data class LocalFolderPageUi(
    val id: String? = null,
    val title: String = "",
    val breadcrumbs: List<LocalFolderCrumbUi> = emptyList(),
    val folders: List<LocalFolderEntryUi> = emptyList(),
    val tracks: List<TrackUi> = emptyList(),
    val allTracks: List<TrackUi> = emptyList(),
    val totalSongCount: Int = 0,
)

interface LibraryPort {
    suspend fun personalPlaylists(): List<PlaylistUi>

    /** 网易云「我喜欢的音乐」歌单描述（含云端歌单 id 与可编辑能力）；未登录或不可用返回 null。 */
    suspend fun likedPlaylist(): PlaylistUi? = null

    suspend fun localPlaylists(): List<PlaylistUi>

    suspend fun localTracks(): List<TrackUi>

    /** 本地音乐目录页；[folderId] 为 `null` 时返回入口根页。目录树只保留有歌曲的路径。 */
    suspend fun localFolder(folderId: String? = null): LocalFolderPageUi = LocalFolderPageUi()

    /** 显式刷新本地库前使宿主侧目录缓存失效。 */
    fun invalidateLocalCache() = Unit

    suspend fun downloadedTracks(): List<TrackUi>

    suspend fun recentTracks(): List<TrackUi>

    suspend fun likedTracks(): List<TrackUi>

    suspend fun localPlaylistTracks(playlist: PlaylistUi): DetailUi

    fun hasLocalPermission(): Boolean

    suspend fun requestLocalPermission(): Boolean

    /** Quality choices for the download sheet; single tracks report real availability. */
    suspend fun downloadQualities(tracks: List<TrackUi>): List<DownloadQualityUi> = defaultDownloadQualities()

    /** Queues [tracks] for offline download at [qualityLevel] (null follows the default quality). */
    fun download(
        tracks: List<TrackUi>,
        qualityLevel: String? = null,
    )

    /** Deletes one completed download; returns true when the file and index entry are gone. */
    suspend fun deleteDownload(track: TrackUi): Boolean = false

    // region 本地歌单管理（Task 1）：不支持本地歌单的端口保留默认空实现。

    /** 新建手动本地歌单；名称为空或不受支持时返回 null。 */
    suspend fun createLocalPlaylist(name: String): PlaylistUi? = null

    /** 重命名本地歌单（[playlistId] 为本地歌单 id，即 `PlaylistUi.sourceId`）；同名、空名或写盘失败返回 false。 */
    suspend fun renameLocalPlaylist(
        playlistId: String,
        name: String,
    ): Boolean = false

    /** 删除本地歌单（只删歌单，不删歌曲文件）；失败或不存在时返回 false。 */
    suspend fun deleteLocalPlaylist(playlistId: String): Boolean = false

    /** 把歌曲加入本地歌单；已在歌单里的歌曲自动跳过。 */
    suspend fun addTracksToLocalPlaylist(
        playlistId: String,
        tracks: List<TrackUi>,
    ): Boolean = false

    /** 从本地歌单移除歌曲（按 [TrackUi.key] 匹配）；只影响歌单，不删除下载或本地文件。 */
    suspend fun removeTracksFromLocalPlaylist(
        playlistId: String,
        trackKeys: Set<String>,
    ): Boolean = false

    /** 重排本地歌单内歌曲；[orderedTrackKeys] 未列出的歌曲保持原相对顺序排在最后。 */
    suspend fun reorderLocalPlaylistTracks(
        playlistId: String,
        orderedTrackKeys: List<String>,
    ): Boolean = false

    /** 重排本地歌单顺序；[orderedIds] 未列出的歌单保持原相对顺序排在最后，不受支持或写盘失败返回 false。 */
    suspend fun reorderLocalPlaylists(orderedIds: List<String>): Boolean = false

    /** 创建带来源的本地歌单（文件夹、导入等）；名称为空、来源为空或不受支持时返回 null。 */
    suspend fun createSourcedLocalPlaylist(
        name: String,
        originId: String,
        metadata: Map<String, String>,
        tracks: List<TrackUi>,
    ): PlaylistUi? = null

    /** 整体替换本地歌单歌曲（重扫用），顺序即 [tracks] 顺序；[metadata] 非空时同时替换来源元数据。 */
    suspend fun replaceLocalPlaylistTracks(
        playlistId: String,
        tracks: List<TrackUi>,
        metadata: Map<String, String>? = null,
    ): Boolean = false

    /** 只更新本地歌单来源元数据（授权失效、扫描统计等）；不修改歌曲或顺序。 */
    suspend fun updateLocalPlaylistMetadata(
        playlistId: String,
        metadata: Map<String, String>,
    ): Boolean = false
    // endregion

    // region 在线个人歌单管理（本人创建的网易云歌单，真实同步云端）

    /** 新建本人创建的网易云歌单；未登录 / 失败返回 null。 */
    suspend fun createOnlinePlaylist(name: String): PlaylistUi? = null

    /** 把一首网易云歌曲加入本人创建的在线歌单并同步云端。 */
    suspend fun addTrackToOnlinePlaylist(
        playlistId: Long,
        track: TrackUi,
    ): Boolean = false

    /** 从本人创建的在线歌单移除一首歌曲并同步云端。 */
    suspend fun removeTrackFromOnlinePlaylist(
        playlistId: Long,
        track: TrackUi,
    ): Boolean = false

    /** 重排本人创建的在线歌单内歌曲并同步云端；[orderedTrackKeys] 按新顺序列出当前已加载曲目。 */
    suspend fun reorderOnlinePlaylistTracks(
        playlistId: Long,
        orderedTrackKeys: List<String>,
    ): Boolean = false
    // endregion
}

interface LyricsPort {
    suspend fun lyrics(track: TrackUi): LyricsUi

    suspend fun comments(track: TrackUi): List<CommentUi>

    fun sharePoster(
        track: TrackUi,
        line: String?,
        translation: String?,
    )
}

interface CommentsPort {
    /** Whether the NetEase session is logged in (required for like/reply/post/delete). */
    val isLoggedIn: Boolean
        get() = false

    /** Logged-in NetEase user id, used to show the delete action on own comments. */
    val currentUserId: Long
        get() = 0L

    suspend fun page(
        track: TrackUi,
        offset: Int,
        limit: Int = 20,
    ): CommentPageUi

    suspend fun replies(
        track: TrackUi,
        parentId: Long,
        offset: Int = 0,
        limit: Int = 20,
    ): CommentPageUi

    suspend fun like(
        track: TrackUi,
        commentId: Long,
        like: Boolean,
    ): CommentActionResultUi

    suspend fun post(
        track: TrackUi,
        content: String,
        replyTo: CommentUi? = null,
    ): CommentActionResultUi

    suspend fun delete(
        track: TrackUi,
        commentId: Long,
    ): CommentActionResultUi
}

interface AccountsPort {
    suspend fun createQr(platformId: String): QrStartUi

    suspend fun pollQr(
        platformId: String,
        key: String,
    ): QrPollUi

    fun logout(platformId: String)

    suspend fun stats(): StatsUi

    suspend fun profile(): ProfileUi?
}

interface SettingsPort {
    val preferences: StateFlow<UiPreferences>

    fun setThemeMode(mode: ThemeModeUi)

    fun setDynamicColor(enabled: Boolean)

    fun setCoverColorMode(mode: CoverColorModeUi)

    fun setMotionMode(mode: MotionModeUi)

    fun setPlayerCoverShape(shapeId: String)

    /** 保存歌单自定义封面形状映射（只保留非默认选项）。 */
    fun setPlaylistCoverShapes(shapes: Map<String, String>)

    fun setLyricsImmersive(enabled: Boolean)

    /** 保存心动页 hero 条中的歌单模块（[PlaylistUi.stableKey] 列表，顺序即展示顺序）。 */
    fun setHeartPageHeroPlaylistKeys(keys: List<String>)

    /** 保存心动页 hero 条当前选中的 hero id（"heart" 或歌单 hero id）。 */
    fun setHeartPageHeroSelectedId(heroId: String)

    fun setLyricFont(sizeSp: Float)

    fun setShowMiniLyrics(enabled: Boolean)

    fun setShowTranslation(enabled: Boolean)

    fun setWordByWord(enabled: Boolean)

    fun setWeekGoal(minutes: Int)

    fun setWifiQuality(level: String)

    fun setMobileQuality(level: String)

    fun setPrefetchNext(enabled: Boolean)

    fun setWaitForCache(enabled: Boolean)

    fun setAudioCacheLimit(mb: Int)

    suspend fun cacheInfo(): CacheUi

    suspend fun clearCache(scope: CacheScopeUi)

    suspend fun fullSelfCheck(): List<SelfCheckRowUi>

    suspend fun selfRepair(): List<SelfCheckRowUi>

    fun appVersion(): String
}

/** 一个新版本 Release 的下载信息；由宿主从 GitHub Release 解析后交给界面展示与下载。 */
@Immutable
data class AppUpdateInfoUi(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String = "",
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long = 0L,
    val sha256: String? = null,
    val releaseUrl: String = "",
)

sealed interface AppUpdateCheckResultUi {
    /** 当前已是最新版本时，同时带回当前版本号与对应 Release 的更新日志。 */
    data class UpToDate(
        val versionName: String = "",
        val releaseNotes: String = "",
    ) : AppUpdateCheckResultUi

    data class Available(
        val info: AppUpdateInfoUi,
    ) : AppUpdateCheckResultUi

    data class Failed(
        val message: String,
    ) : AppUpdateCheckResultUi
}

/** 更新下载与安装请求的宿主状态；界面只读取并决定按钮文案和进度填充。 */
@Immutable
data class AppUpdateStateUi(
    val available: AppUpdateInfoUi? = null,
    val downloading: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val installRequested: Boolean = false,
    val error: String? = null,
) {
    val progress: Float
        get() =
            if (totalBytes > 0L) {
                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
}

interface AppUpdatePort {
    val state: StateFlow<AppUpdateStateUi>

    /** 查询最新正式 Release 并与当前版本比较。 */
    suspend fun checkForUpdate(): AppUpdateCheckResultUi

    /** 开始下载（或恢复）已发现的新版本，下载完成后由宿主发起系统安装请求。 */
    fun downloadAndInstall(info: AppUpdateInfoUi)

    /** 已下载完成时再次发起安装请求（用户从安装器返回后可手动重试）。 */
    fun requestInstall() = Unit

    /** 从系统「允许安装未知应用」页面返回后，宿主用于继续发起安装请求。 */
    fun onHostResume() = Unit

    companion object {
        val Unsupported: AppUpdatePort =
            object : AppUpdatePort {
                override val state: StateFlow<AppUpdateStateUi> = MutableStateFlow(AppUpdateStateUi())

                override suspend fun checkForUpdate(): AppUpdateCheckResultUi = AppUpdateCheckResultUi.Failed("当前版本暂不支持检查更新")

                override fun downloadAndInstall(info: AppUpdateInfoUi) = Unit
            }
    }
}

interface ScriptsPort {
    val scripts: StateFlow<List<ScriptUi>>

    /** Short commit hash of the pinned built-in script catalog. */
    val catalogCommit: String

    val catalogSources: List<ScriptSourceUi>

    /** Opens the host file picker; the chosen .js file is imported by the host. */
    fun openFilePicker()

    fun setEnabled(
        id: String,
        enabled: Boolean,
    )

    fun remove(id: String)

    fun loadSample()

    suspend fun importFromUrl(
        url: String,
        catalogId: String = "",
        expectedSha256: String = "",
    ): ScriptUi?
}

interface ArtworkPort {
    suspend fun image(
        url: String,
        maxEdge: Int,
    ): ImageBitmap?

    suspend fun palette(url: String): List<Int>?
}

/** 调用外部标签编辑器的结果；界面只按结果给出提示或刷新，不解析宿主 Intent。 */
sealed interface LocalTagEditResultUi {
    data object Saved : LocalTagEditResultUi

    data object Cancelled : LocalTagEditResultUi

    data object NotInstalled : LocalTagEditResultUi

    data class Failed(
        val message: String,
    ) : LocalTagEditResultUi
}

/**
 * 本地歌曲外部标签编辑端口。实现方负责取写权限、调起外部编辑器、保存后只重读该曲并刷新缓存；
 * 界面与控制器不直接依赖具体编辑器（当前由 Android 宿主接入 Lyrico）。
 */
fun interface LocalTagEditorPort {
    suspend fun editTag(audioUri: String): LocalTagEditResultUi

    companion object {
        val Unsupported: LocalTagEditorPort =
            LocalTagEditorPort { LocalTagEditResultUi.Failed("当前环境不支持外部标签编辑") }
    }
}

data class MusicPorts(
    val player: PlayerPort,
    val catalog: CatalogPort,
    val library: LibraryPort,
    val lyrics: LyricsPort,
    val comments: CommentsPort,
    val accounts: AccountsPort,
    val settings: SettingsPort,
    val scripts: ScriptsPort,
    val artwork: ArtworkPort,
    val update: AppUpdatePort = AppUpdatePort.Unsupported,
    val audio: AudioReactivePort = AudioReactivePort.Silent,
    val imports: ImportFlowPort = ImportFlowPort.Unsupported,
    /** 宿主上报的瞬时提示（如本地文件不可用与自动跳过）；界面统一用 Snackbar 呈现。 */
    val messages: Flow<String> = emptyFlow(),
    /** 宿主在外部编辑返回前台并检测到文件变化、但未走保存结果回调时发出，由控制器统一刷新。 */
    val localLibraryChanges: Flow<Unit> = emptyFlow(),
    /** 本地歌曲外部标签编辑端口；未接入时返回失败提示，不显示动作入口。 */
    val localTagEditor: LocalTagEditorPort = LocalTagEditorPort.Unsupported,
)
