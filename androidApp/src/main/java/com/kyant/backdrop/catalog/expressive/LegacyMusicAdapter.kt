package com.kyant.backdrop.catalog.expressive

import android.app.RecoverableSecurityException
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.asAndroidBitmap
import com.asmusic.expressive.ui.local.LocalFolderTrack
import com.asmusic.expressive.ui.local.LocalFolderTree
import com.asmusic.expressive.ui.port.AccountUi
import com.asmusic.expressive.ui.port.AccountsPort
import com.asmusic.expressive.ui.port.ArtistUi
import com.asmusic.expressive.ui.port.ArtworkPort
import com.asmusic.expressive.ui.port.AudioEnergyFrame
import com.asmusic.expressive.ui.port.AudioReactivePort
import com.asmusic.expressive.ui.port.CacheScopeUi
import com.asmusic.expressive.ui.port.CacheUi
import com.asmusic.expressive.ui.port.CatalogPort
import com.asmusic.expressive.ui.port.CommentActionResultUi
import com.asmusic.expressive.ui.port.CommentPageUi
import com.asmusic.expressive.ui.port.CommentUi
import com.asmusic.expressive.ui.port.CommentsPort
import com.asmusic.expressive.ui.port.CoverColorModeUi
import com.asmusic.expressive.ui.port.DetailUi
import com.asmusic.expressive.ui.port.DownloadQualityUi
import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.asmusic.expressive.ui.port.ImportFlowArguments
import com.asmusic.expressive.ui.port.ImportFlowIds
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowPort
import com.asmusic.expressive.ui.port.ImportFlowRequest
import com.asmusic.expressive.ui.port.ImportFlowResult
import com.asmusic.expressive.ui.port.ImportFlowSpec
import com.asmusic.expressive.ui.port.ImportFlowUpdate
import com.asmusic.expressive.ui.port.ImportInputRecognitionUi
import com.asmusic.expressive.ui.port.ImportSaveRequestUi
import com.asmusic.expressive.ui.port.InteractiveImportFlowPort
import com.asmusic.expressive.ui.port.LibraryPort
import com.asmusic.expressive.ui.port.LocalFolderPageUi
import com.asmusic.expressive.ui.port.LocalTagEditResultUi
import com.asmusic.expressive.ui.port.LocalTagEditorPort
import com.asmusic.expressive.ui.port.LyricsPort
import com.asmusic.expressive.ui.port.LyricsUi
import com.asmusic.expressive.ui.port.MotionModeUi
import com.asmusic.expressive.ui.port.MusicPorts
import com.asmusic.expressive.ui.port.PageData
import com.asmusic.expressive.ui.port.PlayModeUi
import com.asmusic.expressive.ui.port.PlaybackProgress
import com.asmusic.expressive.ui.port.PlayerPort
import com.asmusic.expressive.ui.port.PlayerUiState
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.ProfileUi
import com.asmusic.expressive.ui.port.QrPollUi
import com.asmusic.expressive.ui.port.QrStartUi
import com.asmusic.expressive.ui.port.QrStateUi
import com.asmusic.expressive.ui.port.ScriptSourceUi
import com.asmusic.expressive.ui.port.ScriptUi
import com.asmusic.expressive.ui.port.ScriptsPort
import com.asmusic.expressive.ui.port.SearchUiResult
import com.asmusic.expressive.ui.port.SelfCheckRowUi
import com.asmusic.expressive.ui.port.SettingsPort
import com.asmusic.expressive.ui.port.StatRowUi
import com.asmusic.expressive.ui.port.StatsUi
import com.asmusic.expressive.ui.port.ThemeModeUi
import com.asmusic.expressive.ui.port.TodayUi
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.port.UiPreferences
import com.asmusic.expressive.ui.port.defaultDownloadQualities
import com.kyant.backdrop.catalog.CoverPalette
import com.kyant.backdrop.catalog.LocalEmbeddedArtwork
import com.kyant.backdrop.catalog.LocalPlaybackPolicy
import com.kyant.backdrop.catalog.LocalSidecarLyrics
import com.kyant.backdrop.catalog.MusicRuntime
import com.kyant.backdrop.catalog.PlaybackService
import com.kyant.backdrop.catalog.appstore.music.AlbumBrief
import com.kyant.backdrop.catalog.appstore.music.ArtistBrief
import com.kyant.backdrop.catalog.appstore.music.ArtistInfo
import com.kyant.backdrop.catalog.appstore.music.AudioQuality
import com.kyant.backdrop.catalog.appstore.music.CacheScope
import com.kyant.backdrop.catalog.appstore.music.CommentItem
import com.kyant.backdrop.catalog.appstore.music.CommentPage
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylistOrigin
import com.kyant.backdrop.catalog.appstore.music.LyricLine
import com.kyant.backdrop.catalog.appstore.music.MusicBridge
import com.kyant.backdrop.catalog.appstore.music.MusicLoadError
import com.kyant.backdrop.catalog.appstore.music.MusicLoadErrorKind
import com.kyant.backdrop.catalog.appstore.music.MusicLoadResult
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.PDONE_CATALOG_COMMIT
import com.kyant.backdrop.catalog.appstore.music.PdoneScriptSources
import com.kyant.backdrop.catalog.appstore.music.PlayMode
import com.kyant.backdrop.catalog.appstore.music.PlayStats
import com.kyant.backdrop.catalog.appstore.music.Playlist
import com.kyant.backdrop.catalog.appstore.music.PlaylistKind
import com.kyant.backdrop.catalog.appstore.music.QrLoginStatus
import com.kyant.backdrop.catalog.appstore.music.QrPayload
import com.kyant.backdrop.catalog.appstore.music.QrState
import com.kyant.backdrop.catalog.appstore.music.ScriptInfo
import com.kyant.backdrop.catalog.appstore.music.SelfCheckItem
import com.kyant.backdrop.catalog.appstore.music.SelfCheckLevel
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import com.kyant.backdrop.catalog.parseLrc
import com.kyant.backdrop.catalog.parsePlainLyric
import com.kyant.backdrop.catalog.tags.LocalTagStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Bridges the Expressive front end to the existing runtime via [MusicPorts]. Every legacy type is
 * converted here; the :expressive-ui module never sees Song, MusicBridge, Haze or the old theme.
 */
class LegacyMusicAdapter(
    private val bridge: MusicBridge,
    context: Context,
    private val scope: CoroutineScope,
    private val folderPicker: ((FolderPickResult) -> Unit) -> Unit = { onResult ->
        onResult(FolderPickResult.Failed("当前环境不支持选择文件夹"))
    },
    private val externalTagEditHost: ExternalTagEditHost = ExternalTagEditHost.Unsupported,
) {
    private val appContext = context.applicationContext
    private val state: MusicState = bridge.state

    /** 把旧的 `state.toast` 瞬时提示转给 Expressive 界面的 Snackbar。 */
    private val bridgeMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** 外部编辑返回前台但未走保存结果时，用来通知控制器统一刷新本地库。 */
    private val localLibraryChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private class PendingExternalEdit(
        val uri: String,
        val before: LocalFileFingerprint?,
    ) {
        private var finished = false

        @Synchronized
        fun claim(): Boolean {
            if (finished) return false
            finished = true
            return true
        }
    }

    @Volatile
    private var pendingExternalEdit: PendingExternalEdit? = null
    private val trackCache = ConcurrentHashMap<String, Song>()
    private val safFolderPermissions: SafFolderPermissionStore by lazy {
        SafFolderPermissionStore(appContext.contentResolver)
    }

    /** 本地目录树缓存；外部标签保存后失效，下次进入本地目录按新标签重建。 */
    private var localFolderTree: LocalFolderTree? = null
    private val expressivePrefs: SharedPreferences =
        appContext.getSharedPreferences("expressive_ui_preferences", Context.MODE_PRIVATE)
    private val updateManager: AppUpdateManager by lazy {
        AppUpdateManager(
            context = appContext,
            scope = scope,
            currentVersionName = bridge.appVersion,
        )
    }

    internal fun onHostResume() {
        updateManager.onHostResume()
        val pending = pendingExternalEdit ?: return
        scope.launch {
            val after = withContext(Dispatchers.IO) { queryLocalFileFingerprint(appContext, pending.uri) }
            if (after == null || after == pending.before) return@launch
            if (pendingExternalEdit !== pending || !pending.claim()) return@launch
            refreshLocalSongAfterExternalEdit(pending.uri)
            if (pendingExternalEdit === pending) pendingExternalEdit = null
            localLibraryChanges.tryEmit(Unit)
        }
    }

    /**
     * 调起 Lyrico 外部标签编辑器：先确认可写权限（MediaStore 按系统版本申请，SAF 要求持久读写授权），
     * 保存成功后只重读该曲并刷新目录树、本地歌单与当前播放元数据，不重启音频。
     */
    private suspend fun editLocalTagsExternally(uriString: String): LocalTagEditResultUi {
        if (!uriString.startsWith("content://") && !uriString.startsWith("file://")) {
            return LocalTagEditResultUi.Failed("仅支持编辑本地音频文件")
        }
        val uri = Uri.parse(uriString)
        val before = withContext(Dispatchers.IO) { queryLocalFileFingerprint(appContext, uriString) }
        val access = ensureLocalWriteAccess(uriString, uri)
        if (access != null) return access
        val pending = PendingExternalEdit(uriString, before)
        pendingExternalEdit = pending
        val outcome =
            suspendCancellableCoroutine { continuation ->
                externalTagEditHost.launchLyricoEditor(uri) { result ->
                    if (continuation.isActive) continuation.resume(result)
                }
            }
        if (outcome is LyricoEditOutcome.Saved) {
            val returnedUri = outcome.returnedUri?.takeIf { it == uriString } ?: uriString
            if (pending.claim()) {
                refreshLocalSongAfterExternalEdit(returnedUri)
            }
            if (pendingExternalEdit === pending) pendingExternalEdit = null
            return LocalTagEditResultUi.Saved
        }
        if (outcome is LyricoEditOutcome.Cancelled) {
            // 未点保存退出：只有检测到文件大小/修改时间变化才重读，否则不打扰当前播放。
            val changed =
                withContext(Dispatchers.IO) {
                    val after = queryLocalFileFingerprint(appContext, uriString)
                    after != null && after != before
                }
            if (changed && pending.claim()) {
                refreshLocalSongAfterExternalEdit(uriString)
            } else {
                pending.claim()
            }
            if (pendingExternalEdit === pending) pendingExternalEdit = null
            return LocalTagEditResultUi.Cancelled
        }
        pending.claim()
        if (pendingExternalEdit === pending) pendingExternalEdit = null
        return when (outcome) {
            is LyricoEditOutcome.NotInstalled -> LocalTagEditResultUi.NotInstalled
            is LyricoEditOutcome.Failed -> LocalTagEditResultUi.Failed(outcome.message)
        }
    }

    /** 返回 null 表示已具备写权限可以调起 Lyrico，否则返回给界面的失败/拒绝结果。 */
    private suspend fun ensureLocalWriteAccess(
        uriString: String,
        uri: Uri,
    ): LocalTagEditResultUi? {
        if (uriString.startsWith("file://")) {
            return if (runCatching { java.io.File(uri.path.orEmpty()).canWrite() }.getOrDefault(false)) {
                null
            } else {
                LocalTagEditResultUi.Failed("该文件不可写，无法编辑标签")
            }
        }
        if (isSafDocumentUri(uriString)) {
            if (!safFolderPermissions.isDocumentWritable(uriString)) {
                // 旧版只持久化了读权限的文件夹：先引导重新选择同一文件夹补齐读写授权。
                val granted =
                    awaitHostAccess { callback -> externalTagEditHost.requestSafWriteAccess(uriString, callback) }
                if (!granted || !safFolderPermissions.isDocumentWritable(uriString)) {
                    return LocalTagEditResultUi.Failed("未获得该文件夹的写入权限，无法编辑标签；可在文件夹歌单菜单重新授权后再试")
                }
            }
            val canOpenRw =
                withContext(Dispatchers.IO) {
                    runCatching { appContext.contentResolver.openFileDescriptor(uri, "rw")?.close() != null }
                        .getOrDefault(false)
                }
            return if (canOpenRw) null else LocalTagEditResultUi.Failed("无法以写入方式打开该文件夹歌曲，请重新授权文件夹")
        }
        if (!uriString.startsWith("content://media/")) {
            return LocalTagEditResultUi.Failed("仅支持编辑本地音频文件")
        }
        // MediaStore：已可写直接继续；否则按系统版本申请写授权，拿不到就提示，不复制临时文件。
        val openFailure =
            withContext(Dispatchers.IO) {
                runCatching { appContext.contentResolver.openFileDescriptor(uri, "rw")?.close() }.exceptionOrNull()
            }
        if (openFailure == null) return null
        val granted =
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    awaitHostAccess { callback -> externalTagEditHost.requestMediaStoreWrite(uri, callback) }
                }

                Build.VERSION.SDK_INT == Build.VERSION_CODES.Q &&
                    openFailure is RecoverableSecurityException -> {
                    val sender = openFailure.userAction.actionIntent.intentSender
                    awaitHostAccess { callback -> externalTagEditHost.requestRecoverableWrite(sender, callback) }
                }

                Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> {
                    awaitHostAccess { callback -> externalTagEditHost.requestLegacyWritePermission(callback) }
                }

                else -> {
                    false
                }
            }
        return if (granted) null else LocalTagEditResultUi.Failed("未获得该歌曲文件的写入授权，无法编辑标签")
    }

    private suspend fun awaitHostAccess(request: ((Boolean) -> Unit) -> Unit): Boolean =
        suspendCancellableCoroutine { continuation ->
            request { granted -> if (continuation.isActive) continuation.resume(granted) }
        }

    private fun isSafDocumentUri(uriString: String): Boolean =
        com.asmusic.expressive.ui.folder.SafTreeUris
            .isDocumentUri(uriString)

    /** 在调用方协程（主线程）上完成元数据替换，确保 Compose 状态与媒体通知在主线程更新。 */
    private suspend fun refreshLocalSongAfterExternalEdit(uri: String) {
        val fresh = withContext(Dispatchers.IO) { refreshEditedLocalSongOnIo(uri) }
        if (fresh != null) {
            trackCache[fresh.platformKey] = fresh
            state.replaceLocalSongMetadata(fresh)
            PlaybackService.refresh(fresh)
        }
    }

    /**
     * 保存后重读：失效该曲的标签快照 → 重新读取标签并写回文件夹歌单条目 → 重新扫描本地库拿到该曲。
     * 返回重新读到的本地库歌曲（不在本地库时返回 null）。调用方在 IO 线程执行。
     */
    private suspend fun refreshEditedLocalSongOnIo(uri: String): Song? {
        runCatching { LocalTagStore.get(appContext).invalidate(uri) }
        localFolderTree = null
        refreshFolderPlaylistSong(uri)
        return runCatching { bridge.scanLocalMusic() }
            .getOrNull()
            ?.firstOrNull { it.platform == MusicPlatform.Local && it.sourceId == uri }
    }

    private suspend fun refreshFolderPlaylistSong(uri: String) {
        val playlists = runCatching { bridge.localPlaylists() }.getOrDefault(emptyList())
        for (playlist in playlists) {
            val old = playlist.songs.firstOrNull { it.platform == MusicPlatform.Local && it.sourceId == uri } ?: continue
            val tags = runCatching { AndroidFolderTagReader(appContext).read(uri) }.getOrNull()
            val fingerprint =
                queryLocalFileFingerprint(appContext, uri)
                    ?: LocalFileFingerprint(old.sizeBytes, old.localFileModifiedMs)
            val updated = refreshFolderSongInPlaylist(playlist.songs, uri, tags, fingerprint) ?: continue
            val updatedSong = updated.first { it.platform == MusicPlatform.Local && it.sourceId == uri }
            trackCache[updatedSong.platformKey] = updatedSong
            if (updated != playlist.songs) {
                runCatching { bridge.replaceLocalPlaylistSongs(playlist.id, updated, playlist.metadata) }
            }
        }
    }

    private val onlineMatchesPrefs: SharedPreferences =
        appContext.getSharedPreferences("expressive_local_matches_v1", Context.MODE_PRIVATE)
    private val legacyDownloadDetails = ConcurrentHashMap<Long, Song>()

    private val onlineMatchStorage =
        object : OnlineMatchStorage {
            override fun read(key: String): String? = onlineMatchesPrefs.getString(key, null)

            override fun write(
                key: String,
                value: String,
            ) {
                onlineMatchesPrefs.edit().putString(key, value).apply()
            }
        }

    /** Matches device-local songs to online entries for their cover and lyrics. */
    private val localMatcher: LocalTrackMatcher by lazy {
        LocalTrackMatcher(
            storage = onlineMatchStorage,
            search = { query -> bridge.search(query) },
            scope = scope,
        )
    }

    private val metadataSourceRegistry: MetadataSourceRegistry by lazy {
        MetadataSourceRegistry(
            sources =
                listOf(
                    NeteaseMetadataSource(
                        searchProvider = { query -> bridge.search(query) },
                        detailProvider = { sourceId ->
                            sourceId.toLongOrNull()?.takeIf { it > 0L }?.let { id -> bridge.songDetail(id) }
                        },
                    ),
                    PlatformMetadataSource(
                        platform = MusicPlatform.QQMusic,
                        isAvailable = {
                            MusicPlatform.QQMusic in bridge.state.loggedInPlatforms &&
                                bridge.isPlatformSearchEnabled(MusicPlatform.QQMusic)
                        },
                        searchProvider = { platform, query -> bridge.searchMulti(query, listOf(platform)) },
                    ),
                    PlatformMetadataSource(
                        platform = MusicPlatform.Kugou,
                        isAvailable = {
                            MusicPlatform.Kugou in bridge.state.loggedInPlatforms &&
                                bridge.isPlatformSearchEnabled(MusicPlatform.Kugou)
                        },
                        searchProvider = { platform, query -> bridge.searchMulti(query, listOf(platform)) },
                    ),
                ),
            onSourceUnavailable = { platform, error ->
                Log.i(
                    "TrackMetadata",
                    platform.id + " source unavailable: " + (error.message ?: error.javaClass.simpleName),
                )
            },
        )
    }

    private val trackMetadataMatcher: TrackMetadataMatcher by lazy {
        TrackMetadataMatcher(metadataSourceRegistry, searchPermits = 2)
    }

    /** 歌单链接导入：真实 HTTP 传输、解析器注册表与网易云曲目加载器在此接线。 */
    internal val playlistLinkImportHost: PlaylistLinkImportHost by lazy {
        PlaylistLinkImportHost(bridge)
    }

    /** 链接导入主流程：解析 → 批量匹配 → 结果确认 → 保存为带来源元数据的本地歌单。 */
    private val playlistLinkImportFlow: PlaylistLinkImportFlow by lazy {
        PlaylistLinkImportFlow(
            identify = playlistLinkImportHost::identify,
            resolve = playlistLinkImportHost::resolve,
            matcher = PlaylistTrackBatchMatcher(trackMetadataMatcher),
            createPlaylist = { name, coverUrl, originId, metadata, songs ->
                bridge.createSourcedLocalPlaylist(
                    name = name,
                    originId = originId,
                    metadata = metadata,
                    songs = songs,
                    coverUrl = coverUrl,
                )
            },
            loadPlaylist = { playlistId ->
                safe(null) { bridge.localPlaylists().firstOrNull { it.id == playlistId } }
            },
            replacePlaylist = { playlistId, songs, metadata ->
                safe(false) { bridge.replaceLocalPlaylistSongs(playlistId, songs, metadata) }
            },
        )
    }

    private val adaptationMatchCache: AdaptationMatchCache by lazy {
        AdaptationMatchCache(onlineMatchStorage)
    }

    private val folderPlaylistAdapter: FolderPlaylistAdapter by lazy {
        FolderPlaylistAdapter(
            cache = adaptationMatchCache,
            match = { query -> trackMetadataMatcher.match(query) },
            replacePlaylist = { playlistId, songs, metadata ->
                bridge.replaceLocalPlaylistSongs(playlistId, songs, metadata)
            },
            updateMetadata = { playlistId, metadata ->
                bridge.updateLocalPlaylistMetadata(playlistId, metadata)
            },
            concurrency = 2,
        )
    }

    private val adaptingPlaylists = ConcurrentHashMap.newKeySet<String>()

    private val folderImportFlow: ImportFlowPort by lazy {
        FolderPlaylistImportFlow(
            picker = { pickFolderTree() },
            hasPersistedRead = safFolderPermissions::hasPersistedRead,
            scan = ::scanFolder,
            createPlaylist = { name, metadata, songs ->
                bridge.createSourcedLocalPlaylist(
                    name = name,
                    originId = LocalPlaylistOrigin.FOLDER,
                    metadata = metadata,
                    songs = songs,
                )
            },
        )
    }

    private val folderMaintenanceFlow: ImportFlowPort by lazy {
        FolderPlaylistMaintenanceFlow(
            loadPlaylist = { playlistId ->
                safe(null) { bridge.localPlaylists().firstOrNull { it.id == playlistId } }
            },
            picker = { pickFolderTree() },
            hasPersistedRead = safFolderPermissions::hasPersistedRead,
            scan = ::scanFolder,
            replacePlaylist = { playlistId, songs, metadata ->
                bridge.replaceLocalPlaylistSongs(playlistId, songs, metadata)
            },
            updateMetadata = { playlistId, metadata ->
                bridge.updateLocalPlaylistMetadata(playlistId, metadata)
            },
            releasePermission = safFolderPermissions::release,
        )
    }

    private val folderAdaptationFlow: ImportFlowPort by lazy {
        FolderPlaylistAdaptationFlow(
            loadPlaylist = { playlistId ->
                safe(null) { bridge.localPlaylists().firstOrNull { it.id == playlistId } }
            },
            adapter = folderPlaylistAdapter,
        )
    }

    private val importsPort: ImportFlowPort =
        object : ImportFlowPort, InteractiveImportFlowPort {
            override fun flowSpecFor(request: ImportFlowRequest): ImportFlowSpec? = playlistLinkImportFlow.flowSpecFor(request)

            override suspend fun inspectInput(
                request: ImportFlowRequest,
                text: String,
            ): ImportInputRecognitionUi = playlistLinkImportFlow.inspectInput(request, text)

            override suspend fun saveImportResult(request: ImportSaveRequestUi): ImportFlowResult =
                playlistLinkImportFlow.saveImportResult(request)

            override suspend fun runImportFlow(
                request: ImportFlowRequest,
                onUpdate: (ImportFlowUpdate) -> Unit,
            ): ImportFlowResult {
                if (request.flowId == ImportFlowIds.PLAYLIST_LINK_IMPORT ||
                    request.flowId == ImportFlowIds.PLAYLIST_LINK_REMATCH
                ) {
                    return playlistLinkImportFlow.runImportFlow(request, onUpdate)
                }
                val result =
                    when (request.flowId) {
                        ImportFlowIds.FOLDER_PLAYLIST -> {
                            folderImportFlow.runImportFlow(request, onUpdate)
                        }

                        ImportFlowIds.FOLDER_RESCAN, ImportFlowIds.FOLDER_REAUTH -> {
                            folderMaintenanceFlow.runImportFlow(request, onUpdate)
                        }

                        ImportFlowIds.FOLDER_ADAPT -> {
                            val playlistId = request.arguments[ImportFlowArguments.PLAYLIST_ID].orEmpty()
                            if (playlistId.isNotBlank()) adaptingPlaylists.add(playlistId)
                            try {
                                folderAdaptationFlow.runImportFlow(request, onUpdate)
                            } finally {
                                if (playlistId.isNotBlank()) adaptingPlaylists.remove(playlistId)
                            }
                        }

                        else -> {
                            ImportFlowResult(
                                phase = ImportFlowPhaseUi.Failed,
                                message = "当前版本不支持此操作",
                                actionLabel = null,
                            )
                        }
                    }
                if (result.phase == ImportFlowPhaseUi.Completed &&
                    request.flowId != ImportFlowIds.FOLDER_ADAPT &&
                    request.flowId != ImportFlowIds.PLAYLIST_LINK_REMATCH
                ) {
                    result.playlistId?.let(::enqueueFolderAdaptation)
                }
                return result
            }
        }

    /** 扫描 / 重扫 / 重新授权完成后在后台自动联网适配；不阻塞进度页返回与播放。 */
    private fun enqueueFolderAdaptation(playlistId: String) {
        if (!adaptingPlaylists.add(playlistId)) return
        scope.launch {
            try {
                val playlist = safe(null) { bridge.localPlaylists().firstOrNull { it.id == playlistId } } ?: return@launch
                val treeUri = FolderPlaylistMeta.treeUriOf(playlist.metadata) ?: return@launch
                if (!safFolderPermissions.hasPersistedRead(treeUri)) return@launch
                if (playlist.songs.none { FolderPlaylistAdapter.isManaged(it, treeUri) }) return@launch
                folderPlaylistAdapter.adaptPlaylist(playlist)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // 后台适配失败保留原有本地信息，状态仍可由下次刷新或手动「联网适配」恢复。
            } finally {
                adaptingPlaylists.remove(playlistId)
            }
        }
    }

    private fun maybeAutoAdapt(local: LocalPlaylist) {
        val treeUri = FolderPlaylistMeta.treeUriOf(local.metadata) ?: return
        if (local.metadata[FolderPlaylistMeta.KEY_LAST_SCAN_STATUS] == FolderPlaylistMeta.STATUS_EMPTY) return
        if (!safFolderPermissions.hasPersistedRead(treeUri)) return
        val status = local.metadata[FolderPlaylistMeta.KEY_ADAPT_STATUS]
        val pending =
            status == null ||
                status == FolderPlaylistMeta.ADAPT_PENDING ||
                status == FolderPlaylistMeta.ADAPT_RUNNING ||
                status == FolderPlaylistMeta.ADAPT_FAILED
        if (!pending) return
        enqueueFolderAdaptation(local.id)
    }

    private suspend fun scanFolder(
        treeUri: String,
        onProgress: suspend (FolderScanProgress) -> Unit,
    ): FolderScanOutcome =
        FolderPlaylistScanner(
            reader = SafFolderTreeReader(appContext),
            tagReader = AndroidFolderTagReader(appContext),
            onProgress = onProgress,
        ).scan(treeUri)

    private suspend fun pickFolderTree(): FolderPickResult =
        suspendCancellableCoroutine { continuation ->
            val launch =
                runCatching {
                    folderPicker { result ->
                        if (continuation.isActive) continuation.resume(result)
                    }
                }
            if (launch.isFailure && continuation.isActive) {
                continuation.resume(FolderPickResult.Failed("无法打开系统文件夹选择器"))
            }
        }

    private val sessionFlow = MutableStateFlow(PlayerUiState())
    private val progressFlow = MutableStateFlow(PlaybackProgress())
    private val expressiveUiPrefsFlow = MutableStateFlow(readExpressivePrefs())

    private val audioPort =
        AudioReactivePort {
            val frame = MusicRuntime.playerOrNull()?.audioAnalyzer?.frame()
            if (frame == null) {
                AudioEnergyFrame()
            } else {
                AudioEnergyFrame(
                    level = frame.level,
                    bass = frame.bass,
                    mid = frame.mid,
                    treble = frame.treble,
                    timestampNanos = frame.timestampNanos,
                )
            }
        }

    val ports: MusicPorts by lazy {
        MusicPorts(
            player = playerPort,
            catalog = catalogPort,
            library = libraryPort,
            lyrics = lyricsPort,
            comments = commentsPort,
            accounts = accountsPort,
            settings = settingsPort,
            scripts = scriptsPort,
            artwork = artworkPort,
            update = updateManager,
            audio = audioPort,
            imports = importsPort,
            messages = bridgeMessages,
            localLibraryChanges = localLibraryChanges,
            localTagEditor = LocalTagEditorPort { uri -> editLocalTagsExternally(uri) },
        )
    }

    // region conversion
    private fun Song.toUi(): TrackUi =
        toExpressiveTrack(state.downloadedSongKeys, safDocumentAccessible = safFolderPermissions::isDocumentAccessible)
            .withOnlineCoverHint(this)
            .also { trackCache[it.key] = this }

    private fun Song.toUi(downloadedOverride: Boolean): TrackUi =
        toExpressiveTrack(
            state.downloadedSongKeys,
            downloadedOverride,
            safDocumentAccessible = safFolderPermissions::isDocumentAccessible,
        ).withOnlineCoverHint(this)
            .also { trackCache[it.key] = this }

    /**
     * Local songs and legacy downloads without a saved cover get a pseudo cover URL that
     * ArtworkPort resolves lazily through [localMatcher], so online covers reach every CoverArt
     * slot without blocking library scans on network search.
     */
    private fun TrackUi.withOnlineCoverHint(song: Song): TrackUi {
        if (!coverUrl.isNullOrBlank()) return this
        if (!isLocal && !downloaded) return this
        val hint = coverHintFor(song) ?: return this
        return copy(coverUrl = hint)
    }

    private fun coverHintFor(song: Song): String? {
        if (song.platform == MusicPlatform.Local) {
            return LocalOnlineCover.urlFor(
                song.name,
                song.artist,
                song.durationMs,
                song.sourceId,
                song.localTagFingerprint(),
            )
        }
        val cachedCover = localMatcher.cached(song.name, song.artist, song.durationMs)?.coverUrl
        if (!cachedCover.isNullOrBlank()) return cachedCover
        if (song.name.isBlank()) return null
        return LocalOnlineCover.urlFor(song.name, song.artist, song.durationMs)
    }

    private fun songOf(track: TrackUi): Song? =
        trackCache[track.key] ?: track
            .toLegacySong()
            ?.let { song ->
                // The pseudo cover URL is an expressive-UI detail; never leak it into legacy layers.
                if (LocalOnlineCover.parse(song.coverUrl.orEmpty()) != null) song.copy(coverUrl = null) else song
            }?.also { trackCache[track.key] = it }

    /**
     * Legacy downloads only stored key → URI, so scans can only recover their platform/sourceId
     * and a file-name title. Resolve the online entry once and persist the metadata so their
     * cover, artist and album match newly downloaded songs.
     */
    private suspend fun enrichLegacyDownload(song: Song): Song {
        if (song.platform == MusicPlatform.Local) return song
        if (!song.coverUrl.isNullOrBlank() && song.artist.isNotBlank() && song.artist != "未知艺人") return song
        legacyDownloadDetails[song.id]?.let { return mergeDownloadedDetail(song, it) }
        val detail = safe(null) { bridge.songDetail(song.id) } ?: return song
        val merged = mergeDownloadedDetail(song, detail)
        legacyDownloadDetails[song.id] = merged
        runCatching { bridge.rememberDownloadedMeta(merged) }
        return merged
    }

    private fun mergeDownloadedDetail(
        local: Song,
        detail: Song,
    ): Song =
        local.copy(
            name = detail.name.ifBlank { local.name },
            artist = detail.artist.ifBlank { local.artist },
            artists = detail.artists.ifEmpty { local.artists },
            album = detail.album.ifBlank { local.album },
            albumId = detail.albumId.takeIf { it != 0L } ?: local.albumId,
            artistId = detail.artistId.takeIf { it != 0L } ?: local.artistId,
            durationMs = if (local.durationMs > 0L) local.durationMs else detail.durationMs,
            coverUrl = detail.coverUrl?.takeIf { it.isNotBlank() } ?: local.coverUrl,
            bitrateKbps = if (local.bitrateKbps > 0) local.bitrateKbps else detail.bitrateKbps,
            platformExtra = detail.platformExtra.ifBlank { local.platformExtra },
            albumSourceId = detail.albumSourceId.ifBlank { local.albumSourceId },
            artistSourceId = detail.artistSourceId.ifBlank { local.artistSourceId },
            downloaded = true,
        )

    private fun Playlist.toUi(kindOverride: PlaylistKindUi? = null): PlaylistUi = toExpressivePlaylist(kindOverride)

    private fun LocalPlaylist.toUi(): PlaylistUi = toExpressivePlaylist()

    private fun AlbumBrief.toUi(): PlaylistUi = toExpressivePlaylist()

    private fun ArtistBrief.toUi(): ArtistUi = toExpressiveArtist()

    private fun PlayMode.toUi(): PlayModeUi = toPortPlayMode()

    private fun PlayModeUi.toLegacy(): PlayMode = toLegacyPlayMode()

    private fun QrState.toUi(): QrStateUi =
        when (this) {
            QrState.Waiting -> QrStateUi.Waiting
            QrState.Scanned -> QrStateUi.Scanned
            QrState.Confirmed -> QrStateUi.Confirmed
            QrState.Expired -> QrStateUi.Expired
            QrState.Failed -> QrStateUi.Failed
        }

    private fun SelfCheckItem.toUi(): SelfCheckRowUi =
        SelfCheckRowUi(
            label = label,
            detail = detail,
            level =
                when (level) {
                    SelfCheckLevel.Pass -> 0
                    SelfCheckLevel.Warn -> 1
                    SelfCheckLevel.Fail -> 2
                },
            group = group,
        )

    private fun ScriptInfo.toUi(): ScriptUi =
        ScriptUi(
            id = id,
            name = name,
            version = version,
            description = description,
            enabled = enabled,
            catalogId = catalogId,
            sourceUrl = sourceUrl,
        )

    private suspend fun <T> safe(
        fallback: T,
        block: suspend () -> T,
    ): T =
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            fallback
        }
    // endregion

    // region player
    private val playerPort =
        object : PlayerPort {
            override val session: StateFlow<PlayerUiState> = sessionFlow.asStateFlow()
            override val progress: StateFlow<PlaybackProgress> = progressFlow.asStateFlow()

            override fun play(
                tracks: List<TrackUi>,
                startKey: String,
            ) {
                val songs = tracks.mapNotNull(::songOf)
                if (songs.isEmpty()) return
                val start = songOf(tracks.firstOrNull { it.key == startKey } ?: tracks.first()) ?: songs.first()
                bridge.playFrom(songs, start)
            }

            override fun toggle() = bridge.toggle()

            override fun next() = bridge.next()

            override fun previous() = bridge.previous()

            override fun seekTo(positionMs: Long) = bridge.seek(positionMs.coerceAtLeast(0L))

            override fun playQueueIndex(index: Int) = bridge.playQueueIndex(index)

            override fun moveQueueItem(
                from: Int,
                to: Int,
            ) = bridge.moveQueueItem(from, to)

            override fun setPlayMode(mode: PlayModeUi) = bridge.setPlayMode(mode.toLegacy())

            override suspend fun setLiked(
                track: TrackUi,
                like: Boolean,
            ): Boolean {
                val song = songOf(track) ?: return false
                return bridge.likeSong(song.id, like)
            }

            override fun setPlaybackQuality(level: String?) = bridge.setPlaybackQuality(level)

            override fun enterHeartMode(fromHome: Boolean) = bridge.enterHeartMode(fromHome)

            override fun exitHeartMode() = bridge.exitHeartMode()

            override fun sendAppToBack() = bridge.sendAppToBack()
        }

    private val artworkPort =
        object : ArtworkPort {
            override suspend fun image(
                url: String,
                maxEdge: Int,
            ) = withContext(Dispatchers.IO) {
                LocalOnlineCover.sourceUri(url)?.let { sourceUri ->
                    LocalEmbeddedArtwork.image(appContext, sourceUri, maxEdge)?.let { return@withContext it }
                }
                resolveOnlineCoverUrl(url)?.let { bridge.image(it, maxEdge) }
            }

            override suspend fun palette(url: String): List<Int>? =
                withContext(Dispatchers.IO) {
                    LocalOnlineCover.sourceUri(url)?.let { sourceUri ->
                        LocalEmbeddedArtwork.image(appContext, sourceUri, 512)?.let { image ->
                            return@withContext CoverPalette.extract(image.asAndroidBitmap())
                        }
                    }
                    resolveOnlineCoverUrl(url)?.let { bridge.coverPalette(it) }
                }
        }

    /** Resolves pseudo local-cover URLs to real online artwork URLs (null when unmatched). */
    private suspend fun resolveOnlineCoverUrl(url: String): String? {
        val query = LocalOnlineCover.parse(url) ?: return url
        val match = safe(null) { localMatcher.match(query.first, query.second, query.third) } ?: return null
        return match.coverUrl?.takeIf { it.isNotBlank() }
    }
    // endregion

    // region catalog
    private val catalogPort =
        object : CatalogPort {
            override suspend fun today(): TodayUi =
                coroutineScope {
                    val loggedIn = state.loggedIn
                    val dailyDeferred = async { safe(emptyList<Song>()) { bridge.dailySongs() } }
                    val heartDeferred = async { safe(emptyList<Song>()) { bridge.heartPoolSongs() } }
                    val playlistsDeferred =
                        async {
                            safe(emptyList<Playlist>()) { bridge.personalPlaylists() }
                                .filterNot { it.kind == PlaylistKind.Liked || it.name.contains("喜欢的音乐") }
                                .take(10)
                                .map { it.toUi(PlaylistKindUi.Playlist) }
                        }
                    val newReleasesDeferred =
                        async {
                            safe(emptyList<Playlist>()) { bridge.newReleases() }
                                .take(8)
                                .map { it.toUi(PlaylistKindUi.NewRelease) }
                        }
                    val hotPlaylistsDeferred =
                        async {
                            safe(emptyList<Playlist>()) { bridge.hotPlaylists() }
                                .take(10)
                                .map { it.toUi(PlaylistKindUi.Playlist) }
                        }
                    val newAlbumsDeferred =
                        async {
                            safe(emptyList<Playlist>()) { bridge.newAlbums() }
                                .take(10)
                                .map { it.toUi(PlaylistKindUi.Album) }
                        }
                    val chartsDeferred =
                        async {
                            safe(emptyList<Playlist>()) { bridge.toplists() }
                                .take(6)
                                .map { it.toUi(PlaylistKindUi.Chart) }
                        }
                    val daily = dailyDeferred.await()
                    val heartPool = heartDeferred.await()
                    val playlists = playlistsDeferred.await()
                    val newReleases = newReleasesDeferred.await()
                    val hotPlaylists = hotPlaylistsDeferred.await()
                    val newAlbums = newAlbumsDeferred.await()
                    val charts = chartsDeferred.await()
                    val note =
                        when {
                            daily.isNotEmpty() -> ""
                            !loggedIn -> "登录网易云音乐后可获取每日推荐"
                            else -> "每日推荐暂时没有返回内容"
                        }
                    TodayUi(
                        daily = daily.map { it.toUi() },
                        heartPool = heartPool.map { it.toUi() },
                        playlists = playlists,
                        newReleases = newReleases,
                        note = note,
                        dailyPlaylist = daily.toDailyPlaylist(),
                        heartPlaylist = heartPool.toHeartPlaylist(),
                        hotPlaylists = hotPlaylists,
                        newAlbums = newAlbums,
                        charts = charts,
                    )
                }

            override suspend fun newReleases(): List<PlaylistUi> =
                safe(emptyList()) { bridge.newReleases() }.map { it.toUi(PlaylistKindUi.NewRelease) }

            override suspend fun newAlbums(
                offset: Int,
                limit: Int,
            ): List<PlaylistUi> =
                safe(emptyList()) { bridge.newAlbums(offset = offset, limit = limit) }.map { it.toUi(PlaylistKindUi.Album) }

            override suspend fun hotPlaylists(
                offset: Int,
                limit: Int,
            ): List<PlaylistUi> =
                safe(emptyList()) { bridge.hotPlaylists(offset = offset, limit = limit) }.map { it.toUi(PlaylistKindUi.Playlist) }

            override suspend fun charts(): List<PlaylistUi> = safe(emptyList()) { bridge.toplists() }.map { it.toUi(PlaylistKindUi.Chart) }

            override suspend fun playlistSquare(
                category: String,
                offset: Int,
                limit: Int,
            ): List<PlaylistUi> = safe(emptyList()) { bridge.playlistSquare(category, offset, limit) }.map { it.toUi() }

            override suspend fun search(query: String): SearchUiResult {
                val results =
                    try {
                        bridge.searchMulti(query)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (throwable: Throwable) {
                        return SearchUiResult(
                            warnings = listOf("搜索失败：${throwable.message ?: "请检查网络后重试"}"),
                        )
                    }
                return SearchUiResult(
                    songs = results.songs.map { it.toUi() },
                    albums = results.albums.map { it.toUi() },
                    artists = results.artists.map { it.toUi() },
                    warnings = results.platformErrors.map { "${it.platform.label}：${it.message}" },
                )
            }

            override suspend fun playlistDetail(playlist: PlaylistUi): DetailUi {
                if (playlist.kind == PlaylistKindUi.Daily || playlist.kind == PlaylistKindUi.Heart) {
                    val songs =
                        try {
                            if (playlist.kind == PlaylistKindUi.Daily) {
                                bridge.dailySongs()
                            } else {
                                bridge.heartPoolSongs()
                            }
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Throwable) {
                            emptyList()
                        }
                    return DetailUi(
                        title = playlist.title,
                        subtitle = playlist.subtitle,
                        coverUrl = songs.firstOrNull()?.coverUrl ?: playlist.coverUrl,
                        description =
                            if (playlist.kind == PlaylistKindUi.Daily) {
                                "根据你的口味每日更新，可播放全部或随机播放。"
                            } else {
                                "为你保留的心动推荐，可播放全部或随机播放。"
                            },
                        tracks = songs.map { it.toUi() },
                        warning = if (songs.isEmpty()) "暂时没有可播放的歌曲，请稍后重试" else null,
                    )
                }
                val result = bridge.playlistSongsResult(playlist.id)
                val subscribed =
                    if (playlist.kind == PlaylistKindUi.Playlist && playlist.sourceId.toLongOrNull()?.let { it > 0L } == true) {
                        safe(null) { bridge.playlistSubscribed(playlist.id) }
                    } else {
                        null
                    }
                return DetailUi(
                    title = playlist.title,
                    subtitle = playlist.subtitle,
                    coverUrl = playlist.coverUrl,
                    description = "",
                    tracks = result.value.map { it.toUi() },
                    warning = result.error?.message,
                    playlistSubscribed = subscribed,
                )
            }

            override suspend fun setPlaylistSubscribed(
                playlistId: Long,
                subscribe: Boolean,
            ): Boolean {
                if (playlistId <= 0L) return false
                return safe(false) { bridge.setPlaylistSubscribed(playlistId, subscribe) }
            }

            override suspend fun albumDetail(album: PlaylistUi): DetailUi {
                val platform = MusicPlatform.fromId(album.platformId) ?: MusicPlatform.Netease
                return if (platform == MusicPlatform.Netease) {
                    val albumId = album.sourceId.toLongOrNull() ?: album.id
                    val songs: List<Song>? = safe<List<Song>?>(null) { bridge.albumSongs(albumId) }
                    val description = safe<String?>(null) { bridge.albumDescription(albumId) }
                    DetailUi(
                        title = album.title,
                        subtitle = album.subtitle.ifBlank { "专辑" },
                        coverUrl = album.coverUrl,
                        description = description.orEmpty(),
                        tracks = songs.orEmpty().map { it.toUi() },
                        warning = if (songs == null) "专辑加载失败，请检查网络或稍后重试" else null,
                    )
                } else {
                    val detail = safe(null) { bridge.albumDetail(platform, album.sourceId.ifBlank { album.id.toString() }) }
                    if (detail == null) {
                        DetailUi(
                            title = album.title,
                            subtitle = album.subtitle,
                            coverUrl = album.coverUrl,
                            warning = "该平台专辑暂时无法加载，可能尚未登录或音源服务未就绪",
                        )
                    } else {
                        DetailUi(
                            title = detail.name.ifBlank { album.title },
                            subtitle = detail.artist.ifBlank { album.subtitle },
                            coverUrl = detail.coverUrl ?: album.coverUrl,
                            description = listOf(detail.desc, detail.publishDate).filter { it.isNotBlank() }.joinToString("\n"),
                            tracks = detail.songs.map { it.toUi() },
                        )
                    }
                }
            }

            override suspend fun artistDetail(artist: ArtistUi): DetailUi {
                val platform = MusicPlatform.fromId(artist.platformId) ?: MusicPlatform.Netease
                return if (platform == MusicPlatform.Netease) {
                    val info = safe<ArtistInfo?>(null) { bridge.artistInfo(artist.id) }
                    val songs = safe(emptyList<Song>()) { bridge.artistSongs(artist.id) }
                    DetailUi(
                        title = artist.name,
                        subtitle = "歌手",
                        coverUrl = info?.avatarUrl ?: artist.avatarUrl,
                        description = listOfNotNull(info?.brief, info?.desc).filter { it.isNotBlank() }.distinct().joinToString("\n"),
                        tracks = songs.map { it.toUi() },
                    )
                } else {
                    val detail = safe(null) { bridge.artistDetail(platform, artist.sourceId.ifBlank { artist.id.toString() }) }
                    if (detail == null) {
                        DetailUi(
                            title = artist.name,
                            subtitle = "${platform.label} · 歌手",
                            coverUrl = artist.avatarUrl,
                            warning = "该平台歌手信息暂时无法加载，可能尚未登录或音源服务未就绪",
                        )
                    } else {
                        DetailUi(
                            title = detail.name.ifBlank { artist.name },
                            subtitle = "${platform.label} · 歌手",
                            coverUrl = detail.avatarUrl ?: artist.avatarUrl,
                            description = listOf(detail.brief, detail.desc).filter { it.isNotBlank() }.distinct().joinToString("\n"),
                            tracks = detail.hotSongs.map { it.toUi() },
                        )
                    }
                }
            }

            override suspend fun artistAlbums(artist: ArtistUi): List<PlaylistUi> {
                val platform = MusicPlatform.fromId(artist.platformId) ?: MusicPlatform.Netease
                return if (platform == MusicPlatform.Netease) {
                    safe(emptyList()) { bridge.artistAlbums(artist.id) }.map { it.toUi(PlaylistKindUi.Album) }
                } else {
                    val detail = safe(null) { bridge.artistDetail(platform, artist.sourceId.ifBlank { artist.id.toString() }) }
                    detail?.albums.orEmpty().map { ref ->
                        PlaylistUi(
                            id = syntheticSongId(platform, ref.sourceId),
                            title = ref.name,
                            subtitle = ref.artist,
                            coverUrl = ref.coverUrl,
                            kind = PlaylistKindUi.Album,
                            stableKey = "album:${platform.id}:${ref.sourceId}",
                            platformId = platform.id,
                            sourceId = ref.sourceId,
                            sourceLabels = if (platform == MusicPlatform.Netease) emptyList() else listOf(platform.label),
                            platformLabel = platform.label,
                        )
                    }
                }
            }

            override fun searchHistory(): List<String> = bridge.searchHistory()

            override fun recordSearch(query: String) = bridge.addSearchHistory(query)

            override fun removeSearchHistory(query: String) = bridge.removeSearchHistory(query)

            override fun clearSearchHistory() = bridge.clearSearchHistory()
        }
    // endregion

    // region library / lyrics / accounts
    private val libraryPort =
        object : LibraryPort {
            override suspend fun personalPlaylists(): List<PlaylistUi> =
                safe(emptyList()) { bridge.personalPlaylists() }
                    .filterNot { it.kind == PlaylistKind.Liked || it.name.contains("喜欢的音乐") }
                    .map { it.toUi(PlaylistKindUi.Playlist) }

            override suspend fun likedPlaylist(): PlaylistUi? =
                safe<PlaylistUi?>(null) {
                    bridge
                        .personalPlaylists()
                        .firstOrNull { it.kind == PlaylistKind.Liked || it.name.contains("喜欢的音乐") }
                        ?.toUi()
                }

            override suspend fun localPlaylists(): List<PlaylistUi> {
                val locals =
                    safe(emptyList()) { bridge.localPlaylists() }
                        .sortedBy { it.order }
                        .map { reconcileFolderPermission(it) }
                        .map { reconcileAdaptationState(it) }
                locals.forEach(::maybeAutoAdapt)
                return locals.map { local ->
                    val ui = local.toUi()
                    val cover = ui.coverUrl?.takeIf { it.isNotBlank() } ?: local.songs.firstOrNull()?.let(::coverHintFor)
                    if (cover == null) ui else ui.copy(coverUrl = cover)
                }
            }

            private suspend fun reconcileAdaptationState(local: LocalPlaylist): LocalPlaylist {
                val status = local.metadata[FolderPlaylistMeta.KEY_ADAPT_STATUS] ?: return local
                if (status != FolderPlaylistMeta.ADAPT_RUNNING) return local
                if (adaptingPlaylists.contains(local.id)) return local
                val metadata = local.metadata + (FolderPlaylistMeta.KEY_ADAPT_STATUS to FolderPlaylistMeta.ADAPT_PENDING)
                safe(false) { bridge.updateLocalPlaylistMetadata(local.id, metadata) }
                return local.copy(metadata = metadata)
            }

            /**
             * 按系统当前持久授权核对文件夹歌单状态：授权被撤销时落盘 `permissionRevoked`，
             * 用户重新授予后恢复 `ok`；非文件夹歌单或状态未变时不写盘。
             */
            private suspend fun reconcileFolderPermission(local: LocalPlaylist): LocalPlaylist {
                val treeUri = FolderPlaylistMeta.treeUriOf(local.metadata) ?: return local
                val readable = safFolderPermissions.hasPersistedRead(treeUri)
                val current = local.metadata[FolderPlaylistMeta.KEY_LAST_SCAN_STATUS]
                val target =
                    when {
                        !readable -> FolderPlaylistMeta.STATUS_PERMISSION_REVOKED
                        current == FolderPlaylistMeta.STATUS_PERMISSION_REVOKED -> FolderPlaylistMeta.STATUS_OK
                        else -> return local
                    }
                if (target == current) return local
                val metadata = local.metadata + (FolderPlaylistMeta.KEY_LAST_SCAN_STATUS to target)
                safe(false) { bridge.updateLocalPlaylistMetadata(local.id, metadata) }
                return local.copy(metadata = metadata)
            }

            override suspend fun createLocalPlaylist(name: String): PlaylistUi? = safe(null) { bridge.createLocalPlaylist(name)?.toUi() }

            override suspend fun createSourcedLocalPlaylist(
                name: String,
                originId: String,
                metadata: Map<String, String>,
                tracks: List<TrackUi>,
            ): PlaylistUi? {
                val songs = tracks.mapNotNull(::songOf)
                if (songs.size != tracks.size) return null
                return safe(null) { bridge.createSourcedLocalPlaylist(name, originId, metadata, songs)?.toUi() }
            }

            override suspend fun replaceLocalPlaylistTracks(
                playlistId: String,
                tracks: List<TrackUi>,
                metadata: Map<String, String>?,
            ): Boolean {
                val songs = tracks.mapNotNull(::songOf)
                if (songs.size != tracks.size) return false
                return safe(false) { bridge.replaceLocalPlaylistSongs(playlistId, songs, metadata) }
            }

            override suspend fun updateLocalPlaylistMetadata(
                playlistId: String,
                metadata: Map<String, String>,
            ): Boolean = safe(false) { bridge.updateLocalPlaylistMetadata(playlistId, metadata) }

            override suspend fun renameLocalPlaylist(
                playlistId: String,
                name: String,
            ): Boolean = safe(false) { bridge.renameLocalPlaylist(playlistId, name) }

            override suspend fun deleteLocalPlaylist(playlistId: String): Boolean = safe(false) { bridge.deleteLocalPlaylist(playlistId) }

            override suspend fun addTracksToLocalPlaylist(
                playlistId: String,
                tracks: List<TrackUi>,
            ): Boolean {
                val songs = tracks.mapNotNull(::songOf)
                if (songs.isEmpty()) return false
                return safe(false) { bridge.addSongsToLocalPlaylist(playlistId, songs) }
            }

            override suspend fun removeTracksFromLocalPlaylist(
                playlistId: String,
                trackKeys: Set<String>,
            ): Boolean {
                if (trackKeys.isEmpty()) return false
                return safe(false) { bridge.removeSongsFromLocalPlaylist(playlistId, trackKeys) }
            }

            override suspend fun reorderLocalPlaylistTracks(
                playlistId: String,
                orderedTrackKeys: List<String>,
            ): Boolean {
                if (orderedTrackKeys.isEmpty()) return false
                return safe(false) { bridge.reorderLocalPlaylist(playlistId, orderedTrackKeys) }
            }

            override suspend fun reorderLocalPlaylists(orderedIds: List<String>): Boolean {
                if (orderedIds.isEmpty()) return false
                return safe(false) { bridge.reorderLocalPlaylists(orderedIds) }
            }

            override suspend fun createOnlinePlaylist(name: String): PlaylistUi? {
                if (name.isBlank()) return null
                return safe(null) { bridge.createOnlinePlaylist(name)?.toUi(PlaylistKindUi.Playlist) }
            }

            override suspend fun addTrackToOnlinePlaylist(
                playlistId: Long,
                track: TrackUi,
            ): Boolean {
                val song = songOf(track) ?: return false
                if (song.platform != MusicPlatform.Netease) return false
                return safe(false) { bridge.addSongToOnlinePlaylist(playlistId, song) }
            }

            override suspend fun removeTrackFromOnlinePlaylist(
                playlistId: Long,
                track: TrackUi,
            ): Boolean {
                val song = songOf(track) ?: return false
                if (song.platform != MusicPlatform.Netease) return false
                return safe(false) { bridge.removeSongFromOnlinePlaylist(playlistId, song) }
            }

            override suspend fun reorderOnlinePlaylistTracks(
                playlistId: Long,
                orderedTrackKeys: List<String>,
            ): Boolean {
                if (playlistId <= 0L || orderedTrackKeys.isEmpty()) return false
                val ids =
                    orderedTrackKeys.map { key ->
                        val direct = key.removePrefix("wy:").substringBefore(':').toLongOrNull()
                        val cached = trackCache[key]?.takeIf { it.platform == MusicPlatform.Netease }?.id
                        (direct ?: cached)?.takeIf { it > 0L } ?: return false
                    }
                return safe(false) { bridge.reorderOnlinePlaylist(playlistId, ids) }
            }

            override suspend fun localTracks(): List<TrackUi> = localFolder(null).allTracks

            override suspend fun localFolder(folderId: String?): LocalFolderPageUi {
                val tree =
                    localFolderTree
                        ?: safe<LocalFolderTree?>(null) {
                            val songs = bridge.scanLocalMusic().filter { it.platform == MusicPlatform.Local }
                            LocalFolderTree.build(
                                songs.map { song ->
                                    LocalFolderTrack(
                                        volumeId = song.localVolumeId.ifBlank { "local" },
                                        volumeLabel = song.localVolumeLabel.ifBlank { "本地存储" },
                                        folderSegments = song.localFolder.split('/').filter { it.isNotBlank() },
                                        track = song.toUi(),
                                    )
                                },
                            )
                        }?.also { localFolderTree = it }
                return tree?.page(folderId) ?: LocalFolderPageUi()
            }

            override fun invalidateLocalCache() {
                localFolderTree = null
            }

            override suspend fun downloadedTracks(): List<TrackUi> =
                safe(emptyList()) { bridge.scanDownloadedMusic() }
                    .map { enrichLegacyDownload(it) }
                    .map { it.toUi(downloadedOverride = true) }

            override suspend fun recentTracks(): List<TrackUi> = state.recentSongs.map { it.toUi() }

            override suspend fun likedTracks(): List<TrackUi> {
                val playlists = safe(emptyList()) { bridge.personalPlaylists() }
                val liked =
                    playlists.firstOrNull { it.kind == PlaylistKind.Liked || it.name.contains("喜欢的音乐") }
                        ?: return emptyList()
                val result = safe(MusicLoadResult(emptyList<Song>())) { bridge.playlistSongsResult(liked.id) }
                return result.value.map { it.toUi() }
            }

            override suspend fun localPlaylistTracks(playlist: PlaylistUi): DetailUi {
                val local = safe(emptyList()) { bridge.localPlaylists() }.firstOrNull { it.id == playlist.sourceId }
                return if (local == null) {
                    DetailUi(
                        title = playlist.title,
                        subtitle = playlist.subtitle,
                        coverUrl = playlist.coverUrl,
                        warning = "本地歌单不存在或已被删除",
                    )
                } else {
                    val reconciled = reconcileFolderPermission(local)
                    val treeUri = FolderPlaylistMeta.treeUriOf(reconciled.metadata)
                    // 首次打开旧版文件夹歌单：恢复扫描时的内嵌标签/文件名元数据并写回。
                    val migratedSongs =
                        withContext(Dispatchers.IO) {
                            migrateStoredFolderTags(appContext, reconciled.songs, treeUri)
                        }
                    val effective =
                        if (migratedSongs !== reconciled.songs) {
                            runCatching {
                                bridge.replaceLocalPlaylistSongs(reconciled.id, migratedSongs, reconciled.metadata)
                            }
                            reconciled.copy(songs = migratedSongs)
                        } else {
                            reconciled
                        }
                    val warning =
                        if (treeUri != null && !safFolderPermissions.hasPersistedRead(treeUri)) {
                            "文件夹授权已失效，歌曲暂时不可用；请在歌单菜单中点击「重新授权」"
                        } else {
                            null
                        }
                    val unreadableDocuments =
                        withContext(Dispatchers.IO) {
                            LocalPlaybackPolicy.unreadableLocalDocuments(reconciled.songs) { documentUri ->
                                safFolderPermissions.isDocumentReadable(documentUri)
                            }
                        }
                    DetailUi(
                        title = reconciled.name,
                        subtitle =
                            FolderPlaylistMeta.withAdaptStatus(
                                "${effective.songs.size} 首歌曲",
                                effective.metadata,
                            ),
                        warning = warning,
                        coverUrl =
                            effective.coverUrl?.takeIf { it.isNotBlank() }
                                ?: effective.songs.firstOrNull()?.let(::coverHintFor),
                        tracks =
                            effective.songs.map { song ->
                                val track = song.toUi()
                                if (song.platform == MusicPlatform.Local && song.sourceId in unreadableDocuments) {
                                    track.copy(unavailable = true)
                                } else {
                                    track
                                }
                            },
                    )
                }
            }

            override fun hasLocalPermission(): Boolean = bridge.hasLocalMusicPermission()

            override suspend fun requestLocalPermission(): Boolean =
                suspendCancellableCoroutine { continuation ->
                    runCatching {
                        bridge.requestLocalMusicPermission { granted ->
                            if (continuation.isActive) continuation.resume(granted)
                        }
                    }.onFailure {
                        if (continuation.isActive) continuation.resume(false)
                    }
                }

            override fun download(
                tracks: List<TrackUi>,
                qualityLevel: String?,
            ) {
                val songs = tracks.mapNotNull(::songOf).filter { it.platform != MusicPlatform.Local }
                if (songs.isNotEmpty()) bridge.downloadSongs(songs, qualityLevel)
            }

            override suspend fun downloadQualities(tracks: List<TrackUi>): List<DownloadQualityUi> {
                val songs = tracks.mapNotNull(::songOf).filter { it.platform != MusicPlatform.Local }
                if (songs.isEmpty()) return emptyList()
                if (songs.size == 1) {
                    val song = songs.first()
                    val qualities =
                        if (song.platform == MusicPlatform.Netease) {
                            safe(emptyList()) { bridge.songQualities(song.sourceId.toLongOrNull() ?: song.id) }
                        } else {
                            emptyList()
                        }
                    return buildDownloadQualities(qualities, song.durationMs, singleTrack = true)
                }
                val averageDuration =
                    songs
                        .map { it.durationMs }
                        .filter { it > 0L }
                        .average()
                        .takeIf { !it.isNaN() }
                        ?.toLong() ?: 0L
                return defaultDownloadQualities(averageDuration)
            }

            override suspend fun deleteDownload(track: TrackUi): Boolean {
                val song = songOf(track) ?: return false
                return safe(false) { bridge.deleteDownloadedSong(song) }
            }
        }

    private val lyricsPort =
        object : LyricsPort {
            override suspend fun lyrics(track: TrackUi): LyricsUi =
                withContext(Dispatchers.IO) {
                    val original = songOf(track) ?: return@withContext LyricsUi(track.key, message = "无法识别歌曲来源")
                    if (original.platform == MusicPlatform.Local) {
                        // 本地文件：优先内嵌歌词，其次同目录同名 .lrc，最后才走原有在线匹配补充。
                        val embedded =
                            runCatching {
                                LocalTagStore
                                    .get(appContext)
                                    .readLyrics(original.sourceId, original.sizeBytes, original.localFileModifiedMs)
                            }.getOrNull()
                        val rawLyrics = embedded ?: LocalSidecarLyrics.read(appContext, original.sourceId)
                        if (!rawLyrics.isNullOrBlank()) {
                            val localLines = parseLocalLyricLines(rawLyrics, original.durationMs).map { it.toPortLine() }
                            return@withContext LyricsUi(
                                trackKey = track.key,
                                lines = localLines,
                                message = if (localLines.isEmpty()) "内嵌歌词为空" else null,
                            )
                        }
                    }
                    val song =
                        if (original.platform == MusicPlatform.Local) {
                            // Local files have no platform id: match them online first, then reuse the
                            // matched catalogue entry for lyrics.
                            val match =
                                safe(null) { localMatcher.match(original.name, original.artist, original.durationMs) }
                                    ?: return@withContext LyricsUi(track.key, message = "未匹配到在线歌词")
                            match.toSong()
                        } else {
                            original
                        }
                    val load: MusicLoadResult<List<LyricLine>> =
                        if (song.platform == MusicPlatform.Netease) {
                            try {
                                bridge.lyricResult(song.sourceId.toLongOrNull() ?: song.id)
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (throwable: Throwable) {
                                MusicLoadResult(
                                    emptyList(),
                                    MusicLoadError(MusicLoadErrorKind.Unknown, throwable.message ?: "歌词加载失败"),
                                )
                            }
                        } else {
                            try {
                                MusicLoadResult(bridge.lyricFor(song) ?: emptyList())
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (throwable: Throwable) {
                                MusicLoadResult(
                                    emptyList(),
                                    MusicLoadError(MusicLoadErrorKind.Unknown, throwable.message ?: "歌词加载失败"),
                                )
                            }
                        }
                    val lines = load.value.map { it.toPortLine() }
                    val message =
                        when {
                            load.error != null -> load.error?.message ?: "歌词加载失败"
                            lines.isEmpty() -> "这首歌暂时没有歌词"
                            else -> null
                        }
                    LyricsUi(trackKey = track.key, lines = lines, message = message)
                }

            override suspend fun comments(track: TrackUi): List<CommentUi> {
                val song = songOf(track) ?: return emptyList()
                val comments: List<CommentItem> =
                    try {
                        bridge.commentsFor(song)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        emptyList()
                    }
                return comments.map { it.toUi() }
            }

            override fun sharePoster(
                track: TrackUi,
                line: String?,
                translation: String?,
            ) {
                val song = songOf(track) ?: return
                if (!song.coverUrl.isNullOrBlank()) {
                    bridge.shareLyricPoster(song, line, translation)
                    return
                }
                val hint = track.coverUrl?.let(LocalOnlineCover::parse)
                if (song.platform == MusicPlatform.Local || hint != null) {
                    scope.launch {
                        val match =
                            safe(null) {
                                if (hint != null) {
                                    localMatcher.match(hint.first, hint.second, hint.third)
                                } else {
                                    localMatcher.match(song.name, song.artist, song.durationMs)
                                }
                            }
                        val posterSong = match?.coverUrl?.takeIf { it.isNotBlank() }?.let { song.copy(coverUrl = it) } ?: song
                        bridge.shareLyricPoster(posterSong, line, translation)
                    }
                } else {
                    bridge.shareLyricPoster(song, line, translation)
                }
            }
        }

    private fun CommentItem.toUi(): CommentUi =
        CommentUi(
            id = id,
            user = user,
            avatarUrl = avatarUrl,
            content = content,
            liked = liked,
            time = time,
            userId = userId,
            likedByMe = likedByMe,
            timeMs = timeMs,
            replyCount = replyCount,
            replyToUser = replyToUser,
            replyToContent = replyToContent,
        )

    private fun CommentPage.toUi(
        offset: Int,
        limit: Int,
    ): CommentPageUi =
        CommentPageUi(
            total = total,
            comments = comments.map { it.toUi() },
            hotComments = if (offset == 0) hotComments.map { it.toUi() } else emptyList(),
            hasMore = total > offset + comments.size || comments.size >= limit,
        )

    private fun requireNeteaseCommentId(track: TrackUi): Long? {
        if (track.platformId.isNotBlank() && track.platformId != "wy") return null
        return songOf(track)?.id ?: trackCache.entries
            .firstOrNull { it.key == track.key }
            ?.value
            ?.id
    }

    private val commentsPort =
        object : CommentsPort {
            override val isLoggedIn: Boolean
                get() = state.loggedIn

            override val currentUserId: Long
                get() =
                    state.accounts
                        .firstOrNull { it.platform == MusicPlatform.Netease && it.loggedIn }
                        ?.userId
                        ?.toLongOrNull()
                        ?: 0L

            override suspend fun page(
                track: TrackUi,
                offset: Int,
                limit: Int,
            ): CommentPageUi {
                val id = requireNeteaseCommentId(track) ?: return CommentPageUi(warning = "当前歌曲暂不支持网易云评论")
                val page =
                    try {
                        bridge.commentPage(id, offset, limit)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        null
                    }
                return page?.toUi(offset, limit) ?: CommentPageUi(warning = "评论加载失败，请稍后重试")
            }

            override suspend fun replies(
                track: TrackUi,
                parentId: Long,
                offset: Int,
                limit: Int,
            ): CommentPageUi {
                val id = requireNeteaseCommentId(track) ?: return CommentPageUi(warning = "当前歌曲暂不支持网易云评论")
                val page =
                    try {
                        bridge.commentReplies(id, parentId, offset, limit)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        null
                    }
                return page?.toUi(0, limit) ?: CommentPageUi(warning = "回复加载失败，请稍后重试")
            }

            override suspend fun like(
                track: TrackUi,
                commentId: Long,
                like: Boolean,
            ): CommentActionResultUi {
                val id = requireNeteaseCommentId(track) ?: return CommentActionResultUi(message = "当前歌曲暂不支持评论操作")
                val ok =
                    try {
                        bridge.likeComment(id, commentId, like)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        false
                    }
                return if (ok) CommentActionResultUi(ok = true) else CommentActionResultUi(message = "操作失败，请确认已登录后重试")
            }

            override suspend fun post(
                track: TrackUi,
                content: String,
                replyTo: CommentUi?,
            ): CommentActionResultUi {
                val id = requireNeteaseCommentId(track) ?: return CommentActionResultUi(message = "当前歌曲暂不支持评论操作")
                val result =
                    try {
                        bridge.postComment(id, content, replyTo?.id)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        null
                    }
                return result?.let { r ->
                    CommentActionResultUi(ok = r.ok, message = r.message, comment = r.comment?.toUi())
                } ?: CommentActionResultUi(message = "网络异常，请稍后再试")
            }

            override suspend fun delete(
                track: TrackUi,
                commentId: Long,
            ): CommentActionResultUi {
                val id = requireNeteaseCommentId(track) ?: return CommentActionResultUi(message = "当前歌曲暂不支持评论操作")
                val result =
                    try {
                        bridge.deleteComment(id, commentId)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        null
                    }
                return result?.let { CommentActionResultUi(ok = it.ok, message = it.message) }
                    ?: CommentActionResultUi(message = "网络异常，请稍后再试")
            }
        }

    private val accountsPort =
        object : AccountsPort {
            override suspend fun createQr(platformId: String): QrStartUi {
                val platform = MusicPlatform.fromId(platformId) ?: return QrStartUi("", null, "未知平台")
                val channel = bridge.loginChannel(platform) ?: return QrStartUi("", null, "${platform.label} 暂不支持扫码登录")
                var payload: QrPayload? = null
                val failure =
                    try {
                        payload = channel.createQr()
                        if (payload == null) channel.lastError() ?: "暂时无法获取二维码，请稍后重试" else null
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (throwable: Throwable) {
                        throwable.message ?: "获取二维码失败"
                    }
                val created = payload
                return if (created == null || failure != null) {
                    QrStartUi("", null, failure ?: "暂时无法获取二维码")
                } else {
                    QrStartUi(key = created.key, bitmap = created.bitmap)
                }
            }

            override suspend fun pollQr(
                platformId: String,
                key: String,
            ): QrPollUi {
                val platform = MusicPlatform.fromId(platformId) ?: return QrPollUi(QrStateUi.Failed, "未知平台")
                val channel = bridge.loginChannel(platform) ?: return QrPollUi(QrStateUi.Failed, "该平台暂不支持扫码登录")
                val status: QrLoginStatus =
                    try {
                        channel.checkQr(key)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (throwable: Throwable) {
                        return QrPollUi(QrStateUi.Failed, throwable.message ?: "登录状态查询失败")
                    }
                return QrPollUi(
                    state = status.state.toUi(),
                    message = status.message,
                    nickname = status.nickname,
                )
            }

            override fun logout(platformId: String) {
                val platform = MusicPlatform.fromId(platformId) ?: return
                runCatching { bridge.loginChannel(platform)?.logout() }
            }

            override suspend fun stats(): StatsUi {
                val stats: PlayStats = safe(PlayStats(0, 0, 0, 0, emptyList(), emptyList(), List(24) { 0 })) { bridge.stats() }
                val hourly = stats.hourly.take(24).let { if (it.size < 24) it + List(24 - it.size) { 0 } else it }
                return StatsUi(
                    totalPlays = stats.totalPlays,
                    todayMinutes = stats.todayMinutes,
                    weekMinutes = stats.weekMinutes,
                    streakDays = stats.streakDays,
                    topSongs = stats.topSongs.map { StatRowUi(name = it.name, subtitle = it.artist, value = it.plays) },
                    topArtists = stats.topArtists.map { StatRowUi(name = it.name, value = it.plays) },
                    hourly = hourly,
                    note = stats.note,
                )
            }

            override suspend fun profile(): ProfileUi? =
                safe(null) { bridge.profile() }?.let { ProfileUi(nickname = it.nickname, avatarUrl = it.avatarUrl, vip = it.vip) }
        }
    // endregion

    // region settings
    private val settingsPort =
        object : SettingsPort {
            override val preferences: StateFlow<UiPreferences> =
                combine(
                    snapshotFlow {
                        OldPrefsSnapshot(
                            lyricFont = state.lyricFont,
                            showTranslation = state.showTranslation,
                            wordByWord = state.wordByWord,
                            weekGoalMinutes = state.weekGoalMinutes,
                            wifiQuality = state.wifiQuality,
                            mobileQuality = state.mobileQuality,
                            prefetchNext = state.prefetchNext,
                            waitForCache = state.waitForCache,
                            audioCacheLimitMb = state.audioCacheLimitMb,
                            reduceMotion = state.reduceMotion,
                            searchHistory = state.searchHistory,
                        )
                    }.distinctUntilChanged(),
                    expressiveUiPrefsFlow,
                ) { old, own ->
                    UiPreferences(
                        themeMode = own.themeMode,
                        dynamicColor = own.dynamicColor,
                        coverColorMode = own.coverColorMode,
                        motionMode = own.motionMode,
                        lyricFont = old.lyricFont,
                        showMiniLyrics = own.showMiniLyrics,
                        playerCoverShape = own.playerCoverShape,
                        playlistCoverShapes = own.playlistCoverShapes,
                        lyricsImmersive = own.lyricsImmersive,
                        heartPageHeroPlaylistKeys = own.heartPageHeroPlaylistKeys,
                        heartPageHeroSelectedId = own.heartPageHeroSelectedId,
                        showTranslation = old.showTranslation,
                        wordByWord = old.wordByWord,
                        weekGoalMinutes = old.weekGoalMinutes,
                        wifiQuality = old.wifiQuality,
                        mobileQuality = old.mobileQuality,
                        prefetchNext = old.prefetchNext,
                        waitForCache = old.waitForCache,
                        audioCacheLimitMb = old.audioCacheLimitMb,
                        searchHistory = old.searchHistory,
                    )
                }.stateIn(
                    scope = scope,
                    started = SharingStarted.Eagerly,
                    initialValue = currentPreferences(),
                )

            override fun setThemeMode(mode: ThemeModeUi) {
                updateExpressivePrefs { it.copy(themeMode = mode) }
            }

            override fun setDynamicColor(enabled: Boolean) {
                updateExpressivePrefs { it.copy(dynamicColor = enabled) }
            }

            override fun setCoverColorMode(mode: CoverColorModeUi) {
                updateExpressivePrefs { it.copy(coverColorMode = mode) }
            }

            override fun setMotionMode(mode: MotionModeUi) {
                updateExpressivePrefs { it.copy(motionMode = mode) }
            }

            override fun setPlayerCoverShape(shapeId: String) {
                updateExpressivePrefs { it.copy(playerCoverShape = shapeId) }
            }

            override fun setPlaylistCoverShapes(shapes: Map<String, String>) {
                updateExpressivePrefs { it.copy(playlistCoverShapes = shapes) }
            }

            override fun setLyricsImmersive(enabled: Boolean) {
                updateExpressivePrefs { it.copy(lyricsImmersive = enabled) }
            }

            override fun setHeartPageHeroPlaylistKeys(keys: List<String>) {
                updateExpressivePrefs { it.copy(heartPageHeroPlaylistKeys = keys) }
            }

            override fun setHeartPageHeroSelectedId(heroId: String) {
                updateExpressivePrefs { it.copy(heartPageHeroSelectedId = heroId) }
            }

            override fun setLyricFont(sizeSp: Float) = bridge.setLyricFont(sizeSp)

            override fun setShowMiniLyrics(enabled: Boolean) {
                updateExpressivePrefs { it.copy(showMiniLyrics = enabled) }
            }

            override fun setShowTranslation(enabled: Boolean) = bridge.setShowTranslation(enabled)

            override fun setWordByWord(enabled: Boolean) = bridge.setWordByWord(enabled)

            override fun setWeekGoal(minutes: Int) = bridge.setWeekGoal(minutes)

            override fun setWifiQuality(level: String) = bridge.setWifiQuality(level)

            override fun setMobileQuality(level: String) = bridge.setMobileQuality(level)

            override fun setPrefetchNext(enabled: Boolean) = bridge.setPrefetchNext(enabled)

            override fun setWaitForCache(enabled: Boolean) = bridge.setWaitForCache(enabled)

            override fun setAudioCacheLimit(mb: Int) = bridge.setAudioCacheLimitMb(mb)

            override suspend fun cacheInfo(): CacheUi {
                val info = bridge.cacheInfo()
                return CacheUi(
                    dataBytes = info.dataBytes,
                    imageBytes = info.imageBytes,
                    audioBytes = info.audioBytes,
                    songCount = info.songCount,
                )
            }

            override suspend fun clearCache(scope: CacheScopeUi) {
                val legacyScope =
                    when (scope) {
                        CacheScopeUi.All -> CacheScope.All
                        CacheScopeUi.Data -> CacheScope.Data
                        CacheScopeUi.Images -> CacheScope.Images
                        CacheScopeUi.Audio -> CacheScope.Audio
                    }
                bridge.clearCache(legacyScope)
            }

            override suspend fun fullSelfCheck(): List<SelfCheckRowUi> = bridge.fullSelfCheck().map { it.toUi() }

            override suspend fun selfRepair(): List<SelfCheckRowUi> = bridge.selfRepair().map { it.toUi() }

            override fun appVersion(): String = bridge.appVersion
        }

    private val scriptsPort =
        object : ScriptsPort {
            override val scripts: StateFlow<List<ScriptUi>> =
                snapshotFlow { state.scripts.map { it.toUi() } }
                    .stateIn(
                        scope = scope,
                        started = SharingStarted.Eagerly,
                        initialValue = state.scripts.map { it.toUi() },
                    )

            override val catalogCommit: String = PDONE_CATALOG_COMMIT.take(7)

            override val catalogSources: List<ScriptSourceUi> =
                PdoneScriptSources.map { source ->
                    ScriptSourceUi(
                        id = source.id,
                        name = source.name,
                        url = source.url,
                        sha256 = source.sha256,
                    )
                }

            override fun openFilePicker() {
                bridge.openScriptPicker()
            }

            override fun setEnabled(
                id: String,
                enabled: Boolean,
            ) {
                bridge.setScriptEnabled(id, enabled)
            }

            override fun remove(id: String) {
                bridge.removeScript(id)
            }

            override fun loadSample() {
                bridge.loadSampleScript()
            }

            override suspend fun importFromUrl(
                url: String,
                catalogId: String,
                expectedSha256: String,
            ): ScriptUi? = bridge.importScriptFromUrl(url, catalogId, expectedSha256)?.toUi()
        }

    private fun readExpressivePrefs(): ExpressivePrefs {
        val theme =
            runCatching { ThemeModeUi.valueOf(expressivePrefs.getString(KEY_THEME, ThemeModeUi.System.name) ?: "") }
                .getOrDefault(ThemeModeUi.System)
        val motion =
            runCatching { MotionModeUi.valueOf(expressivePrefs.getString(KEY_MOTION, MotionModeUi.Full.name) ?: "") }
                .getOrDefault(MotionModeUi.Full)
        val dynamic = expressivePrefs.getBoolean(KEY_DYNAMIC_COLOR, false)
        val showMiniLyrics = expressivePrefs.getBoolean(KEY_MINI_LYRICS, false)
        val coverColor =
            runCatching {
                CoverColorModeUi.valueOf(expressivePrefs.getString(KEY_COVER_COLOR, CoverColorModeUi.Off.name) ?: "")
            }.getOrDefault(CoverColorModeUi.Off)
        return ExpressivePrefs(
            themeMode = theme,
            dynamicColor = dynamic,
            coverColorMode = coverColor,
            motionMode = motion,
            showMiniLyrics = showMiniLyrics,
            playerCoverShape = expressivePrefs.getString(KEY_PLAYER_COVER_SHAPE, "auto") ?: "auto",
            playlistCoverShapes = decodePlaylistCoverShapes(expressivePrefs.getString(KEY_PLAYLIST_COVER_SHAPES, "")),
            lyricsImmersive = expressivePrefs.getBoolean(KEY_LYRICS_IMMERSIVE, false),
            heartPageHeroPlaylistKeys =
                expressivePrefs
                    .getString(KEY_HEART_PAGE_HERO_PLAYLISTS, "")
                    .orEmpty()
                    .split("\n")
                    .filter { it.isNotBlank() },
            heartPageHeroSelectedId =
                expressivePrefs.getString(KEY_HEART_PAGE_HERO_SELECTED_ID, "heart")?.ifBlank { "heart" } ?: "heart",
        )
    }

    private fun updateExpressivePrefs(transform: (ExpressivePrefs) -> ExpressivePrefs) {
        val next = transform(expressiveUiPrefsFlow.value)
        expressiveUiPrefsFlow.value = next
        expressivePrefs
            .edit()
            .putString(KEY_THEME, next.themeMode.name)
            .putBoolean(KEY_DYNAMIC_COLOR, next.dynamicColor)
            .putString(KEY_COVER_COLOR, next.coverColorMode.name)
            .putString(KEY_MOTION, next.motionMode.name)
            .putBoolean(KEY_MINI_LYRICS, next.showMiniLyrics)
            .putString(KEY_PLAYER_COVER_SHAPE, next.playerCoverShape)
            .putString(KEY_PLAYLIST_COVER_SHAPES, encodePlaylistCoverShapes(next.playlistCoverShapes))
            .putBoolean(KEY_LYRICS_IMMERSIVE, next.lyricsImmersive)
            .putString(KEY_HEART_PAGE_HERO_PLAYLISTS, next.heartPageHeroPlaylistKeys.joinToString("\n"))
            .putString(KEY_HEART_PAGE_HERO_SELECTED_ID, next.heartPageHeroSelectedId)
            .apply()
    }

    private fun encodePlaylistCoverShapes(shapes: Map<String, String>): String =
        shapes.entries.joinToString("\n") { (key, shapeId) -> "$key=$shapeId" }

    private fun decodePlaylistCoverShapes(raw: String?): Map<String, String> =
        raw
            .orEmpty()
            .split("\n")
            .mapNotNull { line ->
                val separator = line.indexOf('=')
                if (separator <= 0 || separator >= line.lastIndex) {
                    null
                } else {
                    line.substring(0, separator) to line.substring(separator + 1)
                }
            }.toMap()

    private fun currentPreferences(): UiPreferences {
        val own = expressiveUiPrefsFlow.value
        return UiPreferences(
            themeMode = own.themeMode,
            dynamicColor = own.dynamicColor,
            coverColorMode = own.coverColorMode,
            motionMode = own.motionMode,
            lyricFont = state.lyricFont,
            showMiniLyrics = own.showMiniLyrics,
            playerCoverShape = own.playerCoverShape,
            playlistCoverShapes = own.playlistCoverShapes,
            lyricsImmersive = own.lyricsImmersive,
            heartPageHeroPlaylistKeys = own.heartPageHeroPlaylistKeys,
            heartPageHeroSelectedId = own.heartPageHeroSelectedId,
            showTranslation = state.showTranslation,
            wordByWord = state.wordByWord,
            weekGoalMinutes = state.weekGoalMinutes,
            wifiQuality = state.wifiQuality,
            mobileQuality = state.mobileQuality,
            prefetchNext = state.prefetchNext,
            waitForCache = state.waitForCache,
            audioCacheLimitMb = state.audioCacheLimitMb,
            searchHistory = state.searchHistory,
        )
    }
    // endregion

    init {
        scope.launch(Dispatchers.Main.immediate) {
            snapshotFlow {
                SessionSnapshot(
                    current = state.currentSong,
                    playing = state.playing,
                    queue = state.playQueue.toList(),
                    queueIndex = state.queueIndex,
                    playMode = state.playMode,
                    likedIds = state.likedIds,
                    loggedIn = state.loggedIn,
                    nickname = state.nickname,
                    avatarUrl = state.avatarUrl,
                    accounts = state.accounts.toList(),
                    downloadedKeys = state.downloadedSongKeys.toSet(),
                    motionReduced = state.motionReduced,
                    heartMode = state.heartMode,
                )
            }.distinctUntilChanged().collect { snapshot ->
                publishSession(snapshot)
            }
        }
        scope.launch(Dispatchers.Main.immediate) {
            snapshotFlow { state.toast }
                .filterNotNull()
                .collect { text ->
                    if (state.toast == text) state.toast = null
                    bridgeMessages.emit(text)
                }
        }
        scope.launch(Dispatchers.Main.immediate) {
            snapshotFlow { state.positionMs to state.durationMs }
                .distinctUntilChanged()
                .collect { (positionMs, durationMs) ->
                    progressFlow.value = PlaybackProgress(positionMs = positionMs, durationMs = durationMs)
                }
        }
    }

    private fun publishSession(snapshot: SessionSnapshot) {
        val currentSong = snapshot.current
        val currentUi = currentSong?.let { it.toUi() }
        val queueUi = snapshot.queue.map { it.toUi() }
        val accountsUi =
            MusicPlatform.remote.map { platform ->
                val account = snapshot.accounts.firstOrNull { it.platform == platform }
                when {
                    account != null -> {
                        AccountUi(
                            platformId = platform.id,
                            label = platform.label,
                            loggedIn = account.loggedIn,
                            nickname = account.nickname,
                            avatarUrl = account.avatarUrl,
                        )
                    }

                    platform == MusicPlatform.Netease && snapshot.loggedIn -> {
                        AccountUi(
                            platformId = platform.id,
                            label = platform.label,
                            loggedIn = true,
                            nickname = snapshot.nickname,
                            avatarUrl = snapshot.avatarUrl,
                        )
                    }

                    else -> {
                        AccountUi(platformId = platform.id, label = platform.label)
                    }
                }
            }
        sessionFlow.value =
            PlayerUiState(
                current = currentUi,
                isPlaying = snapshot.playing,
                isLiked = currentSong != null && snapshot.likedIds.contains(currentSong.id),
                queue = queueUi,
                queueIndex = clampQueueIndex(queueUi.size, snapshot.queueIndex),
                playMode = snapshot.playMode.toUi(),
                loggedIn = snapshot.loggedIn,
                nickname = snapshot.nickname,
                avatarUrl = snapshot.avatarUrl,
                accounts = accountsUi,
                downloadedKeys = snapshot.downloadedKeys,
                motionReduced = snapshot.motionReduced,
                heartMode = snapshot.heartMode,
            )
    }

    private data class ExpressivePrefs(
        val themeMode: ThemeModeUi,
        val dynamicColor: Boolean,
        val coverColorMode: CoverColorModeUi,
        val motionMode: MotionModeUi,
        val showMiniLyrics: Boolean,
        val playerCoverShape: String,
        val lyricsImmersive: Boolean,
        val playlistCoverShapes: Map<String, String> = emptyMap(),
        val heartPageHeroPlaylistKeys: List<String> = emptyList(),
        val heartPageHeroSelectedId: String = "heart",
    )

    private data class OldPrefsSnapshot(
        val lyricFont: Float,
        val showTranslation: Boolean,
        val wordByWord: Boolean,
        val weekGoalMinutes: Int,
        val wifiQuality: String,
        val mobileQuality: String,
        val prefetchNext: Boolean,
        val waitForCache: Boolean,
        val audioCacheLimitMb: Int,
        val reduceMotion: Boolean,
        val searchHistory: List<String>,
    )

    private data class SessionSnapshot(
        val current: Song?,
        val playing: Boolean,
        val queue: List<Song>,
        val queueIndex: Int,
        val playMode: PlayMode,
        val likedIds: Set<Long>,
        val loggedIn: Boolean,
        val nickname: String?,
        val avatarUrl: String?,
        val accounts: List<com.kyant.backdrop.catalog.appstore.music.PlatformAccount>,
        val downloadedKeys: Set<String>,
        val motionReduced: Boolean,
        val heartMode: Boolean,
    )

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_COVER_COLOR = "cover_color_mode"
        const val KEY_MOTION = "motion_mode"
        const val KEY_MINI_LYRICS = "mini_player_lyrics"
        const val KEY_PLAYER_COVER_SHAPE = "player_cover_shape"
        const val KEY_PLAYLIST_COVER_SHAPES = "playlist_cover_shapes"
        const val KEY_LYRICS_IMMERSIVE = "lyrics_immersive"
        const val KEY_HEART_PAGE_HERO_PLAYLISTS = "heart_page_hero_playlists"
        const val KEY_HEART_PAGE_HERO_SELECTED_ID = "heart_page_hero_selected_id"
    }
}

/** 本地内嵌/同目录歌词：优先解析 LRC 时间轴，其次按纯文本等分，最后保留单行文本。 */
internal fun parseLocalLyricLines(
    raw: String,
    durationMs: Long,
): List<LyricLine> {
    val text = raw.trim()
    if (text.isEmpty()) return emptyList()
    parseLrc(text).takeIf { it.isNotEmpty() }?.let { return it }
    parsePlainLyric(text, durationMs.takeIf { it > 0L } ?: 240_000L)
        .takeIf { it.isNotEmpty() }
        ?.let { return it }
    return listOf(
        LyricLine(
            0L,
            text
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
                .orEmpty(),
        ),
    )
}
