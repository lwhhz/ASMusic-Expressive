package com.kyant.backdrop.catalog.appstore.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.concurrent.Volatile

/** Severity of a self-check row. [Warn] is "runs, but something is off". */
enum class SelfCheckLevel { Pass, Warn, Fail }

/**
 * One row of a self-check result.
 *
 * [ok] is kept because the quick check dialog only distinguishes pass/fail; the full
 * self-check page renders [level] instead, which can also express "works but degraded"
 * (not logged in, no script imported, battery optimisation on …).
 */
data class SelfCheckItem(
    val label: String,
    val ok: Boolean,
    val detail: String,
    val level: SelfCheckLevel = if (ok) SelfCheckLevel.Pass else SelfCheckLevel.Fail,
    /** Grouping caption on the full self-check page; empty means the default bucket. */
    val group: String = "",
)

class MusicState {
    var currentSong by mutableStateOf<Song?>(null)
    var playing by mutableStateOf(false)
    var positionMs by mutableStateOf(0L)
    var durationMs by mutableStateOf(0L)
    var loggedIn by mutableStateOf(false)
    var nickname by mutableStateOf<String?>(null)

    /** Remote avatar of the signed-in Netease account; null while signed out. */
    var avatarUrl by mutableStateOf<String?>(null)

    /** 头像来源（M5/T7）；默认跟随主账号。 */
    var avatarSource by mutableStateOf<AvatarSource>(AvatarSource.Default)

    // ---- 多平台账号（M1/T1） ----

    /**
     * 各平台账号，是账号状态的唯一真相来源。
     *
     * 旧的 [loggedIn] / [nickname] / [avatarUrl] 由 [syncLegacyAccount] 从它投影出来：
     * 这样既有的单账号判断一行都不用改，也不会出现两套状态互相打架。
     */
    var accounts by mutableStateOf<List<PlatformAccount>>(emptyList())

    /** 本地歌单（P3），由 Bridge 在启动时从缓存加载。 */
    var localPlaylists by mutableStateOf<List<LocalPlaylist>>(emptyList())

    /** Completed offline downloads, indexed by Song.platformKey. */
    var downloadedSongKeys: Set<String> by mutableStateOf(emptySet())

    /** 已登录平台，按 [accounts] 顺序。 */
    val loggedInPlatforms: List<MusicPlatform>
        get() = accounts.filter { it.loggedIn }.map { it.platform }

    fun accountOf(platform: MusicPlatform): PlatformAccount? = accounts.firstOrNull { it.platform == platform }

    /**
     * 把 [accounts] 投影到单账号字段。
     *
     * 规则：优先网易云，其次第一个已登录平台；一个都没有时三个字段一起清空，
     * 因此 `if (state.loggedIn)` 的语义保持不变。
     */
    fun syncLegacyAccount() {
        val primary =
            accounts.firstOrNull { it.platform == MusicPlatform.Netease && it.loggedIn }
                ?: accounts.firstOrNull { it.loggedIn }
        loggedIn = primary != null
        nickname = primary?.nickname
        avatarUrl = primary?.avatarUrl
    }

    // ---- 平台索引（M1/T15） ----

    /**
     * 合成 id → 平台。
     *
     * 它不缓存业务数据，只回答一个问题：「这个 Long id 是不是网易云的？」
     * 因为 lyric/comments/songDetail 等接口只收 Long，拿合成 id 去问网易云会
     * 拿到别人的歌词/评论（静默错数据）。按插入顺序淘汰。
     */
    val platformIndex = BoundedCache<Long, PlatformRef>(PLATFORM_INDEX_MAX)

    // ---- 搜索历史与参与平台（M4/T10、T11） ----

    /** 搜索历史，最近优先，最多 20 条；由 AppConfig 持久化。 */
    var searchHistory by mutableStateOf<List<String>>(emptyList())

    /**
     * 合成 id → 完整 Song（含跨平台 variants）。
     *
     * 详情页只拿到一个 Long，需要靠它反查「这是 QQ 的歌、还有哪些平台也有」。
     * 容量有限，按插入顺序淘汰；它不是播放缓存，丢了最多详情页显示不全。
     */
    val songCache = BoundedCache<Long, Song>(SONG_CACHE_MAX)

    fun cacheSong(song: Song) {
        songCache.put(song.id, song)
    }

    /** 按合成 id 反查歌曲；未知返回 null。 */
    fun songOf(id: Long): Song? = songCache[id]

    /** 用户显式勾选参与聚合搜索的平台 id。 */
    var searchPlatformIds by mutableStateOf<Set<String>>(emptySet())

    /** 是否已显式配置过参与平台；false 时默认 = 已登录平台。 */
    var searchPlatformsConfigured by mutableStateOf(false)

    fun rememberPlatform(
        id: Long,
        platform: MusicPlatform,
        sourceId: String,
    ) {
        platformIndex.put(id, PlatformRef(platform, sourceId))
    }

    // ---- 跨线程集合更新 ----

    /**
     * [downloadedSongKeys]、[likedIds]、[heartRecommendedIds] 会被 IO 协程（扫描、下载、
     * 红心同步、心动补歌）与主线程同时读改写。Compose 的 mutableStateOf 不提供原子
     * 读改写，`x = x + y` 在两个线程并发时会丢更新（后写的覆盖先写的）。所以统一走
     * 这里的加锁增量操作，调用方不要再直接给这几个字段赋值。
     */
    private val setWriteLock = Any()

    fun addDownloadedKeys(keys: Collection<String>) {
        if (keys.isEmpty()) return
        platformSynchronized(setWriteLock) { downloadedSongKeys = downloadedSongKeys + keys }
    }

    fun addDownloadedKey(key: String) = addDownloadedKeys(listOf(key))

    fun removeDownloadedKey(key: String) {
        platformSynchronized(setWriteLock) { downloadedSongKeys = downloadedSongKeys - key }
    }

    fun addLikedIds(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        platformSynchronized(setWriteLock) { likedIds = likedIds + ids }
    }

    fun setLiked(
        id: Long,
        like: Boolean,
    ) {
        platformSynchronized(setWriteLock) {
            likedIds = if (like) likedIds + id else likedIds - id
        }
    }

    fun addHeartRecommended(id: Long) {
        platformSynchronized(setWriteLock) { heartRecommendedIds = heartRecommendedIds + id }
    }

    fun clearHeartRecommended() {
        platformSynchronized(setWriteLock) { heartRecommendedIds = emptySet() }
    }

    private companion object {
        const val PLATFORM_INDEX_MAX = 2000
        const val SONG_CACHE_MAX = 300
    }

    var serverUrl by mutableStateOf("http://127.0.0.1:3000")

    /** Token for a non-loopback self-hosted proxy (server env ASMUSIC_TOKEN). */
    var proxyToken by mutableStateOf("")

    /** true = connect to music.163.com directly; false = use a self-hosted proxy. */
    var directMode by mutableStateOf(true)
    var scripts by mutableStateOf<List<ScriptInfo>>(emptyList())
    var todayKinds by mutableStateOf(Fixtures.defaultTodayKinds)

    /** Dock the playback capsule to the left edge instead of the right one. */
    var capsuleOnLeft by mutableStateOf(false)

    /** Up-next queue: replaced by the list a song was picked from. */
    var playQueue by mutableStateOf<List<Song>>(emptyList())
    var queueIndex by mutableStateOf(0)

    /**
     * 外部标签编辑器保存后，用重新读取的同 id 歌曲替换当前曲与播放队列中的旧元数据；
     * 只更新展示/媒体信息，不切换或重启正在播放的音频。
     */
    fun replaceLocalSongMetadata(updated: Song) {
        val sameSong = { existing: Song -> existing.id == updated.id && existing.platform == updated.platform }
        if (currentSong?.let(sameSong) == true) currentSong = updated
        if (playQueue.any(sameSong)) {
            playQueue = playQueue.map { if (sameSong(it)) updated else it }
        }
    }

    /** Playback order (顺序 / 循环 / 单曲 / 随机). */
    var playMode by mutableStateOf(PlayMode.LoopAll)

    /**
     * Corner radius of the capsule **on the song detail page** (its expanded
     * full-width form). 1 = full capsule; 0..~0.99 = rounded rectangle.
     * The compact floating capsule always keeps the full capsule shape.
     */
    var capsuleCorner by mutableStateOf(1f)

    /** Weekly listening goal in minutes, editable from the stats page. */
    var weekGoalMinutes by mutableStateOf(700)
    // ---- audio quality ----

    /** Qualities offered by Netease for the current song, low → high. */
    var availableQualities by mutableStateOf<List<SongQuality>>(emptyList())

    /** Effective quality of the stream currently being resolved. */
    var currentQuality by mutableStateOf<SongQuality?>(null)

    /** Ceiling picked in settings; the per-song button overrides it for this session. */
    var wifiQuality by mutableStateOf("lossless")
    var mobileQuality by mutableStateOf("exhigh")
    var qualityOverride by mutableStateOf<String?>(null)
    // ---- lyrics preferences (Customize page) ----

    /** Karaoke (word-by-word) lyrics when Netease provides yrc timings. */
    var wordByWord by mutableStateOf(true)

    /** Show the machine translation under each lyric line when available. */
    var showTranslation by mutableStateOf(true)

    /** Song-detail sticky header treatment. */
    var detailTopStyle by mutableStateOf(DetailTopStyle.Solid)

    /** Haze panel height in dp (how far down the blur reaches). */
    var hazeHeightDp by mutableStateOf(262f)

    /** Height of the solid band before the progressive fade starts, in dp. */
    var hazeOpaqueDp by mutableStateOf(150f)

    /** Peak blur radius of the progressive top bar, in dp. */
    var hazeBlurDp by mutableStateOf(80f)

    /** Hide the liquid bottom tab bar on the song detail page. */
    var detailHideTabs by mutableStateOf(false)

    /** Extra dark gradient over the Haze panel, 0..1. */
    var hazeScrim by mutableStateOf(0.55f)

    /** Global UI scale (density multiplier). 0.8..1.3; lyrics cards are excluded. */
    var uiScale by mutableStateOf(1f)

    /** 0..1 — blur / glow strength of the lyric-card sweep. */
    var lyricGlow by mutableStateOf(0.55f)

    /** 0..1 — how springy the per-word sweep follows playback. */
    var lyricSpring by mutableStateOf(0.5f)

    /** Animate the lyric-card aurora / sheen instead of a static gradient. */
    var lyricFlow by mutableStateOf(false)

    /** Lyric text size in sp. */
    var lyricFont by mutableStateOf(23f)

    // ---- immersive (AMLL) ----
    var amllFontSize by mutableStateOf(34f)
    var amllFontWeight by mutableStateOf(700f)
    var amllFontFamily by mutableStateOf(0)
    var amllTtmlEnabled by mutableStateOf(true)
    var amllTtmlSource by mutableStateOf("https://amlldb.bikonoo.com/%p/%s.ttml")

    /** Absolute path of an imported font file; empty = system family. */
    var amllFontFile by mutableStateOf("")
    var amllMaskProfanity by mutableStateOf(true)
    var posterConfig by mutableStateOf(PosterConfig())
    var amllStaticBg by mutableStateOf(false)

    /** 「减少动态效果」应用内开关：沉浸式歌词固定静态背景、关闭卡片流光。 */
    var reduceMotion by mutableStateOf(false)

    /** 系统级「移除动画」（动画时长缩放为 0）是否生效，由启动时的系统设置写入。 */
    var systemAnimationsOff by mutableStateOf(false)

    /** 最终是否减少动态效果：应用开关或系统设置任一开启。 */
    val motionReduced: Boolean
        get() = MotionPolicy.reduceMotion(reduceMotion, systemAnimationsOff)

    /** 仅用于性能日志的当前页面名。 */
    var debugPage by mutableStateOf("")

    /** 心动模式进行中（仅本次会话，不持久化）。 */
    var heartMode by mutableStateOf(false)

    /** 心动模式是首页卡片进入的：这种没有"关闭"概念。 */
    var heartModeFromHome by mutableStateOf(false)

    /** 当前流里来自算法推荐的歌曲 id，用于列表标记。 */
    var heartRecommendedIds by mutableStateOf(setOf<Long>())

    /** 本次会话里红心过的歌曲，用于心形按钮的即时反馈。 */
    var likedIds by mutableStateOf(setOf<Long>())
    var kugouKrcEnabled by mutableStateOf(false)

    /** QQ 音乐歌词（行级 LRC）；逐字高亮由合成逐字开关控制。 */
    var qqLyricEnabled by mutableStateOf(true)
    var lyricSynthWords by mutableStateOf(true)
    var lyricKeepSung by mutableStateOf(true)
    var keepAmllWarm by mutableStateOf(false)
    var prefetchNext by mutableStateOf(true)
    var waitForCache by mutableStateOf(true)
    var amllResumeDelay by mutableStateOf(1.5f)

    /** Translation text size in sp. */
    var translationFont by mutableStateOf(15f)
    var toast by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)

    /** Songs played inside this app, newest first (persisted by the Android cache). */
    var recentSongs by mutableStateOf<List<Song>>(emptyList())
    var cacheInfo by mutableStateOf(CacheInfo())

    /** Audio disk cache limit in MiB; 512..20480. */
    var audioCacheLimitMb by mutableStateOf(512)

    /** True when the OS allows unrestricted background work (battery/Doze/app-op). */
    var backgroundAllowed by mutableStateOf(false)

    /** Immersive lyric fluid background tuning. */
    var fluidBlurDp by mutableStateOf(30f)
    var fluidWarp by mutableStateOf(1.4f)
    var fluidSpeed by mutableStateOf(1f)
    var fluidDark by mutableStateOf(0.5f)
}

/**
 * Single seam between pure-Compose UI (commonMain) and Android-only capabilities
 * (network, ExoPlayer, script storage, SharedPreferences, QR login).
 *
 * Every method has a local-fixture default so the UI is fully usable offline;
 * the Android module overrides them with real Netease Cloud Music calls.
 */
interface MusicBridge {
    val state: MusicState get() = MusicServices.state

    /** 应用版本名（设置页显示）。平台未提供时为空字符串。 */
    val appVersion: String get() = ""

    // ---- catalogue ----
    suspend fun search(q: String): SearchResults = SearchResults()

    // ---- 搜索历史（M4/T10） ----
    fun searchHistory(): List<String> = state.searchHistory

    /** 记录一次搜索：去重上浮，最多 20 条。 */
    fun addSearchHistory(query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        state.searchHistory =
            (listOf(q) + state.searchHistory.filterNot { it.equals(q, ignoreCase = true) })
                .take(20)
    }

    fun removeSearchHistory(query: String) {
        state.searchHistory = state.searchHistory.filterNot { it == query }
    }

    fun clearSearchHistory() {
        state.searchHistory = emptyList()
    }

    // ---- 参与聚合搜索的平台（M4/T11） ----

    /** 实际参与聚合的平台：未配置过 = 已登录平台；配置过 = 用户勾选集合。 */
    fun effectiveSearchPlatforms(): List<MusicPlatform> {
        if (!state.searchPlatformsConfigured) return state.loggedInPlatforms
        return MusicPlatform.remote.filter { it.id in state.searchPlatformIds }
    }

    fun isPlatformSearchEnabled(platform: MusicPlatform): Boolean = platform in effectiveSearchPlatforms()

    fun setPlatformSearchEnabled(
        platform: MusicPlatform,
        enabled: Boolean,
    ) {
        val base =
            if (state.searchPlatformsConfigured) {
                state.searchPlatformIds
            } else {
                state.loggedInPlatforms.map { it.id }.toSet()
            }
        state.searchPlatformIds = if (enabled) base + platform.id else base - platform.id
        state.searchPlatformsConfigured = true
    }

    /**
     * 聚合搜索（M3/T8）：并发请求多个平台并合并去重。
     *
     * [platforms] 为空表示按当前账号自动决定；默认实现退回单平台 [search]，
     * 桌面 / 预览环境因此仍然可用，Android 侧覆盖为真正的多平台聚合。
     */
    suspend fun searchMulti(
        query: String,
        platforms: List<MusicPlatform> = emptyList(),
    ): SearchResults = search(query)

    suspend fun newReleases(): List<Playlist> = emptyList()

    /** 最新专辑，用于新歌页顶部大卡与新碟上架列表；支持偏移分页。 */
    suspend fun newAlbums(
        offset: Int = 0,
        limit: Int = 12,
    ): List<Playlist> = emptyList()

    /** 首页热门推荐歌单（公开推荐，不要求登录）；支持偏移分页。 */
    suspend fun hotPlaylists(
        offset: Int = 0,
        limit: Int = 12,
    ): List<Playlist> = emptyList()

    /** 发现页分类歌单广场，按分类与偏移分页。 */
    suspend fun playlistSquare(
        category: String,
        offset: Int,
        limit: Int = 20,
    ): List<Playlist> = emptyList()

    /** Netease "all charts" list (排行榜). */
    suspend fun toplists(): List<Playlist> = emptyList()

    suspend fun dailySongs(): List<Song> = emptyList()

    suspend fun personalPlaylists(): List<Playlist> = emptyList()

    suspend fun playlistSongs(id: Long): List<Song> = emptyList()

    /** 与 [playlistSongs] 相同，但保留加载失败信息，供歌单页和收藏抽屉区分“空歌单”与“请求失败”。 */
    suspend fun playlistSongsResult(id: Long): MusicLoadResult<List<Song>> = MusicLoadResult(playlistSongs(id))

    /** 本人创建的网易云歌单：新建并返回云端歌单；未登录 / 失败返回 null。 */
    suspend fun createOnlinePlaylist(name: String): Playlist? = null

    /** 本人创建的网易云歌单：把一首网易云歌曲加入歌单并同步云端。 */
    suspend fun addSongToOnlinePlaylist(playlistId: Long, song: Song): Boolean = false

    /** 本人创建的网易云歌单：把一首歌曲从歌单移除并同步云端。 */
    suspend fun removeSongFromOnlinePlaylist(playlistId: Long, song: Song): Boolean = false

    /** 本人创建的网易云歌单：按已加载歌曲的新顺序重排并同步云端。 */
    suspend fun reorderOnlinePlaylist(playlistId: Long, orderedSongIds: List<Long>): Boolean = false

    /** 非本人创建的网易云歌单：收藏 / 取消收藏并同步云端。 */
    suspend fun setPlaylistSubscribed(playlistId: Long, subscribe: Boolean): Boolean = false

    /** 读取在线歌单详情的云端收藏状态；未登录 / 失败返回 null。 */
    suspend fun playlistSubscribed(playlistId: Long): Boolean? = null

    /** Songs of an album (used by new-release slides, which carry album ids). */
    suspend fun albumSongs(id: Long): List<Song>? = null

    /** Netease artist top songs (artist page). */
    suspend fun artistSongs(id: Long): List<Song> = emptyList()

    suspend fun artistInfo(id: Long): ArtistInfo? = null

    /** Album blurb from Netease, shown on the album page. */
    suspend fun albumDescription(id: Long): String? = null

    suspend fun todayCards(): List<Playlist> = emptyList()

    suspend fun songDetail(id: Long): Song? = null

    /** 与 [songDetail] 相同，但会返回可区分的错误类型供详情页展示。 */
    suspend fun songDetailResult(id: Long): MusicLoadResult<Song?> = MusicLoadResult(songDetail(id))

    suspend fun lyric(id: Long): List<LyricLine> = emptyList()

    /** 与 [lyric] 相同，但区分“暂无歌词”和请求失败（网络 / 登录失效 / 风控）。 */
    suspend fun lyricResult(id: Long): MusicLoadResult<List<LyricLine>> = MusicLoadResult(lyric(id))

    suspend fun comments(id: Long): List<CommentItem> = emptyList()

    /** All comments (up to 100) for the “查看全部评论” sheet. */
    suspend fun allComments(id: Long): List<CommentItem> = comments(id)

    /** Paginated song comments with total and hot list. */
    suspend fun commentPage(
        id: Long,
        offset: Int,
        limit: Int = 20,
    ): CommentPage? = null

    /** Floor replies of a parent comment. */
    suspend fun commentReplies(
        id: Long,
        parentId: Long,
        offset: Int = 0,
        limit: Int = 20,
    ): CommentPage? = null

    /** Like or unlike a comment; needs Netease login. */
    suspend fun likeComment(
        id: Long,
        commentId: Long,
        like: Boolean,
    ): Boolean = false

    /** Publish a song comment or reply; needs Netease login. */
    suspend fun postComment(
        id: Long,
        content: String,
        replyToId: Long? = null,
    ): CommentActionResult = CommentActionResult(ok = false, message = "当前版本暂不支持发表评论")

    /** Delete one of the signed-in user's comments. */
    suspend fun deleteComment(
        id: Long,
        commentId: Long,
    ): CommentActionResult = CommentActionResult(ok = false, message = "当前版本暂不支持删除评论")

    /** Qualities Netease offers for this song and whether the account can play them. */
    suspend fun songQualities(id: Long): List<SongQuality> = emptyList()

    /** Netease-side like (红心) and comment counts of a song. */
    suspend fun songSocial(id: Long): SongSocial? = null

    suspend fun stats(): PlayStats =
        PlayStats(
            totalPlays = 0,
            todayMinutes = 0,
            weekMinutes = 0,
            streakDays = 0,
            topSongs = emptyList(),
            topArtists = emptyList(),
            hourly = List(24) { 0 },
        )

    suspend fun profile(): UserProfile? = null

    // ---- 多平台账号 / 平台索引（M1/T1、T15） ----

    /** 写入或更新某个平台的账号，并同步旧的单账号投影。 */
    fun upsertAccount(account: PlatformAccount) {
        state.accounts = state.accounts.filterNot { it.platform == account.platform } + account
        state.syncLegacyAccount()
    }

    /** 退出某个平台（其它平台不受影响）。 */
    fun logoutPlatform(platform: MusicPlatform) = upsertAccount(PlatformAccount(platform))

    /** 批量记录歌曲来源；聚合搜索与播放链路调用。 */
    fun rememberSongs(songs: List<Song>) {
        songs.forEach { rememberSong(it) }
    }

    fun rememberSong(song: Song) {
        state.rememberPlatform(song.id, song.platform, song.sourceId.ifBlank { song.id.toString() })
        state.cacheSong(song)
        // 变体也要能被详情页反查到（切换平台后仍能取到封面/时长）。
        song.variants.forEach { state.cacheSong(it) }
        onSongRemembered(song)
    }

    /**
     * 平台端扩展点：歌曲刚进入 [MusicState.songCache] 之后调用。
     *
     * 平台端需要“记住歌曲时顺便做点别的”（例如把非网易云 id 落盘）时应覆盖这个方法，
     * **不要**覆盖 [rememberSong]：Android 侧曾覆盖它却没调用 super，
     * 导致 `songCache` 永远为空、详情页按 id 反查全部失配。
     */
    fun onSongRemembered(song: Song) {}

    /** 合成 id 对应的平台；未知返回 null（按网易云处理，保持旧行为）。 */
    fun platformOf(songId: Long): MusicPlatform? = state.platformIndex[songId]?.platform

    suspend fun image(
        url: String,
        maxEdge: Int = 512,
    ): ImageBitmap? = null

    /**
     * Representative cover colors (ARGB ints), dominant first — drives the lyric-card
     * gradients and the share-poster aurora. Null when the cover cannot be loaded.
     */
    suspend fun coverPalette(url: String): List<Int>? = null

    /** Share a lyric-poster PNG (aurora background sampled from the cover). */
    fun shareLyricPoster(
        song: Song,
        line: String?,
        translation: String?,
    ) {}

    // ---- QR login ----
    suspend fun qrKey(): String? = null

    suspend fun qrImage(key: String): ImageBitmap? = null

    suspend fun qrCheck(key: String): QrStatus = QrStatus(800, "未连接服务", null)

    suspend fun applyCookie(cookie: String) {
        state.loggedIn = true
        state.nickname = "网易云用户"
    }

    suspend fun logout() {
        state.loggedIn = false
        state.nickname = null
        state.avatarUrl = null
    }

    /** Persist the QR key so an authorization can be redeemed after a restart. */
    fun rememberQrKey(key: String) {}

    // ---- 多平台扫码登录通道（M2/T2） ----

    /** 平台专辑详情（M8/T18）；未实现返回 null。 */
    suspend fun albumDetail(
        platform: MusicPlatform,
        sourceId: String,
    ): PlatformAlbum? = null

    /** 平台歌手详情（M8/T18）；未实现返回 null。 */
    suspend fun artistDetail(
        platform: MusicPlatform,
        sourceId: String,
    ): PlatformArtist? = null

    /** 按歌曲来源平台取歌词（M7/T17）；平台未实现返回 null。 */
    suspend fun lyricFor(song: Song): List<LyricLine>? = null

    /** 按歌曲来源平台取评论；平台未实现返回空。 */
    suspend fun commentsFor(song: Song): List<CommentItem> = emptyList()

    // ---- 收藏抽屉（P1） ----

    /** 红心状态只看「我喜欢」（P1）。 */
    fun isLiked(song: Song): Boolean = state.likedIds.contains(song.id)

    /** 打开抽屉时加载：我喜欢 + 网易云歌单（带是否已包含）+ 本地歌单。 */
    suspend fun collectTargets(song: Song): List<CollectRow> = emptyList()

    /** 底栏风格：classic（悬浮胶囊，默认）/ merged（贴底一体化）。 */
    suspend fun barStyle(): String = "classic"

    suspend fun setBarStyle(style: String) {}

    /** Personal-playlist presentation order, stored locally and never sent to a music platform. */
    suspend fun playlistDisplayOrder(): List<String> = emptyList()

    suspend fun savePlaylistDisplayOrder(keys: List<String>): Boolean = false

    /** 执行收藏（目前只有「我喜欢」（仅网易云）与本地歌单可写）。 */
    suspend fun collectTo(
        song: Song,
        row: CollectRow,
        add: Boolean,
    ): CollectOutcome = CollectOutcome.Unsupported

    // ---- 本地歌单（P3） ----
    suspend fun localPlaylists(): List<LocalPlaylist> = state.localPlaylists

    suspend fun createLocalPlaylist(name: String): LocalPlaylist? = null

    /** 创建带来源的本地歌单（文件夹、导入等）：保存来源标识、元数据与初始歌曲列表；[coverUrl] 为空时回退首曲封面。 */
    suspend fun createSourcedLocalPlaylist(
        name: String,
        originId: String,
        metadata: Map<String, String>,
        songs: List<Song>,
        coverUrl: String? = null,
    ): LocalPlaylist? = null

    /** 整体替换本地歌单歌曲（重扫 / 导入用）；[metadata] 非空时同时替换来源元数据。 */
    suspend fun replaceLocalPlaylistSongs(
        id: String,
        songs: List<Song>,
        metadata: Map<String, String>? = null,
    ): Boolean = false

    /** 只更新本地歌单来源元数据（授权失效、扫描统计等）。 */
    suspend fun updateLocalPlaylistMetadata(
        id: String,
        metadata: Map<String, String>,
    ): Boolean = false

    suspend fun renameLocalPlaylist(
        id: String,
        name: String,
    ): Boolean = false

    suspend fun deleteLocalPlaylist(id: String): Boolean = false

    suspend fun addSongsToLocalPlaylist(
        id: String,
        songs: List<Song>,
    ): Boolean = false

    suspend fun removeSongsFromLocalPlaylist(
        id: String,
        songKeys: Set<String>,
    ): Boolean = false

    suspend fun reorderLocalPlaylist(
        id: String,
        orderedSongKeys: List<String>,
    ): Boolean = false

    suspend fun reorderLocalPlaylists(orderedIds: List<String>): Boolean = false

    fun localPlaylistContains(
        id: String,
        song: Song,
    ): Boolean = false

    /** 取某个平台的登录通道；未实现返回 null，UI 显示「暂不可用」。 */
    fun loginChannel(platform: MusicPlatform): PlatformLoginChannel? = null

    /** 切换头像来源（M5/T7）。 */
    fun setAvatarSource(source: AvatarSource) {
        state.avatarSource = source
    }

    /** 读取本地头像文件；无本地存储的平台返回 null。 */
    suspend fun localImage(path: String): ImageBitmap? = null

    suspend fun redeemQr(): Boolean = false

    // ---- Offline music ----

    /**
     * Queues [songs] for offline download. [qualityLevel] is the user-picked AudioQuality level
     * (null keeps the historical default based on the network setting).
     */
    fun downloadSongs(
        songs: List<Song>,
        qualityLevel: String? = null,
    ) {
        if (songs.isNotEmpty()) showToast("当前平台不支持下载")
    }

    /** Deletes a completed download (audio file + index + downloaded flag). */
    suspend fun deleteDownloadedSong(song: Song): Boolean = false

    /** Persists online metadata resolved later for legacy downloads that only stored key → URI. */
    fun rememberDownloadedMeta(song: Song) {}

    /** Return device audio with MusicPlatform.Local and its content URI in Song.sourceId. */
    suspend fun scanLocalMusic(): List<Song> = emptyList()

    /** Return readable completed downloads as local songs, without scanning the full system library. */
    suspend fun scanDownloadedMusic(): List<Song> = emptyList()

    fun hasLocalMusicPermission(): Boolean = false

    fun requestLocalMusicPermission(onResult: (Boolean) -> Unit) {
        onResult(false)
    }

    // ---- playback ----
    fun play(song: Song) {
        state.currentSong = song
        state.durationMs = song.durationMs
        state.positionMs = 0
        state.playing = true
        state.recentSongs = (listOf(song) + state.recentSongs.filter { it.id != song.id }).take(20)
    }

    /** Play [song] with [songs] as the up-next queue (prev/next walk this list). */
    fun playFrom(
        songs: List<Song>,
        song: Song,
    ) = play(song)

    /**
     * Row play buttons must pause / resume the current track instead of restarting it.
     */
    fun toggleSong(
        songs: List<Song>,
        song: Song,
    ) {
        if (state.currentSong?.id == song.id) {
            if (state.playing) pause() else toggle()
        } else {
            playFrom(songs, song)
        }
    }

    fun toggle() {
        state.playing = !state.playing
    }

    fun pause() {
        state.playing = false
    }

    fun seek(ms: Long) {
        state.positionMs = ms
    }

    /** 主界面按返回时把 App 送到系统后台（而不是结束进程）。 */
    fun sendAppToBack() {}

    fun next() {}

    fun previous() {}

    /** Jump to a song inside the current queue (play-queue sheet). */
    fun playQueueIndex(index: Int) {}

    /** Move a song inside the current queue (drag handle / TalkBack custom actions). */
    fun moveQueueItem(
        from: Int,
        to: Int,
    ) {}

    fun setPlayMode(mode: PlayMode) {
        state.playMode = mode
    }

    /** Re-resolve the current stream at [level] (null = follow the network setting). */
    fun setPlaybackQuality(level: String?) {
        state.qualityOverride = level
    }

    fun setWifiQuality(level: String) {
        state.wifiQuality = level
    }

    fun setMobileQuality(level: String) {
        state.mobileQuality = level
    }

    /** Re-read OEM battery / Doze restrictions. */
    fun refreshBackgroundPermission() {}

    /** Open the OEM battery settings page for this app. */
    fun openBackgroundSettings() {}

    /** Health checks shown on the settings page. */
    suspend fun selfCheck(): List<SelfCheckItem> = emptyList()

    /** Rebuilds the Node resolver and source files. */
    suspend fun selfRepair(): List<SelfCheckItem> = emptyList()

    /**
     * 软件全面自检：比 [selfCheck] 多查环境、网络、接口、账号、播放内核、缓存与存储。
     * 只在用户手动点击时执行（会发真实的网络请求，耗时数秒）。
     */
    suspend fun fullSelfCheck(): List<SelfCheckItem> = selfCheck()

    fun setFluidBlurDp(value: Float) {
        state.fluidBlurDp = value.coerceIn(0f, 64f)
    }

    fun setFluidWarp(value: Float) {
        state.fluidWarp = value.coerceIn(0f, 3f)
    }

    fun setFluidSpeed(value: Float) {
        state.fluidSpeed = value.coerceIn(0.1f, 3f)
    }

    fun setFluidDark(value: Float) {
        state.fluidDark = value.coerceIn(0f, 1f)
    }

    // ---- cache ----
    suspend fun cacheInfo(): CacheInfo = CacheInfo()

    fun setAudioCacheLimitMb(mb: Int) {}

    suspend fun clearCache(scope: CacheScope) {}

    // ---- settings / plugins ----
    fun setServerUrl(url: String) {
        state.serverUrl = url
    }

    fun setProxyToken(token: String) {
        state.proxyToken = token
    }

    fun setDirectMode(enabled: Boolean) {
        state.directMode = enabled
    }

    fun setTodayKinds(kinds: List<PlaylistKind>) {
        state.todayKinds = kinds
    }

    fun setCapsuleOnLeft(onLeft: Boolean) {
        state.capsuleOnLeft = onLeft
    }

    fun setCapsuleCorner(corner: Float) {
        state.capsuleCorner = corner.coerceIn(0f, 1f)
    }

    fun setDetailTopStyle(style: DetailTopStyle) {
        state.detailTopStyle = style
    }

    fun setHazeHeightDp(value: Float) {
        val clamped = value.coerceIn(HAZE_BAR_DP, 420f)
        state.hazeHeightDp = clamped
        // The opaque band can never be taller than the panel itself.
        if (state.hazeOpaqueDp > clamped) state.hazeOpaqueDp = clamped
    }

    fun setHazeOpaqueDp(value: Float) {
        state.hazeOpaqueDp = value.coerceIn(HAZE_BAR_DP, 320f)
    }

    fun setHazeBlurDp(value: Float) {
        state.hazeBlurDp = value.coerceIn(0f, 140f)
    }

    fun setDetailHideTabs(enabled: Boolean) {
        state.detailHideTabs = enabled
    }

    fun setHazeScrim(value: Float) {
        state.hazeScrim = value.coerceIn(0f, 1f)
    }

    fun setUiScale(value: Float) {
        state.uiScale = snapUiScale(value)
    }

    /** Apply a Haze preset: (height, opaque, blur). */
    fun applyHazePreset(
        height: Float,
        opaque: Float,
        blur: Float,
    ) {
        setHazeHeightDp(height)
        setHazeOpaqueDp(opaque)
        setHazeBlurDp(blur)
    }

    fun setWeekGoal(minutes: Int) {
        state.weekGoalMinutes = minutes.coerceIn(30, 10080)
    }

    fun setWordByWord(enabled: Boolean) {
        state.wordByWord = enabled
    }

    fun setShowTranslation(enabled: Boolean) {
        state.showTranslation = enabled
    }

    fun setLyricGlow(value: Float) {
        state.lyricGlow = value.coerceIn(0f, 1f)
    }

    fun setLyricSpring(value: Float) {
        state.lyricSpring = value.coerceIn(0f, 1f)
    }

    fun setLyricFlow(enabled: Boolean) {
        state.lyricFlow = enabled
    }

    fun setLyricFont(value: Float) {
        state.lyricFont = value.coerceIn(16f, 34f)
    }

    fun setAmllFontSize(value: Float) {
        state.amllFontSize = value.coerceIn(20f, 64f)
    }

    fun setAmllFontWeight(value: Float) {
        state.amllFontWeight = value.coerceIn(300f, 900f)
    }

    // 索引与 SystemFontLabels / FontAvailability 的 FAMILY_NAMES 一一对应（共 8 项：
    // 默认 / 细体 / 紧缩 / 中黑 / 衬线 / 等宽 / 手写 / 圆润）。
    // 统一使用 AmllFontFamilyPolicy，避免状态层与持久化层上限不一致。
    fun setAmllFontFamily(value: Int) {
        state.amllFontFamily = AmllFontFamilyPolicy.clamp(value)
    }

    fun setAmllTtmlEnabled(value: Boolean) {
        state.amllTtmlEnabled = value
    }

    fun setAmllTtmlSource(value: String) {
        state.amllTtmlSource = value.ifBlank { "https://amlldb.bikonoo.com/%p/%s.ttml" }
    }

    fun setAmllFontFile(value: String) {
        state.amllFontFile = value
    }

    fun setAmllMaskProfanity(value: Boolean) {
        state.amllMaskProfanity = value
    }

    fun setPosterConfig(value: PosterConfig) {
        state.posterConfig = value
    }

    fun setAmllStaticBg(value: Boolean) {
        state.amllStaticBg = value
    }

    fun setReduceMotion(enabled: Boolean) {
        state.reduceMotion = enabled
    }

    fun setHeartMode(value: Boolean) {
        state.heartMode = value
    }

    /** 红心：写入网易云「我喜欢的音乐」。 */
    suspend fun likeSong(
        id: Long,
        like: Boolean,
    ): Boolean = false

    /** 心动池里的歌曲（首页「心动模式」卡片用它取封面）。 */
    suspend fun heartPoolSongs(): List<Song> = emptyList()

    /** 进入心动模式；[fromHome] 表示从首页卡片进入（无关闭概念）。 */
    fun enterHeartMode(fromHome: Boolean) {}

    /** 退出心动模式并回到进入前的队列位置（首页卡片进入时不提供该操作）。 */
    fun exitHeartMode() {}

    /** 歌手页的专辑列表。 */
    suspend fun artistAlbums(id: Long): List<Playlist> = emptyList()

    fun setKugouKrcEnabled(value: Boolean) {
        state.kugouKrcEnabled = value
    }

    fun setQqLyricEnabled(value: Boolean) {
        state.qqLyricEnabled = value
    }

    fun setLyricSynthWords(value: Boolean) {
        state.lyricSynthWords = value
    }

    fun setLyricKeepSung(value: Boolean) {
        state.lyricKeepSung = value
    }

    fun setKeepAmllWarm(value: Boolean) {
        state.keepAmllWarm = value
    }

    fun setPrefetchNext(value: Boolean) {
        state.prefetchNext = value
    }

    fun setWaitForCache(value: Boolean) {
        state.waitForCache = value
    }

    fun setAmllResumeDelay(value: Float) {
        state.amllResumeDelay = value.coerceIn(0f, 10f)
    }

    fun setTranslationFont(value: Float) {
        state.translationFont = value.coerceIn(10f, 24f)
    }

    fun importScript(
        name: String,
        content: String,
    ): ScriptInfo? = null

    suspend fun importScriptFromUrl(
        url: String,
        catalogId: String = "",
        expectedSha256: String = "",
    ): ScriptInfo? = null

    suspend fun songStorageInfo(songId: Long): SongStorageInfo = SongStorageInfo()

    fun setScriptEnabled(
        id: String,
        enabled: Boolean,
    ) {}

    fun removeScript(id: String) {}

    fun loadSampleScript() {}

    fun openScriptPicker() {}

    fun showToast(text: String) {
        state.toast = text
    }
}

/** 二维码载荷：[key] 用于轮询，[bitmap] 用于展示（拿不到图时为 null）。 */
data class QrPayload(
    val key: String,
    val bitmap: ImageBitmap?,
)

/**
 * 一个平台的扫码登录通道。
 *
 * UI 只认这三个动作与 [QrState] 五态，平台差异全部收敛在实现里；
 * 凭据的落盘由实现自己负责（各平台 cookie 分开存）。
 */
interface PlatformLoginChannel {
    val platform: MusicPlatform

    suspend fun createQr(): QrPayload?

    /** createQr 返回 null 时的具体原因（供弹窗展示），没有则 null。 */
    fun lastError(): String? = null

    suspend fun checkQr(key: String): QrLoginStatus

    fun logout()
}

enum class DetailTopStyle(
    val label: String,
) {
    Solid("纯色"),
    GradientBlur("Haze 渐进模糊"),
}

object MusicServices {
    val state = MusicState()

    private val lock = Any()
    private val noOpBridge: MusicBridge = object : MusicBridge {}

    @Volatile
    private var bridgeRef: MusicBridge = noOpBridge

    /**
     * 全局桥接实现。只通过 [installBridge] / [resetBridge] 替换：进程里创建与释放
     * 桥接分别在 PlaybackService 和后台线程发生，直接暴露可变 var 时读取方可能看到
     * 过期的空实现或写入竞态；这里是 @Volatile + 加锁写入，读者立即看到最新实例。
     */
    val bridge: MusicBridge
        get() = bridgeRef

    /** 发布已初始化完成的桥接实例；不要在初始化中途调用，避免读者拿到半成品。 */
    fun installBridge(bridge: MusicBridge) {
        platformSynchronized(lock) { bridgeRef = bridge }
    }

    /** 释放时回退到空实现；已经持有旧引用的调用方不受影响。 */
    fun resetBridge() {
        platformSynchronized(lock) { bridgeRef = noOpBridge }
    }

    /**
     * 由平台端注入：抓一张当前窗口快照，用于播放器形变期间冻结玻璃背景。
     * 其他平台保持 null，形变回退到实时玻璃。
     */
    @Volatile
    var captureWindowSnapshot: ((onDone: (androidx.compose.ui.graphics.ImageBitmap?) -> Unit) -> Unit)? = null
        private set

    fun installWindowSnapshot(capture: ((onDone: (androidx.compose.ui.graphics.ImageBitmap?) -> Unit) -> Unit)?) {
        platformSynchronized(lock) { captureWindowSnapshot = capture }
    }
}
