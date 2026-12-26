package com.kyant.backdrop.catalog

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import com.kyant.backdrop.catalog.appstore.music.AmllFontFamilyPolicy
import com.kyant.backdrop.catalog.appstore.music.ArtistInfo
import com.kyant.backdrop.catalog.appstore.music.AudioQuality
import com.kyant.backdrop.catalog.appstore.music.AvatarSource
import com.kyant.backdrop.catalog.appstore.music.BoundedCache
import com.kyant.backdrop.catalog.appstore.music.CacheInfo
import com.kyant.backdrop.catalog.appstore.music.CacheScope
import com.kyant.backdrop.catalog.appstore.music.CollectKind
import com.kyant.backdrop.catalog.appstore.music.CollectOutcome
import com.kyant.backdrop.catalog.appstore.music.CollectOutcomePolicy
import com.kyant.backdrop.catalog.appstore.music.CollectRow
import com.kyant.backdrop.catalog.appstore.music.CommentActionResult
import com.kyant.backdrop.catalog.appstore.music.CommentItem
import com.kyant.backdrop.catalog.appstore.music.CommentPage
import com.kyant.backdrop.catalog.appstore.music.DetailTopStyle
import com.kyant.backdrop.catalog.appstore.music.Fixtures
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.MotionPolicy
import com.kyant.backdrop.catalog.appstore.music.MusicBridge
import com.kyant.backdrop.catalog.appstore.music.MusicLoadError
import com.kyant.backdrop.catalog.appstore.music.MusicLoadErrorKind
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.MusicServices
import com.kyant.backdrop.catalog.appstore.music.PlatformAccount
import com.kyant.backdrop.catalog.appstore.music.PlatformAlbum
import com.kyant.backdrop.catalog.appstore.music.PlatformArtist
import com.kyant.backdrop.catalog.appstore.music.PlatformLoginChannel
import com.kyant.backdrop.catalog.appstore.music.PlayMode
import com.kyant.backdrop.catalog.appstore.music.PlayStats
import com.kyant.backdrop.catalog.appstore.music.PlaybackPersistencePolicy
import com.kyant.backdrop.catalog.appstore.music.PlaybackQualitySwitchGate
import com.kyant.backdrop.catalog.appstore.music.PlaybackQueueController
import com.kyant.backdrop.catalog.appstore.music.Playlist
import com.kyant.backdrop.catalog.appstore.music.PlaylistKind
import com.kyant.backdrop.catalog.appstore.music.PosterConfig
import com.kyant.backdrop.catalog.appstore.music.QrLoginStatus
import com.kyant.backdrop.catalog.appstore.music.QrStatus
import com.kyant.backdrop.catalog.appstore.music.RemoteLimits
import com.kyant.backdrop.catalog.appstore.music.ScriptInfo
import com.kyant.backdrop.catalog.appstore.music.SearchPlatformError
import com.kyant.backdrop.catalog.appstore.music.SearchResults
import com.kyant.backdrop.catalog.appstore.music.SelfCheckItem
import com.kyant.backdrop.catalog.appstore.music.SelfCheckLevel
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.SongQuality
import com.kyant.backdrop.catalog.appstore.music.SongSocial
import com.kyant.backdrop.catalog.appstore.music.SongStorageInfo
import com.kyant.backdrop.catalog.appstore.music.TodayCardsPolicy
import com.kyant.backdrop.catalog.appstore.music.UserProfile
import com.kyant.backdrop.catalog.appstore.music.platformKey
import com.kyant.backdrop.catalog.appstore.music.snapUiScale
import com.kyant.backdrop.catalog.lyrics.AmllLyricProvider
import com.kyant.backdrop.catalog.lyrics.KugouLyricProvider
import com.kyant.backdrop.catalog.lyrics.LyricConnectivity
import com.kyant.backdrop.catalog.lyrics.LyricLibrary
import com.kyant.backdrop.catalog.lyrics.LyricQuery
import com.kyant.backdrop.catalog.lyrics.MusicCacheLyricStore
import com.kyant.backdrop.catalog.lyrics.NeteaseLyricProvider
import com.kyant.backdrop.catalog.lyrics.OkHttpLyricHttp
import com.kyant.backdrop.catalog.lyrics.OnlineLyricEngine
import com.kyant.backdrop.catalog.lyrics.QqLyricProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Android implementation: Netease API + ExoPlayer + Node scripts + SharedPreferences. */
private const val CANDIDATE_PROBE_BUDGET_MS = 5_000L

class MusicBridgeImpl(
    private val appContext: Context,
    private val config: AppConfig,
    private val proxy: NeteaseApi,
    private val direct: NeteaseDirect,
    private val cache: MusicCache,
    private val player: MusicPlayer,
    private val openPicker: () -> Unit,
) : MusicBridge {
    /** 版本号来自构建产物，避免设置页硬编码字符串与实际版本不一致。 */
    override val appVersion: String get() = BuildConfig.VERSION_NAME

    /** Direct mode talks to music.163.com from the phone itself; proxy mode needs a PC service. */
    private val api: MusicApi
        get() = if (config.directMode) direct else proxy

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val st get() = MusicServices.state
    private val localPlaylistStore = LocalPlaylistStore(File(appContext.filesDir, "user_data"))
    private val localLibrary =
        LocalLibraryRepository(
            appContext,
            MusicServices.state,
            coverBytes = { song -> playerArtworkProvider.load(song)?.bytes },
        ) { permission, onResult ->
            AppHost.current?.requestMediaPermission(permission, onResult) ?: onResult(false)
        }

    /** 入队去重集合；调用方可能来自任意线程（快速连点 / 后台续传），故用并发集合。 */
    private val queuedDownloads: MutableSet<String> = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())

    override fun hasLocalMusicPermission(): Boolean = localLibrary.hasPermission()

    override fun requestLocalMusicPermission(onResult: (Boolean) -> Unit) {
        localLibrary.requestMediaPermission(onResult)
    }

    override suspend fun scanLocalMusic(): List<Song> = localLibrary.scan()

    override suspend fun scanDownloadedMusic(): List<Song> {
        val songs =
            withContext(Dispatchers.Main.immediate) {
                localLibrary.scanDownloads().also { scanned ->
                    // Downloaded songs carry their original platform/sourceId; remembering them keeps
                    // platform guards (foreign ids), song details and online lyrics consistent.
                    scanned.forEach { rememberSong(it) }
                }
            }
        withContext(Dispatchers.IO) {
            runCatching { localLibrary.backfillEmbeddedArtwork(songs) }
        }
        return songs
    }

    override suspend fun deleteDownloadedSong(song: Song): Boolean =
        withContext(Dispatchers.IO) {
            val deleted = localLibrary.deleteDownload(song)
            if (deleted) runCatching { onlineLyricEngine.forgetPersistent(song) }
            deleted
        }

    override fun rememberDownloadedMeta(song: Song) {
        localLibrary.rememberDownloadMeta(song)
    }

    private val songDownloader by lazy {
        SongDownloader(
            legacyStorageDenied = {
                Build.VERSION.SDK_INT <= 28 &&
                    appContext.checkCallingOrSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            },
            requestLegacyStoragePermission = { onResult ->
                val host = AppHost.current
                if (host == null) {
                    onResult(null)
                } else {
                    host.requestMediaPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) { granted ->
                        onResult(granted)
                    }
                }
            },
            tryEnqueue = { key -> queuedDownloads.add(key) },
            dequeue = { key -> queuedDownloads.remove(key) },
            isAlreadyStored = { song -> withContext(Dispatchers.IO) { localLibrary.uriFor(song) } != null },
            resolveUrl = { song, qualityLevel ->
                resolveUrl(song, updatePlaybackQuality = false, qualityLevel = qualityLevel)
            },
            download = { song, url -> localLibrary.download(song, url) },
            markDownloaded = { song -> localLibrary.markDownloaded(song) },
            onDownloaded = { song ->
                // 下载完成即并行预取逐字歌词，成功后写入 filesDir 下的持久歌词库，离线播放也能用。
                scope.launch { onlineLyricEngine.prefetchForDownload(song) }
            },
            notify = { message -> showToast(message) },
            runAsync = { block -> scope.launch { block() } },
            reportFailure = { error ->
                android.util.Log.w("ASMusicDownload", "Download failed: " + error.javaClass.simpleName)
            },
        )
    }

    override fun downloadSongs(
        songs: List<Song>,
        qualityLevel: String?,
    ) {
        songDownloader.enqueue(songs, qualityLevel)
    }

    private suspend fun localPlaybackUri(song: Song): String? =
        withContext(Dispatchers.IO) {
            localLibrary.playbackUri(song)
        }

    private val probeHttp =
        OkHttpClient
            .Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(9, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

    /** Up-next list, filled by [playFrom] so the capsule's prev/next buttons work. */
    private var queue: List<Song> = emptyList()

    /** 心动模式的窗口 / 预取池 / 进入前快照都在 HeartModeSession 里。 */
    private val heartModeSession = HeartModeSession()

    /** 最近播放过的歌曲，用于去重。 */
    private val recentPlayed = ArrayDeque<Long>()
    private var queueIndex = 0
    private val queueController = PlaybackQueueController()
    private val qualitySwitchGate = PlaybackQualitySwitchGate()
    private var playToken = 0
    private var playJob: Job? = null
    private var plannedShuffleIndex: Int? = null
    private val localUnavailableSkips = LocalUnavailableSkipTracker()

    /** Seek requested before the new stream finished resolving. */
    private var pendingSeekMs: Long? = null
    private val playSession = PlaySessionTracker()

    /** Called on the main thread when ExoPlayer actually starts/stops producing audio. */
    fun onPlayerPlayingChanged(playing: Boolean) {
        if (playing) localUnavailableSkips.reset()
        persistPlayProgress(playSession.setPlaying(playing))
        // Pause / stop / error: save immediately so a later cold start resumes here.
        if (!playing) writeCurrentPlayback()
    }

    /** Called on the main thread from the 500ms playback ticker while playing. */
    fun onPlayerPlaybackTick() {
        persistPlayProgress(playSession.tick())
        val now = System.currentTimeMillis()
        if (PlaybackPersistencePolicy.shouldPersistProgress(
                now,
                playbackSnapshotPersister.lastPersistAt,
                st.playing,
            )
        ) {
            writeCurrentPlayback(now)
        }
    }

    private val playbackSnapshotPersister by lazy {
        PlaybackSnapshotPersister(
            currentSong = { st.currentSong },
            queue = { queue },
            queueIndex = { queueIndex },
            playMode = { st.playMode },
            positionMs = { st.positionMs },
            qualityOverride = { st.qualityOverride },
            currentQualityLevel = { st.currentQuality?.level },
            source = {
                PlaybackSourceContext(
                    heartMode = st.heartMode,
                    heartModeFromHome = st.heartModeFromHome,
                    heartSavedQueue = heartModeSession.savedQueue.orEmpty(),
                    heartSavedIndex = heartModeSession.savedIndex,
                )
            },
            writeJson = { json -> config.playbackSnapshotJson = json },
            now = { System.currentTimeMillis() },
        )
    }

    private val playbackSnapshotRestorer: PlaybackSnapshotRestorer by lazy {
        PlaybackSnapshotRestorer(
            inputs = {
                PlaybackSnapshotRestorer.Inputs(
                    hasCurrentSong = st.currentSong != null,
                    rawSnapshotJson = config.playbackSnapshotJson,
                    legacySongJson = config.lastSongJson,
                    legacyQueueJson = config.lastQueueJson,
                    legacyQueueIndex = config.lastQueueIndex,
                    legacyPositionMs = config.lastSongPosMs,
                    legacyPlayMode = config.playMode,
                )
            },
            decodeSong = { raw -> runCatching { songFromJson(JSONObject(raw)) }.getOrNull() },
            applySnapshot = { snapshot ->
                val saved = snapshot.currentSong
                st.currentSong = saved
                st.durationMs = saved.durationMs
                st.positionMs = snapshot.positionMs
                st.playing = false
                st.playMode = snapshot.playMode
                queue = snapshot.queue
                queueIndex = snapshot.queueIndex
                queueController.reset(queue.size, queueIndex, st.playMode)
                st.playQueue = queue
                st.queueIndex = queueIndex
                st.qualityOverride = snapshot.qualityOverride
                st.currentQuality =
                    snapshot.currentQualityLevel?.let {
                        SongQuality(AudioQuality.from(it))
                    }
                val context = snapshot.source
                st.heartMode = context.heartMode
                st.heartModeFromHome = context.heartModeFromHome
                heartModeSession.restoreSnapshot(context.heartSavedQueue, context.heartSavedIndex)
            },
        )
    }

    private val stateRestorer by lazy {
        StateRestorer(config, st) { BatteryAssist.isFullyAllowed(appContext) }
    }

    /** Event-driven persistence of the complete playback snapshot. */
    private fun writeCurrentPlayback(now: Long = System.currentTimeMillis()) {
        playbackSnapshotPersister.write(now)
    }

    private fun persistPlayProgress(progress: ActivePlay?) {
        if (progress == null) return
        scope.launch {
            withContext(Dispatchers.IO) {
                cache.savePlay(
                    PlayRecord(
                        song = progress.song,
                        at = progress.startedAtWall,
                        sessionId = progress.sessionId,
                        playedMs = progress.playedMs,
                    ),
                )
            }
            st.recentSongs = withContext(Dispatchers.IO) { cache.recentSongs(20) }
        }
    }

    private data class ScriptCandidate(
        val url: String,
        val latencyMs: Long,
        val qualityLevel: String,
        val sourceId: String,
    )

    /** Resolved LX script URLs, valid for a short window to avoid re-running the script. */
    private val scriptUrlCache = java.util.concurrent.ConcurrentHashMap<String, CachedStream>()

    /**
     * 脚本导入 / 持久化 / 启用删除都在 ScriptRepository 里；脚本变化时清掉解析缓存，
     * 并把当前启用的脚本同步到 node_sources，避免刚启用脚本就被自检报「脚本文件缺失」。
     */
    private val scriptRepository =
        ScriptRepository(config) {
            scriptUrlCache.clear()
            runCatching { sourceScriptWriter.rewrite(config.scripts) }
        }

    init {
        // Called by MusicPlayer.toggle() after a network/IO error. Re-resolve the
        // current song and resume from where playback was interrupted.
        player.resumeRetry = {
            val song = st.currentSong
            if (song != null) {
                if (song.platform == MusicPlatform.Local) {
                    // 本地文件恢复后重试：重新走本地校验与“文件不可用”自动跳过链路。
                    localUnavailableSkips.reset()
                    start(song)
                } else {
                    val quality = targetQualityLevel()
                    scriptUrlCache.remove("${song.id}:$quality")
                    val position = st.positionMs
                    scope.launch {
                        val tResolve = System.currentTimeMillis()
                        val outcome = withContext(Dispatchers.IO) { resolveUrlOutcome(song) }
                        val url = outcome.stream?.url
                        timingLog(
                            "resolve song=${song.id} ${System.currentTimeMillis() - tResolve}ms url=${if (url.isNullOrBlank()) "null" else "ok"}",
                        )
                        if (url.isNullOrBlank()) {
                            showToast(OfficialStreamPolicy.failureMessage(song.platform, outcome.failure))
                        } else {
                            player.playUrl(song, url, quality)
                            player.seek(position)
                            st.positionMs = position
                        }
                    }
                }
            }
        }
    }

    // 恢复 / 导出 / 限流落盘都在 PlatformIndexStore 里，这里只做转发。
    private val platformIndexStore = PlatformIndexStore(config)

    /**
     * 平台索引落盘：搜索一次会带来几十首非网易云歌曲，限流到 30 秒写一次。
     *
     * 只覆盖 [onSongRemembered]，不覆盖 `rememberSong`，
     * 保证 `state.songCache` 与索引在 Android 上始终一起写入。
     */
    override fun onSongRemembered(song: Song) {
        platformIndexStore.onSongRemembered(st, song)
    }

    // 偏好读写都在 SearchPrefsStore 里；这里只做 MusicState 变更后的持久化触发。
    private val searchPrefs = SearchPrefsStore(config)

    override fun addSearchHistory(query: String) {
        super.addSearchHistory(query)
        searchPrefs.persistHistory(st)
    }

    override fun removeSearchHistory(query: String) {
        super.removeSearchHistory(query)
        searchPrefs.persistHistory(st)
    }

    override fun clearSearchHistory() {
        super.clearSearchHistory()
        searchPrefs.persistHistory(st)
    }

    override fun setAvatarSource(source: AvatarSource) {
        super.setAvatarSource(source)
        searchPrefs.persistAvatarSource(source.encode())
    }

    override suspend fun localImage(path: String): ImageBitmap? =
        withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        }

    override fun setPlatformSearchEnabled(
        platform: MusicPlatform,
        enabled: Boolean,
    ) {
        super.setPlatformSearchEnabled(platform, enabled)
        searchPrefs.persistPlatforms(st)
    }

    /** true = 该 id 属于非网易云平台，不能拿去请求网易云接口（否则会拿到别人的歌词/评论）。 */
    private fun isForeignSong(id: Long): Boolean = (st.platformIndex[id]?.platform ?: return false) != MusicPlatform.Netease

    fun initState() {
        player.artworkLoader = { song -> playerArtworkProvider.load(song) }
        scope.launch {
            val keys = withContext(Dispatchers.IO) { localLibrary.downloadedKeys() }
            st.addDownloadedKeys(keys)
        }
        st.serverUrl = config.serverUrl
        st.proxyToken = config.proxyToken.orEmpty()
        st.directMode = config.directMode
        st.loggedIn = !config.cookie.isNullOrBlank()
        st.playMode = StateRestorer.playMode(config.playMode)
        st.heartMode = config.heartMode
        // 恢复上次退出前的完整播放快照：底栏播放器常驻显示，但不自动播放。
        val restoreOutcome = playbackSnapshotRestorer.restore()
        if (restoreOutcome is PlaybackSnapshotRestorer.Outcome.Restored) {
            playbackSnapshotPersister.markRestored(
                if (restoreOutcome.fromLegacy) null else restoreOutcome.rawSnapshotJson,
            )
            if (restoreOutcome.fromLegacy) writeCurrentPlayback()
        }
        // No periodic persistence loop: start, song changes, pause, seek, release and
        // 20-second checkpoints while actually playing save state on demand.
        // 内置 Node 与 QQ/酷狗上游改为按需启动：首次脚本解析、QQ/酷狗搜索或登录时
        // 才由对应入口调用 ensureMusicApiReady()，空闲 5 分钟后由 NodeRuntime 自动释放。
        scope.launch(Dispatchers.IO) { runCatching { localPlaylistRepo.list() } }
        platformIndexStore.restore(st)
        accountStore.restore(st)
        searchPrefs.restore(st)
        stateRestorer.restorePreferences()
        // 系统“移除动画”打开时（动画时长缩放为 0）自动等效开启减少动态效果。
        st.systemAnimationsOff = MotionPolicy.systemAnimationsOff(systemAnimatorDurationScale())
        scriptRepository.refresh(st)
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { sourceScriptWriter.rewrite(config.scripts) } }
            st.recentSongs = withContext(Dispatchers.IO) { cache.recentSongs(20) }
            st.cacheInfo =
                withContext(Dispatchers.IO) {
                    cache.info().copy(audioBytes = player.audioCacheBytes())
                }
            // Recover a QR authorization that the UI poller missed.
            if (!st.loggedIn) redeemQr()
            if (st.loggedIn) {
                // Cache first so the avatar appears instantly, then refresh it.
                val cached = runCatching { profile() }.getOrNull()
                st.nickname = cached?.nickname ?: "网易云用户"
                st.avatarUrl = cached?.avatarUrl
                launch {
                    runCatching { api.profile() }.getOrNull()?.let { rememberProfile(it) }
                }
            }
        }
        registerPrefetchNetworkCallback()
    }

    // 逻辑已拆到 LocalPlaylistRepository：加载/落盘/增删改排都在那边，这里只做转发，
    // 保证 MusicBridge 的对外语义（失败返回 false 且不改内存）不变。
    private val localPlaylistRepo by lazy {
        LocalPlaylistRepository(localPlaylistStore, st) { cache.read(LEGACY_LOCAL_PLAYLISTS_KEY)?.toString() }
    }

    override suspend fun localPlaylists(): List<LocalPlaylist> = localPlaylistRepo.list()

    override suspend fun createLocalPlaylist(name: String): LocalPlaylist? = localPlaylistRepo.create(name)

    override suspend fun createSourcedLocalPlaylist(
        name: String,
        originId: String,
        metadata: Map<String, String>,
        songs: List<Song>,
        coverUrl: String?,
    ): LocalPlaylist? = localPlaylistRepo.createSourced(name, originId, metadata, songs, coverUrl)

    override suspend fun replaceLocalPlaylistSongs(
        id: String,
        songs: List<Song>,
        metadata: Map<String, String>?,
    ): Boolean = localPlaylistRepo.replaceSongs(id, songs, metadata)

    override suspend fun updateLocalPlaylistMetadata(
        id: String,
        metadata: Map<String, String>,
    ): Boolean = localPlaylistRepo.updateMetadata(id, metadata)

    override suspend fun renameLocalPlaylist(
        id: String,
        name: String,
    ): Boolean = localPlaylistRepo.rename(id, name)

    override suspend fun deleteLocalPlaylist(id: String): Boolean = localPlaylistRepo.delete(id)

    override suspend fun addSongsToLocalPlaylist(
        id: String,
        songs: List<Song>,
    ): Boolean = localPlaylistRepo.addSongs(id, songs)

    override suspend fun removeSongsFromLocalPlaylist(
        id: String,
        songKeys: Set<String>,
    ): Boolean = localPlaylistRepo.removeSongs(id, songKeys)

    override suspend fun reorderLocalPlaylist(
        id: String,
        orderedSongKeys: List<String>,
    ): Boolean = localPlaylistRepo.reorder(id, orderedSongKeys)

    override suspend fun reorderLocalPlaylists(orderedIds: List<String>): Boolean = localPlaylistRepo.reorderPlaylists(orderedIds)

    override fun localPlaylistContains(
        id: String,
        song: Song,
    ): Boolean = localPlaylistRepo.contains(id, song)

    // 目标枚举、成员缓存与收藏/取消都在 CollectRepository 里；远端能力以回调注入。
    private val collectRepository by lazy {
        CollectRepository(
            state = st,
            localPlaylists = localPlaylistRepo,
            personalPlaylists = { personalPlaylists() },
            playlistSongsResult = { id -> playlistSongsResult(id) },
            likeSong = { id, like -> likeSong(id, like) },
        )
    }

    override suspend fun collectTargets(song: Song): List<CollectRow> = collectRepository.targets(song)

    override suspend fun collectTo(
        song: Song,
        row: CollectRow,
        add: Boolean,
    ): CollectOutcome = collectRepository.collectTo(song, row, add)

    // 平台分流、Node 门控与各平台调用都在 PlatformDetailRepository 里；网易云歌词/评论复用本类带缓存的入口。
    private val platformDetailRepository by lazy {
        PlatformDetailRepository(
            appContext = appContext,
            state = st,
            ensureNodeReady = { platform -> ensureMusicApiReady(platform) },
            neteaseLyric = { id -> lyric(id) },
            neteaseComments = { id -> comments(id) },
            kugouAuth = { kugouSession.cookieParam(config.cookieKg) },
        )
    }

    override suspend fun albumDetail(
        platform: MusicPlatform,
        sourceId: String,
    ): PlatformAlbum? = platformDetailRepository.albumDetail(platform, sourceId)

    override suspend fun artistDetail(
        platform: MusicPlatform,
        sourceId: String,
    ): PlatformArtist? = platformDetailRepository.artistDetail(platform, sourceId)

    override suspend fun lyricFor(song: Song): List<LyricLine>? {
        if (song.platform == MusicPlatform.Local) return null
        val query = LyricQuery.from(song) ?: return null
        return onlineLyricEngine.load(query).bundle?.lines
    }

    override suspend fun commentsFor(song: Song): List<CommentItem> = platformDetailRepository.commentsFor(song)

    // 并发请求、超时保护、合并去重（SearchMerger）与聚合缓存都在 SearchAggregator 里。
    private val searchAggregator by lazy {
        SearchAggregator(
            readCache = { key -> cache.read(key, TTL_DAY) },
            writeCache = { key, data -> cache.write(key, data) },
            rememberSongs = { songs -> this@MusicBridgeImpl.rememberSongs(songs) },
            searchNetease = { q -> search(q) },
            ensureNodeReady = { platform -> ensureMusicApiReady(platform) },
            searchQq = { q -> NodeSearch.qq(q)?.let { SearchResults(songs = it) } },
            searchKugou = { q -> NodeSearch.kugouResults(q, cookie = kugouSession.cookieParam(config.cookieKg)) },
            effectivePlatforms = { effectiveSearchPlatforms() },
            log = { line -> timingLog(line) },
        )
    }

    override suspend fun searchMulti(
        query: String,
        platforms: List<MusicPlatform>,
    ): SearchResults = searchAggregator.searchMulti(query, platforms)

    override suspend fun search(q: String): SearchResults {
        if (q.isBlank()) return SearchResults()
        // v3 key: entries written before covers / artist portraits were resolved are stale.
        val key = "search3:${q.trim().lowercase()}"
        cache.read(key, TTL_DAY)?.let { cached ->
            val value = searchFromJson(cached)
            if (!value.isEmpty) {
                cacheFirst.refreshInBackground(key, fetch = { api.search(q) }, encode = { searchToJson(it) })
                return value
            }
        }
        val fresh = api.search(q)
        if (fresh != null && !fresh.isEmpty) {
            cache.write(key, searchToJson(fresh))
            return fresh
        }
        cache.read(key)?.let { stale ->
            val value = searchFromJson(stale)
            if (!value.isEmpty) return value
        }
        // 生产链路不再用演示歌曲兜底：没有真实结果时把失败原因交给页面展示。
        return SearchResults(
            platformErrors =
                listOf(
                    SearchPlatformError(MusicPlatform.Netease, "网易云搜索失败，请检查网络或稍后重试"),
                ),
        )
    }

    override suspend fun newReleases(): List<Playlist> = cacheFirst.cachedPlaylists("newsong", emptyList()) { api.newReleases() }

    override suspend fun newAlbums(
        offset: Int,
        limit: Int,
    ): List<Playlist> {
        val cacheKey = if (offset == 0 && limit == 12) "newalbum" else "newalbum:$offset:$limit"
        return cacheFirst.cachedPlaylists(cacheKey, emptyList()) { api.newAlbums(offset = offset, limit = limit) }
    }

    override suspend fun hotPlaylists(
        offset: Int,
        limit: Int,
    ): List<Playlist> {
        val cacheKey = if (offset == 0 && limit == 12) "hotplaylists" else "hotplaylists:$offset:$limit"
        return cacheFirst.cachedPlaylists(cacheKey, emptyList()) { api.hotPlaylists(offset = offset, limit = limit) }
    }

    override suspend fun dailySongs(): List<Song> = cacheFirst.cachedSongs("daily", ttlMs = TTL_DAY) { api.dailySongs() }.orEmpty()

    override suspend fun toplists(): List<Playlist> = cacheFirst.cachedPlaylists("toplists", emptyList()) { api.toplists() }

    private val songDetailRepository by lazy {
        SongDetailRepository(
            readCache = { key, maxAgeMs -> cache.read(key, maxAgeMs) },
            writeCache = { key, data -> cache.write(key, data) },
            refreshSongInBackground = { key, fetch ->
                cacheFirst.refreshInBackground(key, fetch = fetch, encode = { songToJson(it) })
            },
            localSong = { id -> localLibrary.song(id) },
            currentSong = { st.currentSong },
            isForeignSong = { id -> isForeignSong(id) },
            fetchAlbumDescription = { id -> api.albumDescription(id) },
            fetchArtistInfo = { id -> api.artistInfo(id) },
            fetchSongDetailResult = { id -> api.songDetailResult(id) },
        )
    }

    override suspend fun albumDescription(id: Long): String? = songDetailRepository.albumDescription(id)

    override suspend fun playlistDisplayOrder(): List<String> = config.playlistDisplayOrder

    override suspend fun savePlaylistDisplayOrder(keys: List<String>): Boolean {
        config.playlistDisplayOrder = keys
        return true
    }

    override suspend fun personalPlaylists(): List<Playlist> =
        // v2: playlist entries now carry owned / subscribed flags; older caches cannot tell own playlists from collected ones.
        cacheFirst.cachedPlaylists("myplaylists:v2", emptyList()) { api.personalPlaylists() }

    override suspend fun playlistSongs(id: Long): List<Song> = playlistSongsResult(id).value

    private val playlistRepository by lazy {
        PlaylistRepository(
            readCache = { key, maxAgeMs -> cache.read(key, maxAgeMs) },
            writeCache = { key, data -> cache.write(key, data) },
            refreshInBackground = { key, fetch ->
                cacheFirst.refreshInBackground(key, fetch = fetch, encode = { songsToJson(it) })
            },
            todayCards = { todayCards() },
            fetchPlaylistSongs = { id -> api.playlistSongs(id) },
        )
    }

    override suspend fun playlistSongsResult(id: Long): MusicLoadResult<List<Song>> = playlistRepository.playlistSongsResult(id)

    private val onlinePlaylistRepository by lazy {
        OnlinePlaylistRepository(
            loggedIn = { !config.cookie.isNullOrBlank() },
            createPlaylistInCloud = { name -> api.createPlaylist(name) },
            addSongInCloud = { playlistId, songId -> api.addSongToPlaylist(playlistId, songId) },
            removeSongInCloud = { playlistId, songId -> api.removeSongFromPlaylist(playlistId, songId) },
            reorderSongsInCloud = { playlistId, orderedIds -> api.reorderPlaylistSongs(playlistId, orderedIds) },
            setSubscribedInCloud = { playlistId, subscribe -> api.setPlaylistSubscribed(playlistId, subscribe) },
            fetchSubscribed = { playlistId -> api.playlistSubscribed(playlistId) },
            invalidatePlaylist = { playlistId ->
                cache.remove("pl:$playlistId")
                collectRepository.invalidatePlaylist(playlistId)
            },
            invalidatePersonalPlaylists = {
                cache.remove("myplaylists")
                cache.remove("myplaylists:v2")
            },
        )
    }

    override suspend fun createOnlinePlaylist(name: String): Playlist? {
        val id = onlinePlaylistRepository.create(name) ?: return null
        val fresh =
            withContext(Dispatchers.IO) {
                runCatching { api.personalPlaylists() }.getOrNull()
            }
        if (!fresh.isNullOrEmpty()) cache.write("myplaylists:v2", playlistsToJson(fresh))
        return fresh?.firstOrNull { it.id == id }
            ?: Playlist(
                id = id,
                name = name.trim(),
                subtitle = "我的歌单",
                songCount = 0,
                kind = PlaylistKind.Custom,
                owned = true,
            )
    }

    override suspend fun addSongToOnlinePlaylist(
        playlistId: Long,
        song: Song,
    ): Boolean {
        if (song.platform != MusicPlatform.Netease) return false
        val songId = song.sourceId.toLongOrNull()?.takeIf { it > 0L } ?: song.id.takeIf { it > 0L } ?: return false
        return onlinePlaylistRepository.addSong(playlistId, songId)
    }

    override suspend fun removeSongFromOnlinePlaylist(
        playlistId: Long,
        song: Song,
    ): Boolean {
        if (song.platform != MusicPlatform.Netease) return false
        val songId = song.sourceId.toLongOrNull()?.takeIf { it > 0L } ?: song.id.takeIf { it > 0L } ?: return false
        return onlinePlaylistRepository.removeSong(playlistId, songId)
    }

    override suspend fun reorderOnlinePlaylist(
        playlistId: Long,
        orderedSongIds: List<Long>,
    ): Boolean = onlinePlaylistRepository.reorder(playlistId, orderedSongIds)

    override suspend fun setPlaylistSubscribed(
        playlistId: Long,
        subscribe: Boolean,
    ): Boolean = onlinePlaylistRepository.setSubscribed(playlistId, subscribe)

    override suspend fun playlistSubscribed(playlistId: Long): Boolean? = onlinePlaylistRepository.subscribed(playlistId)

    override suspend fun albumSongs(id: Long): List<Song>? = cacheFirst.cachedSongs("al:$id", allowEmpty = true) { api.albumSongs(id) }

    override suspend fun artistInfo(id: Long): ArtistInfo? = songDetailRepository.artistInfo(id)

    override suspend fun artistSongs(id: Long): List<Song> =
        cacheFirst.cachedSongs("artist:$id", ttlMs = TTL_WEEK) { api.artistSongs(id) } ?: emptyList()

    private val todayCardsRepository by lazy {
        TodayCardsRepository(
            state = st,
            fetchDaily = { dailySongs() },
            fetchPersonalPlaylists = { personalPlaylists() },
            fetchNewReleases = { newReleases() },
        )
    }

    override suspend fun todayCards(): List<Playlist> = todayCardsRepository.todayCards()

    override suspend fun songDetail(id: Long): Song? = songDetailResult(id).value

    override suspend fun songDetailResult(id: Long): MusicLoadResult<Song?> = songDetailRepository.songDetailResult(id)

    override suspend fun lyric(id: Long): List<LyricLine> = lyricResult(id).value

    private val onlineLyricEngine by lazy {
        val lyricHttp = OkHttpLyricHttp()
        OnlineLyricEngine(
            cacheStore = MusicCacheLyricStore(cache),
            library = LyricLibrary(File(appContext.filesDir, "lyric_library")),
            providers =
                listOf(
                    NeteaseLyricProvider(
                        http = lyricHttp,
                        fetchById = { id -> api.lyricResult(id) },
                        searchSongs = { keyword -> api.search(keyword)?.songs.orEmpty() },
                    ),
                    QqLyricProvider(lyricHttp),
                    KugouLyricProvider(lyricHttp),
                    AmllLyricProvider(lyricHttp),
                ),
            isDownloaded = { query -> query.songKey in st.downloadedSongKeys },
            isOnline = { LyricConnectivity.isOnline(appContext) },
            workerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        )
    }

    override suspend fun lyricResult(id: Long): MusicLoadResult<List<LyricLine>> {
        val song =
            st.currentSong?.takeIf { it.id == id }
                ?: queue.firstOrNull { it.id == id }
                ?: Song(id = id, name = "", artist = "", platform = MusicPlatform.Netease, sourceId = id.toString())
        if (song.platform == MusicPlatform.Local) return MusicLoadResult(emptyList())
        val query = LyricQuery.from(song) ?: return MusicLoadResult(emptyList())
        val load = onlineLyricEngine.load(query)
        return MusicLoadResult(load.bundle?.lines.orEmpty(), load.error)
    }

    private val songExtrasRepository by lazy {
        SongExtrasRepository(
            state = st,
            isForeignSong = { id -> isForeignSong(id) },
            readCache = { key, maxAgeMs -> cache.read(key, maxAgeMs) },
            writeCache = { key, data -> cache.write(key, data) },
            refreshCommentsInBackground = { key, fetch ->
                cacheFirst.refreshInBackground(key, fetch = fetch, encode = { commentsToJson(it) })
            },
            fetchComments = { id -> api.comments(id) },
            fetchAllComments = { id -> api.allComments(id) },
            fetchQualities = { id -> api.songQualities(id) },
        )
    }

    override suspend fun comments(id: Long): List<CommentItem> = songExtrasRepository.comments(id)

    override suspend fun allComments(id: Long): List<CommentItem> = songExtrasRepository.allComments(id)

    override suspend fun songQualities(id: Long): List<SongQuality> = songExtrasRepository.songQualities(id)

    private val networkMonitor by lazy {
        NetworkStateMonitor(appContext) {
            scope.launch {
                if (NetworkPolicy.shouldReschedulePrefetch(
                        prefetchNext = st.prefetchNext,
                        playing = st.playing,
                        hasCurrentSong = st.currentSong != null,
                    )
                ) {
                    st.currentSong?.let { schedulePrefetchNext(it) }
                }
            }
        }
    }

    private fun isWifi(): Boolean = networkMonitor.isWifi()

    /** Background prefetch only runs on unmetered networks (Wi-Fi / Ethernet / unmetered VPN). */
    private fun isUnmeteredNetwork(): Boolean = networkMonitor.isUnmeteredNetwork()

    private fun registerPrefetchNetworkCallback() = networkMonitor.registerPrefetchCallback()

    private fun unregisterPrefetchNetworkCallback() = networkMonitor.unregisterPrefetchCallback()

    private fun defaultQualityLevel(): String = QualityPolicy.defaultLevel(isWifi(), st.wifiQuality, st.mobileQuality)

    private fun targetQualityLevel(): String = QualityPolicy.targetLevel(st.qualityOverride, isWifi(), st.wifiQuality, st.mobileQuality)

    private val socialProfileRepository by lazy {
        SocialProfileRepository(
            readCache = { key, maxAgeMs -> cache.read(key, maxAgeMs) },
            writeCache = { key, data -> cache.write(key, data) },
            refreshSocialInBackground = { key, fetch ->
                cacheFirst.refreshInBackground(
                    key,
                    fetch = fetch,
                    encode = { socialToJson(it) },
                    keepWhenEmpty = true,
                )
            },
            refreshProfileInBackground = { key, fetch ->
                cacheFirst.refreshInBackground(key, fetch = fetch, encode = { profileToJson(it) })
            },
            isForeignSong = { id -> isForeignSong(id) },
            fetchSongSocial = { id -> api.songSocial(id) },
            fetchProfile = { api.profile() },
            onProfileResolved = { p -> rememberProfile(p) },
        )
    }

    override suspend fun songSocial(id: Long): SongSocial? = socialProfileRepository.songSocial(id)

    private val statsRepository by lazy {
        StatsRepository(
            localStats = { withContext(Dispatchers.IO) { cache.localStats() } },
            remoteStats = { cacheFirst.remoteStats() },
            loggedIn = { st.loggedIn },
        )
    }

    override suspend fun stats(): PlayStats = statsRepository.stats()

    override suspend fun profile(): UserProfile? = socialProfileRepository.profile()

    /** Keep the app-wide avatar / nickname in sync whenever the profile is resolved. */
    private fun rememberProfile(p: UserProfile): UserProfile {
        st.avatarUrl = p.avatarUrl
        if (p.nickname.isNotBlank()) st.nickname = p.nickname
        return p
    }

    private val playerArtworkProvider by lazy {
        PlayerArtworkProvider(
            context = appContext,
            loadImage = { url, maxEdge -> imageRepository.image(url, maxEdge) },
        )
    }

    private val imageRepository by lazy {
        ImageRepository(
            scope = scope,
            readCache = { url, maxEdge -> cache.image(url, maxEdge) },
            writeCache = { url, bitmap -> cache.putImage(url, bitmap) },
            fetchRemote = { url, maxEdge -> api.image(url, maxEdge) },
        )
    }

    override suspend fun image(
        url: String,
        maxEdge: Int,
    ): ImageBitmap? = imageRepository.image(url, maxEdge)

    override suspend fun coverPalette(url: String): List<Int>? = imageRepository.coverPalette(url)

    private val posterShareLauncher: PosterShareLauncher by lazy {
        PosterShareLauncher(
            scope = scope,
            loadImage = { url -> image(url)?.asAndroidBitmap() },
            avatarUrl = { st.avatarUrl },
            nickname = { st.nickname },
            posterConfig = { st.posterConfig },
            render = { song, line, translation, cover, avatar, nickname, config ->
                LyricPoster.render(
                    songName = song.name,
                    artist = song.artist,
                    album = song.album,
                    line = line,
                    translation = translation,
                    cover = cover,
                    avatar = avatar,
                    nickname = nickname,
                    posterConfig = config,
                )
            },
            share = { poster -> posterSharer.sharePosterBitmap(poster) },
            toast = { message -> showToast(message) },
        )
    }

    override fun shareLyricPoster(
        song: Song,
        line: String?,
        translation: String?,
    ) {
        posterShareLauncher.shareLyricPoster(song, line, translation)
    }

    /** 海报落盘与系统分享 Intent 的构造都在 LyricPosterSharer 里。 */
    private val posterSharer by lazy {
        LyricPosterSharer(appContext) { intent -> appContext.startActivity(intent) }
    }

    // 缓存优先 / 后台静默刷新 / 失败回落旧缓存都在 CacheFirstLoader 里。
    private val cacheFirst by lazy {
        CacheFirstLoader(
            cache = cache,
            fetchStats = { api.stats() },
            launchBackground = { block -> scope.launch(Dispatchers.IO) { block() } },
        )
    }

    private val neteaseChannel by lazy { NeteaseQrChannel(this) }
    private val qqChannel by lazy {
        NodeQrChannel(
            MusicPlatform.QQMusic,
            "http://127.0.0.1:32124",
            ::onPlatformConfirmed,
            ::onPlatformLogout,
        ) { ensureMusicApiReady(MusicPlatform.QQMusic) }
    }
    private val kugouChannel by lazy {
        NodeQrChannel(
            MusicPlatform.Kugou,
            "http://127.0.0.1:32125",
            ::onPlatformConfirmed,
            ::onPlatformLogout,
        ) { ensureMusicApiReady(MusicPlatform.Kugou) }
    }

    override fun loginChannel(platform: MusicPlatform): PlatformLoginChannel? =
        when (platform) {
            MusicPlatform.Netease -> neteaseChannel
            MusicPlatform.QQMusic -> qqChannel
            MusicPlatform.Kugou -> kugouChannel
            MusicPlatform.Local -> null
        }

    /**
     * 把本地保存的 QQ 凭据推回 Node 服务，并顺手刷新昵称/头像。
     * 具体流程在 QqProfileSyncer 里。
     */
    private val qqProfileSyncer by lazy {
        QqProfileSyncer(
            readCookie = { config.cookieTx },
            pushCookie = { cookie ->
                NodeHttp.postJson(
                    "http://127.0.0.1:32124/asmusic/restore",
                    JSONObject().put("cookie", cookie).toString(),
                )
            },
            fetchUser = { NodeHttp.get("http://127.0.0.1:32124/asmusic/user") },
            currentAccount = { st.accountOf(MusicPlatform.QQMusic) },
            saveAccount = { account -> upsertAccount(account) },
        )
    }

    /**
     * 酷狗设备标识 dfid：首次酷狗就绪时向 `/register/dev` 注册并持久化，
     * 之后搜索 / 取流 / 详情都把 `dfid` 与登录 cookie（`cookie_kg`）合并成 Authorization 头。
     */
    private val kugouSession by lazy {
        KugouNodeSession(
            readDfid = { config.kgDfid },
            writeDfid = { value -> config.kgDfid = value },
            register = {
                NodeHttp.get("http://127.0.0.1:32125/register/dev?_t=" + System.currentTimeMillis())
            },
        )
    }

    private val nodeReadiness by lazy {
        NodeReadinessChecker(
            ensureNode = { NodeRuntime.ensure(appContext) },
            nodeLastError = { NodeRuntime.lastError },
            fetchHealth = { NodeHttp.get("http://127.0.0.1:32123/health") },
            syncQqProfile = { qqProfileSyncer.sync() },
            prepareKugou = { kugouSession.ensureDfid() },
            delay = { ms -> delay(ms) },
        )
    }

    /**
     * 确保内置 Node 服务在跑，并等目标平台的上游就绪（最多约 10 秒）。
     *
     * NodeRuntime.ensure 会顺带解压 music-api.zip；上游两个 HTTP 服务是异步启动的，
     * 所以这里继续轮询 /health，直到该平台变成 ready（down / missing 立即失败）。
     */
    private suspend fun ensureMusicApiReady(platform: MusicPlatform): Boolean =
        withContext(Dispatchers.IO) { nodeReadiness.awaitReady(platform) }

    private val platformAccountSession by lazy {
        PlatformAccountSession(
            saveCookieTx = { value -> config.cookieTx = value },
            saveCookieKg = { value -> config.cookieKg = value },
            upsertAccount = { account -> upsertAccount(account) },
            logoutPlatform = { platform -> logoutPlatform(platform) },
            notify = { message -> showToast(message) },
            now = { System.currentTimeMillis() },
        )
    }

    /** QQ / 酷狗 确认登录后的收尾：存凭据、写账号、提示。 */
    private fun onPlatformConfirmed(
        platform: MusicPlatform,
        status: QrLoginStatus,
    ) {
        // 切换 / 确认平台账号后旧的签名 URL 不再保证有效，清掉取流缓存。
        scriptUrlCache.clear()
        platformAccountSession.onConfirmed(platform, status)
    }

    private fun onPlatformLogout(platform: MusicPlatform) {
        scriptUrlCache.clear()
        platformAccountSession.onLogout(platform)
    }

    // 恢复 / 序列化都在 AccountStore 里。
    private val accountStore = AccountStore(config)

    override fun upsertAccount(account: PlatformAccount) {
        super.upsertAccount(account)
        accountStore.save(st)
    }

    override suspend fun qrKey(): String? = api.qrKey()

    override suspend fun qrImage(key: String): ImageBitmap? = api.qrImage(key)

    override suspend fun qrCheck(key: String): QrStatus = api.qrCheck(key)

    private val neteaseAccountSession by lazy {
        NeteaseAccountSession(
            saveCookie = { value -> config.cookie = value },
            clearCache = {
                cache.clearData()
                scriptUrlCache.clear()
            },
            fetchProfile = { api.profile() },
            setLoggedIn = { value -> st.loggedIn = value },
            setNickname = { value -> st.nickname = value },
            setAvatarUrl = { value -> st.avatarUrl = value },
            upsertAccount = { account -> upsertAccount(account) },
            logoutPlatform = { platform -> logoutPlatform(platform) },
            notify = { message -> showToast(message) },
            refreshCacheInfo = { st.cacheInfo = withContext(Dispatchers.IO) { cache.info() } },
            now = { System.currentTimeMillis() },
        )
    }

    override suspend fun applyCookie(cookie: String) {
        neteaseAccountSession.applyCookie(cookie)
    }

    private val qrRedeemSession by lazy {
        QrRedeemSession(
            readKey = { config.lastQrKey },
            saveKey = { value -> config.lastQrKey = value },
            checkQr = { key -> api.qrCheck(key) },
            applyCookie = { cookie -> applyCookie(cookie) },
        )
    }

    override fun rememberQrKey(key: String) {
        qrRedeemSession.remember(key)
    }

    override suspend fun redeemQr(): Boolean = qrRedeemSession.redeem()

    override suspend fun logout() {
        neteaseAccountSession.logout()
    }

    override fun play(song: Song) {
        cancelQualitySwitch()
        localUnavailableSkips.reset()
        val entry = QueueEntryPolicy.single(song)
        queue = entry.queue
        queueIndex = entry.index
        queueController.reset(queue.size, queueIndex, st.playMode)
        start(song)
    }

    override fun playFrom(
        songs: List<Song>,
        song: Song,
    ) {
        cancelQualitySwitch()
        localUnavailableSkips.reset()
        leaveHeartModeForNewQueue()
        // Picking a song from a list always replaces the up-next queue, even when
        // that very song is already the loaded one.
        val entry = QueueEntryPolicy.fromList(songs, song)
        queue = entry.queue
        queueIndex = entry.index
        queueController.reset(queue.size, queueIndex, st.playMode)
        st.playQueue = queue
        st.queueIndex = queueIndex
        persistPlaybackQueue()
        refreshPlannedShuffleIndex()
        if (QueueEntryPolicy.shouldResumeInsteadOfRestart(st.currentSong?.id, song.id)) {
            // Never restart a track that is already loaded: only resume when paused.
            // 冷启动恢复出的歌曲还没有媒体项，必须走 toggle() 的重新起播链路。
            if (!st.playing) toggle()
            return
        }
        start(song)
    }

    private val playbackStarter: PlaybackStarter by lazy {
        PlaybackStarter(
            scope = scope,
            output =
                object : PlaybackOutput {
                    override fun stopNow() = player.stopNow()

                    override fun playLocal(
                        song: Song,
                        uri: String,
                    ) = player.playLocal(song, uri)

                    override fun playCached(
                        song: Song,
                        quality: String,
                    ) = player.playCached(song, quality)

                    override fun playUrl(
                        song: Song,
                        url: String,
                        quality: String,
                    ) = player.playUrl(song, url, quality)

                    override fun seek(ms: Long) = player.seek(ms)

                    override suspend fun hasCompleteCache(
                        songId: Long,
                        quality: String,
                        sizeBytes: Long,
                    ): Boolean = player.hasCompleteCache(songId, quality, sizeBytes)

                    override suspend fun prefetchToCache(
                        songId: Long,
                        quality: String,
                        url: String,
                    ) = player.prefetchToCache(songId, quality, url)
                },
            cancelQualitySwitch = { cancelQualitySwitch() },
            cancelPlayJob = { playJob?.cancel() },
            cancelPrefetch = { prefetchScheduler.cancel() },
            setPlayJob = { playJob = it },
            nextToken = { ++playToken },
            currentToken = { playToken },
            beginProgressSession = { song -> persistPlayProgress(playSession.begin(song)) },
            markStarted = { song ->
                st.currentSong = song
                st.durationMs = song.durationMs
                st.positionMs = 0
                st.playing = true
                writeCurrentPlayback()
                st.playQueue = queue
                st.queueIndex = queueIndex
                persistPlaybackQueue()
                refreshPlannedShuffleIndex()
            },
            clearPendingSeek = { pendingSeekMs = null },
            takePendingSeek = { pendingSeekMs.also { pendingSeekMs = null } },
            prefetchSong = { song -> prefetch(song) },
            localPlaybackUri = { song -> localPlaybackUri(song) },
            targetQuality = { targetQualityLevel() },
            beforeResolve = { song -> st.removeDownloadedKey(song.platformKey) },
            resolveOutcome = { song -> resolveUrlOutcome(song) },
            shouldWaitForCache = { st.waitForCache },
            failureMessage = { song, reason -> OfficialStreamPolicy.failureMessage(song.platform, reason) },
            onPlaybackUnavailable = { message ->
                st.playing = false
                val failedSong = st.currentSong
                if (failedSong != null && failedSong.platform == MusicPlatform.Local) {
                    handleLocalPlaybackUnavailable(failedSong)
                } else {
                    showToast(message)
                }
            },
            onStreamPlayed = { song -> schedulePrefetchNext(song) },
            timingLog = { line -> timingLog(line) },
        )
    }

    private fun start(song: Song) {
        playbackStarter.start(song)
    }

    private val queueNavigator: QueueNavigator by lazy {
        QueueNavigator(
            controller = queueController,
            queue = { queue },
            queueIndex = { queueIndex },
            heartMode = { st.heartMode },
            pollHeartNext = { heartModeSession.poll() },
            refillHeart = { refillHeartStream() },
            rememberPlayed = { id -> rememberPlayed(id) },
            setQueueIndex = { queueIndex = it },
            start = { song -> start(song) },
            playMode = { st.playMode },
            persistMode = { mode -> config.playMode = mode.name },
            applyMode = { mode -> st.playMode = mode },
            setPlannedShuffleIndex = { plannedShuffleIndex = it },
            refreshPlannedShuffle = { refreshPlannedShuffleIndex() },
            writeSnapshot = { writeCurrentPlayback() },
        )
    }

    override fun next() {
        localUnavailableSkips.reset()
        queueNavigator.next()
    }

    /** 本地文件不可用时由播放链路内部自动跳到下一首；不重置防循环记录。 */
    private fun skipAfterLocalUnavailable() {
        queueNavigator.next()
    }

    /**
     * 本地歌曲无法读取（授权撤销、SD 卡拔出、文件被移除或损坏）：提示并自动跳到下一首；
     * 队列里没有其他可尝试歌曲或跳转未生效时停下，提示重新扫描或重新授权。
     */
    private fun handleLocalPlaybackUnavailable(song: Song) {
        val shouldSkip = localUnavailableSkips.recordAndShouldSkip(song.id, queue.map { it.id })
        if (!shouldSkip) {
            st.playing = false
            showToast(LocalPlaybackMessages.UNAVAILABLE)
            return
        }
        showToast(LocalPlaybackMessages.skipped(song.name))
        val previousSongId = st.currentSong?.id
        val previousIndex = queueIndex
        skipAfterLocalUnavailable()
        val advanced = st.currentSong?.id != previousSongId || queueIndex != previousIndex
        if (!advanced) {
            st.playing = false
            showToast(LocalPlaybackMessages.UNAVAILABLE)
        }
    }

    /** ExoPlayer 起播或播放中出错：本地歌曲按“文件不可用”提示并自动跳过，其余沿用原错误提示。 */
    fun onPlayerError(message: String) {
        val song = st.currentSong
        if (song != null && song.platform == MusicPlatform.Local) {
            st.playing = false
            handleLocalPlaybackUnavailable(song)
        } else {
            showToast(message)
        }
    }

    private fun rememberPlayed(id: Long) {
        recentPlayed.addLast(id)
        while (recentPlayed.size > 50) recentPlayed.removeFirst()
    }

    override fun enterHeartMode(fromHome: Boolean) {
        if (st.heartMode) return
        if (!st.loggedIn) {
            showToast("需要登录网易云才能使用心动模式")
            return
        }
        heartModeSession.begin(queue, queueIndex)
        heartFillPreferLiked = false
        st.heartMode = true
        st.heartModeFromHome = fromHome
        st.clearHeartRecommended()
        scope.launch {
            fillHeartStream(5)
            // 正在播放的歌曲保持不变，等它播完或用户点下一首再进入心动流；
            // 只有进入时本来就没有当前歌曲，才直接起播第一首心动曲。
            if (st.heartMode && st.currentSong == null) {
                heartModeSession.poll()?.let { first ->
                    rememberPlayed(first.id)
                    start(first)
                }
            }
        }
    }

    override fun exitHeartMode() {
        if (!st.heartMode) return
        if (st.heartModeFromHome) return
        st.heartMode = false
        st.heartModeFromHome = false
        st.clearHeartRecommended()
        val restored = heartModeSession.restore()
        if (restored != null) {
            queue = restored.queue
            queueIndex = restored.index
            queueController.reset(queue.size, queueIndex, st.playMode)
            st.playQueue = queue
            st.queueIndex = queueIndex
            refreshPlannedShuffleIndex()
        }
        writeCurrentPlayback()
    }

    /**
     * 补窗口：按网易云官方「心动模式」的描述，让红心老歌与算法新歌交替出现。
     * 新歌来自心动推荐接口，老歌来自「我喜欢的音乐」；任一侧暂时没有候选时回退到另一侧。
     */
    private suspend fun fillHeartStream(target: Int) {
        while (heartModeSession.needsFill(target)) {
            val pick =
                if (heartFillPreferLiked) {
                    nextLikedOldSong() ?: nextRecommended()
                } else {
                    nextRecommended() ?: nextLikedOldSong()
                } ?: break
            heartFillPreferLiked = !heartFillPreferLiked
            heartModeSession.offer(pick)
        }
    }

    private var heartFillPreferLiked = false
    private var heartPoolLikedOffset = 0

    private suspend fun nextLikedOldSong(): Song? {
        val liked = likedPlaylistSongs()
        if (liked.isEmpty()) return null
        val size = liked.size
        for (step in 0 until size) {
            val index = (heartPoolLikedOffset + step) % size
            val song = liked[index]
            if (song.id != st.currentSong?.id &&
                song.id !in recentPlayed &&
                !heartModeSession.streamContains(song.id)
            ) {
                heartPoolLikedOffset = (index + 1) % size
                st.addHeartRecommended(song.id)
                return song
            }
        }
        return null
    }

    private fun refillHeartStream() {
        if (!st.heartMode) return
        // 窗口已满就不要每次切歌都起协程/打网络，避免持续的后台活动。
        if (!heartModeSession.needsFill(5)) return
        scope.launch { fillHeartStream(5) }
    }

    /**
     * 心动模式进行中需要切到下一首时调用：优先消费心动前瞻窗口，成功起播后继续补窗；
     * 窗口为空则触发补窗并返回 false，由调用方回落到普通队列逻辑。
     */
    private fun advanceHeartStream(): Boolean {
        val next = heartModeSession.poll()
        if (next == null) {
            refillHeartStream()
            return false
        }
        rememberPlayed(next.id)
        start(next)
        refillHeartStream()
        return true
    }

    // 心动模式不再改写播放队列：模式进行时禁用队列与播放模式按钮，退出时恢复进入前的快照。

    private suspend fun nextRecommended(): Song? {
        // 首页卡片进入时还没有播放中的歌曲：用红心歌单/今日推荐里的一首当种子。
        val seed =
            st.currentSong?.id
                ?: heartModeSession.streamTailId()
                ?: heartModeSession.pool.firstOrNull()?.id
                ?: likedSongsCache.firstOrNull()?.id
                ?: runCatching { api.dailySongs()?.firstOrNull()?.id }.getOrNull()
                ?: return null
        val direct = api as? NeteaseDirect ?: return null
        val list = runCatching { direct.heartRecommend(seed) }.getOrNull().orEmpty()
        val pick =
            list.firstOrNull { song ->
                song.id !in recentPlayed &&
                    !heartModeSession.streamContains(song.id) &&
                    st.currentSong?.id != song.id
            } ?: return null
        st.addHeartRecommended(pick.id)
        return pick
    }

    /** 「我喜欢的音乐」里的歌曲（缓存 5 分钟）。 */
    private var likedSongsCache: List<Song> = emptyList()
    private var likedSongsAt = 0L

    private suspend fun likedPlaylistSongs(): List<Song> {
        val now = System.currentTimeMillis()
        if (likedSongsCache.isNotEmpty() && now - likedSongsAt < 5 * 60_000L) return likedSongsCache
        val direct = api as? NeteaseDirect ?: return likedSongsCache
        val songs = runCatching { direct.likedSongs() }.getOrNull().orEmpty()
        if (songs.isNotEmpty()) {
            likedSongsCache = songs
            likedSongsAt = now
            // 红心状态以云端为准：把这些 id 设为已喜欢，界面心形才是实心。
            st.addLikedIds(songs.map { it.id })
        }
        return likedSongsCache
    }

    /** A new queue was started from a list: heart mode no longer applies. */
    private fun leaveHeartModeForNewQueue() {
        if (!st.heartMode) return
        st.heartMode = false
        st.heartModeFromHome = false
        st.clearHeartRecommended()
        heartModeSession.leaveForNewQueue()
    }

    override fun previous() {
        localUnavailableSkips.reset()
        queueNavigator.previous()
    }

    override fun playQueueIndex(index: Int) {
        localUnavailableSkips.reset()
        queueNavigator.playAt(index)
    }

    override fun moveQueueItem(
        from: Int,
        to: Int,
    ) {
        val result = QueueReorderPolicy.move(queue, queueIndex, from, to) ?: return
        queue = result.queue
        queueIndex = result.index
        queueController.reset(queue.size, queueIndex, st.playMode)
        st.playQueue = queue
        st.queueIndex = queueIndex
        persistPlaybackQueue()
        refreshPlannedShuffleIndex()
    }

    override fun setPlayMode(mode: PlayMode) {
        queueNavigator.setPlayMode(mode)
    }

    private val qualitySwitcher: PlaybackQualitySwitcher by lazy {
        PlaybackQualitySwitcher(
            scope = scope,
            gate = qualitySwitchGate,
            currentSong = { st.currentSong },
            downloadedKeys = { st.downloadedSongKeys },
            defaultQuality = { defaultQualityLevel() },
            resolveStream = { song, requested -> streamResolver.resolveOutcome(song, requested) },
            currentPositionMs = { st.positionMs },
            isPlaying = { st.playing },
            playUrl = { song, url, quality, autoPlay, startPositionMs ->
                player.playUrl(song, url, quality, autoPlay = autoPlay, startPositionMs = startPositionMs)
            },
            applyResult = { qualityOverride, quality, positionMs, playing ->
                st.qualityOverride = qualityOverride
                st.currentQuality = quality
                st.positionMs = positionMs
                st.playing = playing
            },
            writeSnapshot = { writeCurrentPlayback() },
            toast = { message -> showToast(message) },
            failureMessage = { platform, reason -> OfficialStreamPolicy.qualityFailureMessage(platform, reason) },
        )
    }

    private fun cancelQualitySwitch() {
        qualitySwitcher.cancel()
    }

    override fun setPlaybackQuality(level: String?) {
        qualitySwitcher.request(level)
    }

    override fun setWifiQuality(level: String) {
        config.wifiQuality = level
        st.wifiQuality = level
    }

    override fun setMobileQuality(level: String) {
        config.mobileQuality = level
        st.mobileQuality = level
    }

    override fun refreshBackgroundPermission() {
        st.backgroundAllowed = BatteryAssist.isFullyAllowed(appContext)
    }

    override fun openBackgroundSettings() {
        BatteryAssist.openSettings(appContext)
    }

    override fun setFluidBlurDp(value: Float) {
        config.fluidBlurDp = value
        st.fluidBlurDp = value.coerceIn(0f, 64f)
    }

    override fun setFluidWarp(value: Float) {
        config.fluidWarp = value
        st.fluidWarp = value.coerceIn(0f, 3f)
    }

    override fun setFluidSpeed(value: Float) {
        config.fluidSpeed = value
        st.fluidSpeed = value.coerceIn(0.1f, 3f)
    }

    override fun setFluidDark(value: Float) {
        config.fluidDark = value
        st.fluidDark = value.coerceIn(0f, 1f)
    }

    private val sourceScriptWriter by lazy {
        SourceScriptWriter(File(appContext.filesDir, "node_sources"))
    }

    private val sourceSelfCheck by lazy {
        SourceSelfCheckController(
            clearUrlCache = { scriptUrlCache.clear() },
            stopNode = { NodeProcess.stop() },
            rewriteSources = { sourceScriptWriter.rewrite(config.scripts) },
            restartNode = { NodeRuntime.restart(appContext) },
            check = { checkRuntime() },
        )
    }

    override suspend fun selfCheck(): List<SelfCheckItem> = sourceSelfCheck.selfCheck()

    override suspend fun selfRepair(): List<SelfCheckItem> = sourceSelfCheck.selfRepair()

    /**
     * 软件全面自检：逐项跑真实检查（会发网络请求、会启动 Node），供用户手动触发。
     *
     * 与 [selfCheck] 的分工：那个只看「音源能不能用」，几毫秒出结果，设置页一点就显示；
     * 这个要把「出问题时需要知道的一切」都测一遍——环境、网络、接口、账号、播放内核、
     * 缓存与存储，结果可以复制出来贴给开发者。所以每一条的 detail 都带上具体数值
     * （版本号、耗时、路径、字节数），而不是一句「正常」。
     */

    private val fullSelfCheckRunner by lazy {
        FullSelfCheckRunner(
            runtimeInfo = {
                val runtime = Runtime.getRuntime()
                FullSelfCheckRunner.RuntimeInfo(
                    versionName = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE,
                    sdkInt = Build.VERSION.SDK_INT,
                    release = Build.VERSION.RELEASE,
                    manufacturer = Build.MANUFACTURER,
                    model = Build.MODEL,
                    supportedAbis = Build.SUPPORTED_ABIS.toList(),
                    heapUsedMb = (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024,
                    heapMaxMb = runtime.maxMemory() / 1024 / 1024,
                )
            },
            directMode = { config.directMode },
            serverUrl = { config.serverUrl },
            probeHost = {
                runCatching {
                    probeHttp
                        .newCall(
                            Request
                                .Builder()
                                .url(
                                    if (config.directMode) {
                                        "https://music.163.com/"
                                    } else {
                                        config.serverUrl.ifBlank { "http://127.0.0.1/" }
                                    },
                                ).get()
                                .build(),
                        ).execute()
                        .use { it.isSuccessful || it.code in 300..499 }
                }.getOrDefault(false)
            },
            probeSongName = { runCatching { api.songDetail(186016L) }.getOrNull()?.name },
            loggedIn = { !config.cookie.isNullOrBlank() },
            profileNickname = { runCatching { api.profile() }.getOrNull()?.nickname },
            platformAccounts = {
                st.accounts.filter { it.loggedIn }.map { it.platform.label to it.nickname }
            },
            serviceHealth = {
                NodeRuntime.healthJson(800)?.let { it.optString("tx") to it.optString("kg") }
            },
            playbackInfo = {
                val current = st.currentSong
                FullSelfCheckRunner.PlaybackInfo(
                    hasSong = current != null,
                    currentText = current?.let { "${it.name} - ${it.artist}" },
                    queueSize = queue.size,
                    playing = st.playing,
                    positionMs = st.positionMs,
                    durationMs = st.durationMs,
                    urlCacheSize = scriptUrlCache.size,
                )
            },
            nativeFiles = {
                val nativeDir = File(appContext.applicationInfo.nativeLibraryDir)
                listOf("libnode.so", "libnode_exec.so", "libc++_shared.so").map { name ->
                    val file = File(nativeDir, name)
                    name to file.takeIf { it.exists() }?.length()
                }
            },
            ensureNode = { NodeRuntime.ensure(appContext) },
            nodeLastError = { NodeRuntime.lastError },
            enabledScriptNames = { config.scripts.filter { it.enabled }.map { it.name } },
            missingScriptCount = {
                val sourcesDir = File(appContext.filesDir, "node_sources")
                config.scripts.filter { it.enabled }.count { script ->
                    val safe = script.id.replace(Regex("[^A-Za-z0-9_-]"), "_")
                    !File(sourcesDir, "$safe.js").exists()
                }
            },
            lyricToggles = { Triple(st.amllTtmlEnabled, st.kugouKrcEnabled, st.wordByWord) },
            cacheProbe = {
                val at = System.currentTimeMillis()
                runCatching {
                    cache.write("selfcheck:probe", JSONObject().put("at", at))
                    cache.read("selfcheck:probe")?.optLong("at") == at
                }.getOrDefault(false)
            },
            cacheInfo = { runCatching { cache.info() }.getOrNull() },
            usableMb = { runCatching { appContext.filesDir.usableSpace / 1024 / 1024 }.getOrDefault(-1L) },
            notificationGranted = {
                Build.VERSION.SDK_INT < 33 ||
                    appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            },
            batteryAllowed = { BatteryAssist.isFullyAllowed(appContext) },
        )
    }

    override suspend fun fullSelfCheck(): List<SelfCheckItem> =
        withContext(Dispatchers.IO) {
            fullSelfCheckRunner.run()
        }

    private val runtimeSelfCheck by lazy {
        RuntimeSelfCheck(
            enabledScripts = { config.scripts.filter { it.enabled } },
            nodeExecutable = File(appContext.applicationInfo.nativeLibraryDir, "libnode_exec.so"),
            sourcesDir = File(appContext.filesDir, "node_sources"),
            ensureNode = { NodeRuntime.ensure(appContext) },
            nodeLastError = { NodeRuntime.lastError },
            notificationPermissionGranted = {
                Build.VERSION.SDK_INT < 33 ||
                    appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            },
            batteryUnrestricted = { BatteryAssist.isFullyAllowed(appContext) },
        )
    }

    private fun checkRuntime(): List<SelfCheckItem> = runtimeSelfCheck.checkRuntime()

    /**
     * Called by the player when a track finishes naturally. The next action depends on
     * the playback order: 单曲循环 replays, 随机 picks another queue song, 顺序播放 stops
     * after the last song, 循环播放 wraps around.
     */

    private val trackEndHandler by lazy {
        TrackEndHandler(
            queueSize = { queue.size },
            queueIndex = { queueIndex },
            nextIndex = { queueController.onTrackEnded() },
            onTrackFinished = {
                persistPlayProgress(playSession.finish())
                writeCurrentPlayback()
            },
            onQueueEmpty = { st.playing = false },
            onSequentialEnd = {
                st.playing = false
                st.positionMs = st.durationMs
            },
            onReplaySameTrack = {
                queue.getOrNull(queueIndex)?.let { current ->
                    persistPlayProgress(playSession.begin(current))
                }
                player.replay()
            },
            onAdvance = { index ->
                queueIndex = index
                start(queue[index])
            },
            heartMode = { st.heartMode },
            advanceHeart = { advanceHeartStream() },
        )
    }

    fun onTrackEnded() = trackEndHandler.onTrackEnded()

    override fun setAudioCacheLimitMb(mb: Int) {
        val value = mb.coerceIn(512, 20480)
        config.audioCacheLimitMb = value
        st.audioCacheLimitMb = value
        player.setAudioCacheLimit(value.toLong() * 1024L * 1024L)
        st.cacheInfo = st.cacheInfo.copy(audioBytes = player.audioCacheBytes())
    }

    override suspend fun barStyle(): String = config.playerBarStyle

    override suspend fun setBarStyle(style: String) {
        config.playerBarStyle = style
    }

    override suspend fun cacheInfo(): CacheInfo =
        withContext(Dispatchers.IO) {
            cache.info().copy(audioBytes = player.audioCacheBytes())
        }.also { st.cacheInfo = it }

    private val cacheCleaner by lazy {
        CacheCleaner(
            clearData = { cache.clearData() },
            clearImages = { cache.clearImages() },
            clearAll = { cache.clearAll() },
            clearAudio = { player.clearAudioCache() },
            refreshCacheInfo = {
                st.cacheInfo =
                    withContext(Dispatchers.IO) {
                        cache.info().copy(audioBytes = player.audioCacheBytes())
                    }
            },
            refreshRecentSongs = {
                st.recentSongs = withContext(Dispatchers.IO) { cache.recentSongs(20) }
            },
        )
    }

    override suspend fun clearCache(scope: CacheScope) {
        cacheCleaner.clear(scope)
    }

    private val playbackUrlResolver by lazy {
        PlaybackUrlResolver(
            targetQuality = { targetQualityLevel() },
            resolveStream = { song, quality -> streamResolver.resolveOutcome(song, quality) },
            onQualityUnavailable = { st.currentQuality = null },
            onResolvedQuality = { level -> markScriptQuality(level) },
        )
    }

    private suspend fun resolveUrl(
        song: Song,
        updatePlaybackQuality: Boolean = true,
        qualityLevel: String? = null,
    ): String? = playbackUrlResolver.resolve(song, updatePlaybackQuality, qualityLevel)

    private suspend fun resolveUrlOutcome(
        song: Song,
        updatePlaybackQuality: Boolean = true,
        qualityLevel: String? = null,
    ): StreamOutcome = playbackUrlResolver.resolveOutcome(song, updatePlaybackQuality, qualityLevel)

    /**
     * Pure stream resolution for [requestedQuality]. Does not mutate playback state;
     * callers decide whether the result is still current before applying it.
     */

    private val streamResolver: StreamResolver by lazy {
        StreamResolver(
            scope = scope,
            cachedUrl = { key -> scriptUrlCache[key] },
            putCachedUrl = { key, value -> scriptUrlCache[key] = value },
            isPlayable = { url -> withContext(Dispatchers.IO) { streamProber.isPlayable(url) } },
            hasEnabledScripts = { config.scripts.any { it.enabled } },
            candidatesFor = { json, quality -> resolveCandidates(json, quality) },
            firstPlayable = { candidates, budget -> streamProber.firstPlayable(candidates, budget) },
            officialUrl = { song, quality ->
                api.songUrlAt(song.sourceId.toLongOrNull() ?: song.id, quality)?.let { stream ->
                    ResolvedStream(stream.url, stream.level)
                }
            },
        )
    }

    private val streamProber by lazy { StreamProber(probeHttp, CANDIDATE_PROBE_BUDGET_MS) }

    private suspend fun resolveCandidates(
        songJson: String,
        quality: String,
    ): List<String> {
        val scripts = config.scripts.filter { it.enabled }
        if (scripts.isEmpty()) return emptyList()
        val results =
            NodeSourceResolver.resolve(
                context = appContext,
                sources = scripts.map { it.id to it.content },
                songJson = songJson,
                quality = quality,
            ) ?: run {
                return emptyList()
            }
        return StreamCandidatePolicy.orderCandidates(results)
    }

    /**
     * 播放耗时日志。曾经直接 appendText 到 /sdcard（主线程同步写盘，每次切歌 2 次），
     * 而且 Android 11+ 分区存储下基本写不进去。改为走 Logcat：零 IO，仍然可用
     * `adb logcat -s ASMusicTiming` 取到同样的信息。
     */
    private fun timingLog(line: String) {
        android.util.Log.d("ASMusicTiming", line)
    }

    /** Persist the current queue, instance and playback context after queue edits. */
    private fun persistPlaybackQueue() {
        writeCurrentPlayback()
    }

    private fun markScriptQuality(level: String) {
        st.currentQuality = SongQuality(AudioQuality.from(level))
        writeCurrentPlayback()
    }

    /** Cache lyrics + cover of a played song so its detail page opens instantly next time. */
    private fun refreshPlannedShuffleIndex(): Unit = queueNavigator.refreshPlannedShuffleIndex()

    private val prefetchScheduler by lazy {
        PrefetchScheduler(
            scope = scope,
            enabled = { st.prefetchNext },
            unmetered = { isUnmeteredNetwork() },
            playMode = { st.playMode },
            heartMode = { st.heartMode },
            plannedShuffleIndex = { plannedShuffleIndex },
            ensurePlannedShuffleIndex = { refreshPlannedShuffleIndex() },
            heartStreamHead = { heartModeSession.peekHead() },
            queue = { queue },
            queueIndex = { queueIndex },
            prefetchSongCache = { song -> prefetchSongCache(song) },
        )
    }

    private fun schedulePrefetchNext(current: Song) = prefetchScheduler.schedule(current)

    /** Warm the playback cache for [song] without changing what is playing. */

    private val playbackPrefetcher by lazy {
        PlaybackPrefetcher(
            prefetchEnabled = { st.prefetchNext },
            unmetered = { isUnmeteredNetwork() },
            isLocalOrDownloaded = { song ->
                song.platform == MusicPlatform.Local || song.platformKey in st.downloadedSongKeys
            },
            targetQuality = { targetQualityLevel() },
            hasCompleteCache = { song, quality ->
                player.hasCompleteCache(song.id, quality, song.sizeBytes)
            },
            resolveUrl = { song -> resolveUrl(song, updatePlaybackQuality = false) },
            prefetchToCache = { id, quality, url -> player.prefetchToCache(id, quality, url) },
        )
    }

    private suspend fun prefetchSongCache(song: Song) = playbackPrefetcher.prefetch(song)

    private val songPrefetcher by lazy {
        SongPrefetcher(
            // 必须和 lyric() 用同一个 key：这里曾写成 "lyric:"，导致预取的歌词永远读不到，
            // 每次切歌还要多打一次歌词接口。
            lyricCacheKey = { id -> "lyric2:$id" },
            readLyricCache = { key -> cache.read(key, TTL_WEEK) },
            writeLyricCache = { key, data -> cache.write(key, data) },
            fetchLyric = { id -> api.lyric(id) },
            encodeLyric = { lines -> lyricToJson(lines) },
            isImageCached = { url -> cache.image(url, RemoteLimits.IMAGE_DISK_EDGE) != null },
            fetchImage = { url -> api.image(url, RemoteLimits.IMAGE_DISK_EDGE) },
            putImage = { url, bitmap -> cache.putImage(url, bitmap) },
        )
    }

    private suspend fun prefetch(song: Song) = songPrefetcher.prefetch(song)

    private val playbackToggleHandler by lazy {
        PlaybackToggleHandler(
            currentSong = { st.currentSong },
            hasMediaItem = { player.hasMediaItem() },
            positionMs = { st.positionMs },
            onRestart = { song -> start(song) },
            onPendingSeek = { pendingSeekMs = it },
            onPositionUpdate = { st.positionMs = it },
            onToggle = { player.toggle() },
        )
    }

    override fun toggle() {
        playbackToggleHandler.toggle()
    }

    /**
     * Resolve a playable MediaItem for [MediaSession.Callback.onPlaybackResumption].
     * Uses the restored queue/song snapshot and cached media when available.
     */
    suspend fun buildResumptionMediaItem(): Pair<MediaItem, Long>? {
        val song = st.currentSong ?: return null
        val position = st.positionMs.coerceAtLeast(0L)
        val artwork =
            withContext(Dispatchers.IO) {
                runCatching { playerArtworkProvider.load(song) }.getOrNull()
            }
        if (song.platform == MusicPlatform.Local) {
            val localUri = localPlaybackUri(song) ?: return null
            return player.buildMediaItem(song, localUri, null, artwork) to position
        }
        val quality = targetQualityLevel()
        val cached =
            withContext(Dispatchers.IO) {
                player.hasCompleteCache(song.id, quality, song.sizeBytes)
            }
        val url =
            if (cached) {
                player.cachedUrl(song.id, quality) ?: player.cachedFallbackUrl(song.id)
            } else {
                withContext(Dispatchers.IO) { resolveUrl(song) } ?: return null
            }
        return player.buildMediaItem(song, url, quality, artwork) to position
    }

    override fun pause() {
        player.pause()
        st.playing = false
    }

    override fun sendAppToBack() {
        AppHost.current?.sendAppToBack()
    }

    private val playbackSeeker by lazy {
        PlaybackSeeker(
            durationMs = { st.durationMs },
            onPendingSeek = { pendingSeekMs = it },
            applySeek = { target -> player.seek(target) },
            persist = { writeCurrentPlayback() },
        )
    }

    override fun seek(ms: Long) {
        playbackSeeker.seek(ms)
    }

    override fun setServerUrl(url: String) {
        config.serverUrl = url
        st.serverUrl = config.serverUrl
    }

    override fun setProxyToken(token: String) {
        config.proxyToken = token.trim().takeIf { it.isNotBlank() }
        st.proxyToken = config.proxyToken.orEmpty()
    }

    override fun setDirectMode(enabled: Boolean) {
        config.directMode = enabled
        st.directMode = enabled
    }

    override fun setTodayKinds(kinds: List<PlaylistKind>) {
        val cleaned = TodayCardsPolicy.normalize(kinds)
        config.todayKinds = cleaned
        st.todayKinds = cleaned
    }

    override fun setCapsuleOnLeft(onLeft: Boolean) {
        config.capsuleOnLeft = onLeft
        st.capsuleOnLeft = onLeft
    }

    override fun setCapsuleCorner(corner: Float) {
        val value = corner.coerceIn(0f, 1f)
        config.capsuleCorner = value
        st.capsuleCorner = value
    }

    override fun setDetailTopStyle(style: DetailTopStyle) {
        config.detailTopStyle = style.name
        st.detailTopStyle = style
    }

    override fun setHazeHeightDp(value: Float) {
        val clamped = value.coerceIn(64f, 420f)
        config.hazeHeightDp = clamped
        st.hazeHeightDp = clamped
        if (config.hazeOpaqueDp > clamped) {
            config.hazeOpaqueDp = clamped
            st.hazeOpaqueDp = clamped
        }
    }

    override fun setHazeOpaqueDp(value: Float) {
        val clamped = value.coerceIn(64f, 320f)
        config.hazeOpaqueDp = clamped
        st.hazeOpaqueDp = clamped
    }

    override fun setHazeBlurDp(value: Float) {
        config.hazeBlurDp = value
        st.hazeBlurDp = value.coerceIn(0f, 140f)
    }

    override fun setDetailHideTabs(enabled: Boolean) {
        config.detailHideTabs = enabled
        st.detailHideTabs = enabled
    }

    override fun setHazeScrim(value: Float) {
        config.hazeScrim = value
        st.hazeScrim = value.coerceIn(0f, 1f)
    }

    override fun setUiScale(value: Float) {
        config.uiScale = value
        st.uiScale = snapUiScale(value)
    }

    override fun setWeekGoal(minutes: Int) {
        val goal = minutes.coerceIn(30, 10080)
        config.weekGoalMinutes = goal
        st.weekGoalMinutes = goal
    }

    override fun setWordByWord(enabled: Boolean) {
        config.wordByWord = enabled
        st.wordByWord = enabled
    }

    override fun setShowTranslation(enabled: Boolean) {
        config.showTranslation = enabled
        st.showTranslation = enabled
    }

    override fun setLyricGlow(value: Float) {
        config.lyricGlow = value
        st.lyricGlow = value
    }

    override fun setLyricFlow(enabled: Boolean) {
        config.lyricFlow = enabled
        st.lyricFlow = enabled
    }

    override fun setLyricSpring(value: Float) {
        config.lyricSpring = value
        st.lyricSpring = value
    }

    override fun setLyricFont(value: Float) {
        config.lyricFont = value
        st.lyricFont = value
    }

    override fun setAmllFontSize(value: Float) {
        config.amllFontSize = value
        st.amllFontSize = value
    }

    override fun setAmllFontWeight(value: Float) {
        config.amllFontWeight = value
        st.amllFontWeight = value
    }

    override fun setAmllFontFamily(value: Int) {
        val clamped = AmllFontFamilyPolicy.clamp(value)
        config.amllFontFamily = clamped
        st.amllFontFamily = clamped
    }

    override fun setAmllMaskProfanity(value: Boolean) {
        config.amllMaskProfanity = value
        st.amllMaskProfanity = value
    }

    override fun setAmllTtmlEnabled(value: Boolean) {
        config.amllTtmlEnabled = value
        st.amllTtmlEnabled = value
    }

    override fun setAmllTtmlSource(value: String) {
        config.amllTtmlSource = value
        st.amllTtmlSource = config.amllTtmlSource
    }

    override fun setAmllFontFile(value: String) {
        config.amllFontFile = value
        st.amllFontFile = value
    }

    override fun setAmllResumeDelay(value: Float) {
        config.amllResumeDelay = value
        st.amllResumeDelay = value
    }

    override fun setPrefetchNext(value: Boolean) {
        config.prefetchNext = value
        st.prefetchNext = value
    }

    override fun setKeepAmllWarm(value: Boolean) {
        config.keepAmllWarm = value
        st.keepAmllWarm = value
    }

    override fun setPosterConfig(value: PosterConfig) {
        st.posterConfig = value
        config.posterBg = value.bg.ordinal
        config.posterBlur = value.blurLevel
        config.posterRatio = value.ratio.ordinal
        config.posterLines = value.lyricLines
        config.posterFont = value.fontScale
        config.posterTrans = value.showTranslation
        config.posterInfo = value.showInfoCard
        config.posterAvatar = value.showAvatar
        config.posterAlbum = value.showAlbum
        config.posterWatermark = value.watermark
    }

    override fun setAmllStaticBg(value: Boolean) {
        config.amllStaticBg = value
        st.amllStaticBg = value
    }

    override fun setReduceMotion(enabled: Boolean) {
        config.reduceMotion = enabled
        st.systemAnimationsOff = MotionPolicy.systemAnimationsOff(systemAnimatorDurationScale())
        st.reduceMotion = enabled
    }

    private fun systemAnimatorDurationScale(): Float =
        runCatching {
            Settings.Global.getFloat(
                appContext.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)

    override suspend fun likeSong(
        id: Long,
        like: Boolean,
    ): Boolean {
        if (isForeignSong(id)) return false
        val ok = runCatching { api.likeSong(id, like) }.getOrNull() == true
        if (ok) {
            st.setLiked(id, like)
        }
        return ok
    }

    override suspend fun heartPoolSongs(): List<Song> =
        withContext(Dispatchers.IO) {
            if (heartModeSession.pool.isEmpty()) {
                val direct = api as? NeteaseDirect
                // No playback yet (home page): seed from today's recommendation so the
                // card has something to show.
                val seedId =
                    st.currentSong?.id
                        ?: runCatching { api.dailySongs()?.firstOrNull()?.id }.getOrNull()
                val currentId = seedId
                val recommended =
                    if (direct != null && currentId != null) {
                        runCatching { direct.heartRecommend(currentId) }.getOrNull().orEmpty()
                    } else {
                        emptyList()
                    }
                val liked =
                    if (st.loggedIn) {
                        runCatching { likedPlaylistSongs() }.getOrNull().orEmpty()
                    } else {
                        emptyList()
                    }
                // Official heart mode alternates familiar liked tracks and fresh recommendations.
                val merged = LinkedHashMap<Long, Song>()
                var recIndex = 0
                var likedIndex = 0
                while (merged.size < 12 && (recIndex < recommended.size || likedIndex < liked.size)) {
                    recommended.getOrNull(recIndex++)?.let { merged.putIfAbsent(it.id, it) }
                    if (merged.size >= 12) break
                    liked.getOrNull(likedIndex++)?.let { merged.putIfAbsent(it.id, it) }
                }
                merged.values.forEach { heartModeSession.pool.addLast(it) }
            }
            heartModeSession.pool.toList()
        }

    override suspend fun artistAlbums(id: Long): List<Playlist> = runCatching { api.artistAlbums(id) }.getOrNull().orEmpty()

    override fun setHeartMode(value: Boolean) {
        config.heartMode = value
        st.heartMode = value
        writeCurrentPlayback()
    }

    override fun setQqLyricEnabled(value: Boolean) {
        st.qqLyricEnabled = value
        runCatching { config.qqLyricEnabled = value }
    }

    override fun setKugouKrcEnabled(value: Boolean) {
        config.kugouKrcEnabled = value
        st.kugouKrcEnabled = value
    }

    override fun setLyricSynthWords(value: Boolean) {
        config.lyricSynthWords = value
        st.lyricSynthWords = value
    }

    override fun setLyricKeepSung(value: Boolean) {
        config.lyricKeepSung = value
        st.lyricKeepSung = value
    }

    override fun setWaitForCache(value: Boolean) {
        config.waitForCache = value
        st.waitForCache = value
    }

    override fun setTranslationFont(value: Float) {
        config.translationFont = value
        st.translationFont = value
    }

    // 导入 / 远端下载 / 持久化 / 启用删除都在 ScriptRepository 里，这里只做转发。

    override fun importScript(
        name: String,
        content: String,
    ): ScriptInfo? = scriptRepository.importScript(st, name, content)

    override suspend fun importScriptFromUrl(
        url: String,
        catalogId: String,
        expectedSha256: String,
    ): ScriptInfo? = scriptRepository.importFromUrl(st, url, catalogId, expectedSha256)

    override suspend fun songStorageInfo(songId: Long): SongStorageInfo = withContext(Dispatchers.IO) { player.songStorageInfo(songId) }

    override fun setScriptEnabled(
        id: String,
        enabled: Boolean,
    ) {
        scriptRepository.setEnabled(st, id, enabled)
    }

    override fun removeScript(id: String) {
        scriptRepository.remove(st, id)
    }

    override fun loadSampleScript() {
        scriptRepository.loadSample(st)
    }

    override fun openScriptPicker() {
        openPicker()
    }

    override fun showToast(text: String) {
        st.toast = text
    }

    fun release() {
        // Save last song/position before cancelling the bridge scope.
        writeCurrentPlayback()
        // Persist the active listening session before cancelling the bridge scope.
        playSession.finish()?.let { progress ->
            cache.savePlay(
                PlayRecord(
                    song = progress.song,
                    at = progress.startedAtWall,
                    sessionId = progress.sessionId,
                    playedMs = progress.playedMs,
                ),
            )
        }
        prefetchScheduler.cancel()
        unregisterPrefetchNetworkCallback()
        player.release()
        scope.cancel()
    }

    override suspend fun playlistSquare(
        category: String,
        offset: Int,
        limit: Int,
    ): List<Playlist> = runCatching { direct.playlistSquare(category, offset, limit) }.getOrNull().orEmpty()

    override suspend fun commentPage(
        id: Long,
        offset: Int,
        limit: Int,
    ): CommentPage? = runCatching { direct.commentPage(id, offset, limit) }.getOrNull()

    override suspend fun commentReplies(
        id: Long,
        parentId: Long,
        offset: Int,
        limit: Int,
    ): CommentPage? = runCatching { direct.commentReplies(id, parentId, offset, limit) }.getOrNull()

    override suspend fun likeComment(
        id: Long,
        commentId: Long,
        like: Boolean,
    ): Boolean = runCatching { direct.likeComment(id, commentId, like) }.getOrDefault(false)

    override suspend fun postComment(
        id: Long,
        content: String,
        replyToId: Long?,
    ): CommentActionResult =
        runCatching { direct.postComment(id, content, replyToId) }
            .getOrElse { CommentActionResult(ok = false, message = "网络异常，请稍后再试") }

    override suspend fun deleteComment(
        id: Long,
        commentId: Long,
    ): CommentActionResult =
        runCatching { direct.deleteComment(id, commentId) }
            .getOrElse { CommentActionResult(ok = false, message = "网络异常，请稍后再试") }

    private companion object {
        const val TTL_HOUR = 3_600_000L
        const val TTL_SHORT = 6 * TTL_HOUR
        const val TTL_DAY = 24 * TTL_HOUR
        const val TTL_WEEK = 7 * TTL_DAY

        /** 旧版本把本地歌单存在 JSON 缓存里的 key，首次加载时迁移。 */
        const val LEGACY_LOCAL_PLAYLISTS_KEY = "local_playlists_v1"
    }
}
