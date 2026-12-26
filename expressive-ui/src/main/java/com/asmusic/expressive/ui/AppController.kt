package com.asmusic.expressive.ui

import androidx.compose.runtime.Immutable
import com.asmusic.expressive.ui.design.PlaylistCoverShapeOption
import com.asmusic.expressive.ui.port.ArtistUi
import com.asmusic.expressive.ui.port.DownloadQualityUi
import com.asmusic.expressive.ui.port.HEART_PAGE_DEFAULT_HERO_ID
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowRequest
import com.asmusic.expressive.ui.port.ImportFlowResult
import com.asmusic.expressive.ui.port.ImportFlowSpec
import com.asmusic.expressive.ui.port.ImportInputRecognitionUi
import com.asmusic.expressive.ui.port.ImportResultUi
import com.asmusic.expressive.ui.port.ImportSaveRequestUi
import com.asmusic.expressive.ui.port.ImportStageUi
import com.asmusic.expressive.ui.port.ImportStepUi
import com.asmusic.expressive.ui.port.InteractiveImportFlowPort
import com.asmusic.expressive.ui.port.LocalTagEditResultUi
import com.asmusic.expressive.ui.port.PlaybackProgress
import com.asmusic.expressive.ui.port.PlayerUiState
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.port.UiPreferences
import com.asmusic.expressive.ui.port.defaultDownloadQualities
import com.asmusic.expressive.ui.registry.PlaylistCapabilityIds
import com.asmusic.expressive.ui.registry.TrackActionContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab(
    val label: String,
) {
    Home("今天"),
    Discover("发现"),
    Library("音乐库"),
    Profile("我的"),
}

sealed interface AppRoute {
    data object Search : AppRoute

    data class PlaylistDetail(
        val playlist: PlaylistUi,
    ) : AppRoute

    data class AlbumDetail(
        val album: PlaylistUi,
    ) : AppRoute

    data class ArtistDetail(
        val artist: ArtistUi,
    ) : AppRoute

    data class LocalPlaylistDetail(
        val playlist: PlaylistUi,
    ) : AppRoute

    /** 本地音乐目录页；[folderId] 为 `null` 时回到入口根页。 */
    data class LocalFolder(
        val folderId: String? = null,
    ) : AppRoute

    data object LikedDetail : AppRoute

    data object HotPlaylists : AppRoute

    data object NewAlbums : AppRoute

    data object Charts : AppRoute

    data object Settings : AppRoute

    data object About : AppRoute

    data object Accounts : AppRoute

    data object Stats : AppRoute

    data object SelfCheck : AppRoute

    data object Scripts : AppRoute

    /** 通用导入进度页：流程 id 与参数由控制器透传给宿主处理器，页面只渲染进度状态。 */
    data class ImportProgress(
        val flowId: String,
        val arguments: Map<String, String> = emptyMap(),
    ) : AppRoute
}

/** Tracks waiting for the user to pick a download quality, plus the loaded quality tiers. */
@Immutable
data class DownloadDialogState(
    val tracks: List<TrackUi>,
    val options: List<DownloadQualityUi> = emptyList(),
    val loading: Boolean = true,
)

/** 通用二次确认弹窗状态：破坏性或不可撤销操作先确认，确认后执行 [onConfirm]。 */
@Immutable
data class ConfirmDialogState(
    val title: String,
    val message: String,
    val confirmLabel: String,
    val dismissLabel: String = "取消",
    val destructive: Boolean = false,
    val onConfirm: () -> Unit,
)

/** 「新建 / 添加歌单」弹窗状态：打开时记录当前本地歌单，供创建入口贡献者判断可用性。 */
@Immutable
data class PlaylistCreationDialogState(
    val localPlaylists: List<PlaylistUi> = emptyList(),
)

/** 通用单行文本输入弹窗状态：用于新建歌单、重命名等名称输入。 */
@Immutable
data class TextInputDialogState(
    val title: String,
    val label: String,
    val confirmLabel: String,
    val initialValue: String = "",
    val maxLength: Int = 40,
    val onConfirm: (String) -> Unit,
)

/** 歌曲「更多」动作弹层状态：记录触发弹层的歌曲与当前所在本地歌单。 */
@Immutable
data class TrackActionSheetState(
    val context: TrackActionContext,
)

/** 「添加到歌单」选择弹层状态：本地歌单 + 当前账号本人创建、可写入的网易云歌单。 */
@Immutable
data class TrackPlaylistPickerState(
    val track: TrackUi,
    val localPlaylists: List<PlaylistUi>,
    val onlineEditablePlaylists: List<PlaylistUi> = emptyList(),
    val busy: Boolean = false,
)

/** 「歌单封面形状」选择弹层状态：记录正在自定义封面轮廓的歌单。 */
@Immutable
data class PlaylistCoverShapeTarget(
    val stableKey: String,
    val title: String,
)

/** 通用导入页状态：阶段、步骤、数量、输入识别与分类结果全部来自流程规格和更新，页面不判断来源。 */
@Immutable
data class ImportProgressScreenState(
    val flowId: String,
    val arguments: Map<String, String> = emptyMap(),
    val title: String = "正在准备",
    val steps: List<ImportStepUi> = emptyList(),
    val done: Int = 0,
    val total: Int = 0,
    val detail: String = "",
    val phase: ImportFlowPhaseUi = ImportFlowPhaseUi.Running,
    val message: String = "",
    val actionLabel: String? = null,
    val playlistId: String? = null,
    val actionFlowId: String? = null,
    val actionArguments: Map<String, String> = emptyMap(),
    /** 可交互流程的界面规格；为空时沿用纯进度页。 */
    val spec: ImportFlowSpec? = null,
    val stage: ImportStageUi = ImportStageUi.Progress,
    val inputText: String = "",
    val inputNotice: String = "",
    val inputError: String? = null,
    val inspectingInput: Boolean = false,
    val recognition: ImportInputRecognitionUi? = null,
    val result: ImportResultUi? = null,
    val playlistTitle: String = "",
    val titleError: String? = null,
    val saving: Boolean = false,
    val saveError: String? = null,
    /** 结果页确认保存成功后为 true；此时主按钮只负责返回。 */
    val saved: Boolean = false,
)

@Immutable
data class AppUiState(
    val tab: AppTab = AppTab.Home,
    val backStack: List<AppRoute> = emptyList(),
    val player: PlayerUiState = PlayerUiState(),
    val progress: PlaybackProgress = PlaybackProgress(),
    val preferences: UiPreferences = UiPreferences(),
    val playerExpanded: Boolean = false,
    val queueExpanded: Boolean = false,
    val refreshToken: Int = 0,
    val message: String? = null,
    val downloadDialog: DownloadDialogState? = null,
    val confirmDialog: ConfirmDialogState? = null,
    val playlistCreation: PlaylistCreationDialogState? = null,
    val textInputDialog: TextInputDialogState? = null,
    val trackActionSheet: TrackActionSheetState? = null,
    val trackPlaylistPicker: TrackPlaylistPickerState? = null,
    val playlistCoverShapeTarget: PlaylistCoverShapeTarget? = null,
    val importProgress: ImportProgressScreenState? = null,
)

/**
 * Holds cross-screen navigation, the global player state and one-shot feedback. Page data itself is
 * fetched inside each screen from [MusicPorts] so a slow network call never blocks navigation.
 */
class AppController(
    val ports: com.asmusic.expressive.ui.port.MusicPorts,
    private val scope: CoroutineScope,
    private val inputInspectionDebounceMs: Long = 250L,
) {
    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private var messageJob: Job? = null
    private var downloadDialogJob: Job? = null
    private var importJob: Job? = null
    private var inputInspectionJob: Job? = null
    private var importSaveJob: Job? = null

    init {
        scope.launch {
            ports.player.session.collect { session -> _state.update { it.copy(player = session) } }
        }
        scope.launch {
            ports.player.progress.collect { progress -> _state.update { it.copy(progress = progress) } }
        }
        scope.launch {
            ports.settings.preferences.collect { preferences ->
                _state.update { it.copy(preferences = preferences) }
            }
        }
        scope.launch {
            ports.localLibraryChanges.collect {
                refresh()
                showMessage("检测到本地歌曲文件变化，已刷新")
            }
        }
    }

    private val current: AppUiState get() = _state.value

    // region Navigation
    // 页面切换同时清空瞬时提示：上一屏的提示不再出现在新页面；若切换本身产生新提示（如删除后返回），
    // 随后的 showMessage 会写入新文案，由界面层重新展示。
    fun selectTab(tab: AppTab) {
        // Switching the page behind an open player must not dismiss the player; it closes only
        // through the explicit collapse control, system back, or the top swipe-down gesture.
        _state.update {
            it.copy(tab = tab, backStack = emptyList(), message = null)
        }
    }

    fun push(route: AppRoute) {
        _state.update { it.copy(backStack = it.backStack + route, message = null) }
    }

    fun replaceTop(route: AppRoute) {
        _state.update { current ->
            current.copy(backStack = current.backStack.dropLast(1) + route, message = null)
        }
    }

    /** 沿目录面包屑返回：根面包屑回到本地入口，其余优先退回已打开过的目录，否则替换为对应目录页。 */
    fun backToLocalFolder(folderId: String?) {
        _state.update { current ->
            val stack = current.backStack
            val existing =
                stack.indexOfLast {
                    it is AppRoute.LocalFolder && it.folderId == folderId
                }
            when {
                existing >= 0 -> {
                    current.copy(backStack = stack.take(existing + 1), message = null)
                }

                stack.lastOrNull() is AppRoute.LocalFolder -> {
                    current.copy(backStack = stack.dropLast(1) + AppRoute.LocalFolder(folderId), message = null)
                }

                else -> {
                    current.copy(backStack = stack + AppRoute.LocalFolder(folderId), message = null)
                }
            }
        }
    }

    fun back() {
        val top = current.backStack.lastOrNull()
        if (top is AppRoute.ImportProgress && !current.queueExpanded && !current.playerExpanded) {
            cancelImportJobs()
            _state.update { state ->
                state.copy(backStack = state.backStack.dropLast(1), importProgress = null, message = null)
            }
            return
        }
        _state.update { current ->
            when {
                current.queueExpanded -> current.copy(queueExpanded = false)
                current.playerExpanded -> current.copy(playerExpanded = false)
                current.backStack.isNotEmpty() -> current.copy(backStack = current.backStack.dropLast(1), message = null)
                else -> current
            }
        }
    }

    fun openPlayer() {
        if (current.player.current != null) {
            _state.update { it.copy(playerExpanded = true, queueExpanded = false) }
        }
    }

    fun closePlayer() {
        _state.update { it.copy(playerExpanded = false, queueExpanded = false) }
    }

    fun setQueueExpanded(expanded: Boolean) {
        _state.update { it.copy(queueExpanded = expanded) }
    }

    fun setPlayerCoverShape(shapeId: String) {
        ports.settings.setPlayerCoverShape(shapeId)
    }

    /** 打开某张歌单的封面形状选择弹层。 */
    fun openPlaylistCoverShape(target: PlaylistCoverShapeTarget) {
        if (target.stableKey.isBlank()) return
        _state.update { it.copy(playlistCoverShapeTarget = target) }
    }

    fun dismissPlaylistCoverShape() {
        _state.update { it.copy(playlistCoverShapeTarget = null) }
    }

    /** 保存某张歌单的封面形状；选择「跟随歌单」时移除该歌单的自定义映射。 */
    fun setPlaylistCoverShape(
        stableKey: String,
        option: PlaylistCoverShapeOption,
    ) {
        val key = stableKey.trim()
        if (key.isEmpty()) return
        val current = current.preferences.playlistCoverShapes
        val next =
            if (option == PlaylistCoverShapeOption.Auto) {
                current - key
            } else {
                current + (key to option.id)
            }
        if (next == current) return
        ports.settings.setPlaylistCoverShapes(next)
    }

    fun setLyricsImmersive(enabled: Boolean) {
        ports.settings.setLyricsImmersive(enabled)
    }

    /** 心动页 hero 条新增一个歌单模块（按 [PlaylistUi.stableKey] 去重，保持添加顺序）。 */
    fun addHeartPageHeroPlaylist(stableKey: String) {
        val key = stableKey.trim()
        if (key.isEmpty()) return
        val keys = current.preferences.heartPageHeroPlaylistKeys
        if (key in keys) return
        ports.settings.setHeartPageHeroPlaylistKeys(keys + key)
    }

    /** 移除心动页 hero 条中的一个自定义歌单模块。 */
    fun removeHeartPageHeroPlaylist(stableKey: String) {
        val keys = current.preferences.heartPageHeroPlaylistKeys
        if (stableKey !in keys) return
        ports.settings.setHeartPageHeroPlaylistKeys(keys - stableKey)
    }

    /** 记住心动页 hero 条当前选中的 hero，关闭页面、转屏或重启后恢复。 */
    fun selectHeartPageHero(heroId: String) {
        val id = heroId.trim().ifEmpty { HEART_PAGE_DEFAULT_HERO_ID }
        if (current.preferences.heartPageHeroSelectedId == id) return
        ports.settings.setHeartPageHeroSelectedId(id)
    }

    /** 将自定义歌单模块在 hero 条内移动 [delta] 位（-1 上移，+1 下移）；心动模式 hero 始终固定在第 1 位。 */
    fun moveHeartPageHeroPlaylist(
        stableKey: String,
        delta: Int,
    ) {
        val keys = current.preferences.heartPageHeroPlaylistKeys.toMutableList()
        val index = keys.indexOf(stableKey)
        if (index < 0) return
        val target = index + delta
        if (target !in keys.indices || target == index) return
        val moved = keys.removeAt(index)
        keys.add(target, moved)
        ports.settings.setHeartPageHeroPlaylistKeys(keys)
    }
    // endregion

    // region Playback
    fun play(
        tracks: List<TrackUi>,
        startKey: String,
    ) {
        if (tracks.isEmpty()) return
        ports.player.play(tracks, startKey)
    }

    fun playAll(tracks: List<TrackUi>) {
        val first = tracks.firstOrNull() ?: return
        ports.player.play(tracks, first.key)
        showMessage("开始播放《${first.title}》")
    }

    fun shuffleAll(tracks: List<TrackUi>) {
        if (tracks.isEmpty()) return
        val shuffled = tracks.shuffled()
        ports.player.play(shuffled, shuffled.first().key)
        showMessage("已随机播放 ${shuffled.size} 首")
    }

    fun playFrom(
        tracks: List<TrackUi>,
        track: TrackUi,
    ) {
        ports.player.play(tracks, track.key)
    }

    fun togglePlay() {
        if (current.player.current != null) ports.player.toggle()
    }

    fun next() {
        if (current.player.current != null) ports.player.next()
    }

    fun previous() {
        if (current.player.current != null) ports.player.previous()
    }

    fun seekToFraction(fraction: Float) {
        val duration = current.progress.durationMs.takeIf { it > 0L } ?: current.player.current?.durationMs ?: return
        ports.player.seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
    }

    fun playQueueIndex(index: Int) {
        if (index in current.player.queue.indices) ports.player.playQueueIndex(index)
    }

    fun moveQueueItem(
        from: Int,
        to: Int,
    ) {
        if (from in current.player.queue.indices && to in current.player.queue.indices && from != to) {
            ports.player.moveQueueItem(from, to)
        }
    }

    fun cyclePlayMode() {
        val next = current.player.playMode.next()
        ports.player.setPlayMode(next)
        showMessage(next.label)
    }

    fun toggleLike() {
        val track = current.player.current ?: return
        val like = !current.player.isLiked
        scope.launch {
            val result = runCatching { ports.player.setLiked(track, like) }
            result
                .onSuccess { ok ->
                    if (ok) {
                        showMessage(if (like) "已加入我喜欢的音乐" else "已取消喜欢")
                    } else {
                        showMessage("喜欢操作未完成，请稍后重试")
                    }
                }.onFailure { showMessage("喜欢操作失败：${it.message ?: "未知错误"}") }
        }
    }

    fun setPlaybackQuality(level: String?) {
        ports.player.setPlaybackQuality(level)
        showMessage(if (level == null) "音质已切换为自动" else "音质：$level")
    }
    // endregion

    // region Download

    /**
     * Opens the download-quality sheet for the downloadable subset of [tracks]. Songs already on
     * this device or already downloaded are left out with a clear message instead of a dead dialog.
     */
    fun requestDownload(tracks: List<TrackUi>) {
        if (tracks.isEmpty()) return
        val downloadedKeys = current.player.downloadedKeys
        val candidates = tracks.filterNot { it.isLocal || it.downloaded || it.key in downloadedKeys }
        if (candidates.isEmpty()) {
            showMessage(if (tracks.all { it.isLocal }) "所选歌曲已在本机" else "所选歌曲已下载，可在音乐库的下载页管理")
            return
        }
        downloadDialogJob?.cancel()
        _state.update { it.copy(downloadDialog = DownloadDialogState(candidates, loading = true)) }
        downloadDialogJob =
            scope.launch {
                val options =
                    runCatching { ports.library.downloadQualities(candidates) }
                        .getOrNull()
                        .orEmpty()
                        .ifEmpty { defaultDownloadQualities(candidates.firstOrNull()?.durationMs ?: 0L) }
                _state.update { state ->
                    val pending = state.downloadDialog ?: return@update state
                    if (pending.tracks.map { it.key } != candidates.map { it.key }) return@update state
                    state.copy(downloadDialog = pending.copy(options = options, loading = false))
                }
            }
    }

    fun confirmDownload(
        level: String,
        label: String,
    ) {
        val pending = current.downloadDialog ?: return
        if (pending.loading) return
        downloadDialogJob?.cancel()
        ports.library.download(pending.tracks, level)
        _state.update { it.copy(downloadDialog = null) }
        showMessage(
            if (pending.tracks.size == 1) {
                "已按${label}音质加入下载队列：《${pending.tracks.first().title}》"
            } else {
                "已按${label}音质把 ${pending.tracks.size} 首歌曲加入下载队列"
            },
        )
    }

    fun dismissDownloadDialog() {
        downloadDialogJob?.cancel()
        _state.update { it.copy(downloadDialog = null) }
    }

    fun deleteDownload(track: TrackUi) {
        scope.launch {
            val removed = runCatching { ports.library.deleteDownload(track) }.getOrDefault(false)
            if (removed) {
                refresh()
                showMessage("已删除《${track.title}》的下载")
            } else {
                showMessage("删除失败，请稍后重试")
            }
        }
    }
    // endregion

    // region Library

    /** 请求系统媒体权限；授权成功刷新音乐库，失败给出可恢复的提示。 */
    fun requestLocalPermission() {
        scope.launch {
            val granted = runCatching { ports.library.requestLocalPermission() }.getOrDefault(false)
            if (granted) {
                refresh()
            } else {
                showMessage("没有获得本地音乐权限，可稍后在系统设置中开启")
            }
        }
    }
    // endregion

    // region Confirm dialog

    fun confirmAction(dialog: ConfirmDialogState) {
        _state.update { it.copy(confirmDialog = dialog) }
    }

    fun dismissConfirmDialog() {
        _state.update { it.copy(confirmDialog = null) }
    }

    fun confirmConfirmDialog() {
        val dialog = current.confirmDialog ?: return
        _state.update { it.copy(confirmDialog = null) }
        dialog.onConfirm()
    }
    // endregion

    // region 通用导入流程

    /** 可交互流程的额外端口能力；宿主仅实现 [ImportFlowPort] 时为 null。 */
    private fun interactiveImportPort(): InteractiveImportFlowPort? = ports.imports as? InteractiveImportFlowPort

    private fun cancelImportJobs() {
        importJob?.cancel()
        inputInspectionJob?.cancel()
        importSaveJob?.cancel()
        importJob = null
        inputInspectionJob = null
        importSaveJob = null
    }

    /**
     * 启动已注册的导入 / 重扫流程：带输入规格的流程先进入输入阶段，用户提交后
     * 再进入进度阶段；其余流程保持直接运行。界面阶段完全由规格与端口结果驱动。
     */
    fun startImportFlow(
        flowId: String,
        arguments: Map<String, String> = emptyMap(),
    ) {
        val active = current.importProgress
        if (
            active?.flowId == flowId &&
            active.arguments == arguments &&
            active.phase == ImportFlowPhaseUi.Running &&
            (importJob?.isActive == true || active.stage == ImportStageUi.Input)
        ) {
            return
        }
        cancelImportJobs()
        val request = ImportFlowRequest(flowId = flowId, arguments = arguments)
        val spec = runCatching { interactiveImportPort()?.flowSpecFor(request) }.getOrNull()
        val inputSpec = spec?.input
        val suppliedInput = inputSpec?.let { arguments[it.inputArgumentKey].orEmpty() }.orEmpty()
        val waitingForInput = inputSpec != null && suppliedInput.isBlank()
        _state.update { state ->
            val top = state.backStack.lastOrNull()
            val stack =
                if (top is AppRoute.ImportProgress) {
                    state.backStack.dropLast(1) + AppRoute.ImportProgress(flowId, arguments)
                } else {
                    state.backStack + AppRoute.ImportProgress(flowId, arguments)
                }
            state.copy(
                backStack = stack,
                importProgress =
                    ImportProgressScreenState(
                        flowId = flowId,
                        arguments = arguments,
                        title = spec?.title ?: "正在准备",
                        spec = spec,
                        stage = if (waitingForInput) ImportStageUi.Input else ImportStageUi.Progress,
                        inputText = suppliedInput,
                    ),
                message = null,
            )
        }
        if (!waitingForInput) {
            launchImportRun(request)
        }
    }

    /** 输入阶段实时识别：输入变化即更新文本，短暂防抖后向端口查询平台名与歌单标题。 */
    fun onImportInputChanged(text: String) {
        val pending = current.importProgress ?: return
        if (pending.stage != ImportStageUi.Input) return
        inputInspectionJob?.cancel()
        inputInspectionJob = null
        val port = interactiveImportPort()
        val flowId = pending.flowId
        _state.update { state ->
            val latest = state.importProgress ?: return@update state
            if (latest.flowId != flowId || latest.stage != ImportStageUi.Input) return@update state
            state.copy(
                importProgress =
                    latest.copy(
                        inputText = text,
                        inputError = null,
                        inputNotice = "",
                        recognition = null,
                        inspectingInput = text.isNotBlank() && port != null,
                    ),
            )
        }
        val clean = text.trim()
        if (clean.isEmpty() || port == null) return
        val request = ImportFlowRequest(flowId = flowId, arguments = pending.arguments)
        inputInspectionJob =
            scope.launch {
                if (inputInspectionDebounceMs > 0) delay(inputInspectionDebounceMs)
                val recognition =
                    try {
                        port.inspectInput(request, clean)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        ImportInputRecognitionUi()
                    }
                _state.update { state ->
                    val latest = state.importProgress ?: return@update state
                    if (
                        latest.flowId != flowId ||
                        latest.stage != ImportStageUi.Input ||
                        latest.inputText.trim() != clean
                    ) {
                        return@update state
                    }
                    state.copy(importProgress = latest.copy(recognition = recognition, inspectingInput = false))
                }
            }
    }

    /** 提交输入阶段的链接文本：空白时把错误留在输入框下方，非空时带参数进入解析与匹配进度。 */
    fun submitImportInput() {
        val pending = current.importProgress ?: return
        if (pending.stage != ImportStageUi.Input || pending.phase != ImportFlowPhaseUi.Running) return
        val inputSpec = pending.spec?.input ?: return
        val clean = pending.inputText.trim()
        if (clean.isEmpty()) {
            _state.update { state ->
                val latest = state.importProgress ?: return@update state
                if (latest.flowId != pending.flowId || latest.stage != ImportStageUi.Input) return@update state
                state.copy(importProgress = latest.copy(inputError = inputSpec.emptyInputMessage))
            }
            return
        }
        inputInspectionJob?.cancel()
        inputInspectionJob = null
        val arguments = pending.arguments + (inputSpec.inputArgumentKey to clean)
        val request = ImportFlowRequest(flowId = pending.flowId, arguments = arguments)
        _state.update { state ->
            val latest = state.importProgress ?: return@update state
            if (latest.flowId != pending.flowId || latest.stage != ImportStageUi.Input) return@update state
            val stack =
                state.backStack.mapIndexed { index, route ->
                    if (index == state.backStack.lastIndex && route is AppRoute.ImportProgress) {
                        route.copy(arguments = arguments)
                    } else {
                        route
                    }
                }
            state.copy(
                backStack = stack,
                importProgress =
                    latest.copy(
                        arguments = arguments,
                        stage = ImportStageUi.Progress,
                        phase = ImportFlowPhaseUi.Running,
                        inputError = null,
                        inputNotice = "",
                        inspectingInput = false,
                        result = null,
                        playlistTitle = "",
                        titleError = null,
                        saving = false,
                        saveError = null,
                        saved = false,
                        message = "",
                        actionLabel = null,
                        steps = emptyList(),
                        done = 0,
                        total = 0,
                        detail = "",
                    ),
            )
        }
        launchImportRun(request)
    }

    /** 进度阶段可取消：带输入规格的流程回到输入阶段并保留文本，其余流程保留原有可重试取消态。 */
    fun cancelImportFlow() {
        val active = current.importProgress ?: return
        if (active.phase != ImportFlowPhaseUi.Running) return
        if (active.stage == ImportStageUi.Input) return
        importJob?.cancel()
        importJob = null
        if (active.spec?.input != null && active.stage == ImportStageUi.Progress) {
            _state.update { state ->
                val pending = state.importProgress ?: return@update state
                if (pending.flowId != active.flowId || pending.phase != ImportFlowPhaseUi.Running) return@update state
                if (pending.stage != ImportStageUi.Progress) return@update state
                state.copy(
                    importProgress =
                        pending.copy(
                            stage = ImportStageUi.Input,
                            inputNotice = "已取消匹配，可修改链接后重新解析",
                            inputError = null,
                            inspectingInput = false,
                            result = null,
                            playlistTitle = "",
                            titleError = null,
                            saving = false,
                            saveError = null,
                            saved = false,
                            message = "",
                            actionLabel = null,
                            done = 0,
                            total = 0,
                            steps = emptyList(),
                            detail = "",
                        ),
                )
            }
            return
        }
        _state.update { state ->
            val pending = state.importProgress ?: return@update state
            if (pending.flowId != active.flowId || pending.phase != ImportFlowPhaseUi.Running) return@update state
            state.copy(
                importProgress =
                    pending.copy(
                        phase = ImportFlowPhaseUi.Cancelled,
                        message = "已取消扫描，可重新开始",
                        actionLabel = "重新开始",
                    ),
            )
        }
    }

    /** 修改结果页预填的歌单标题；保存成功后不可再改。 */
    fun onImportTitleChanged(text: String) {
        _state.update { state ->
            val pending = state.importProgress ?: return@update state
            if (pending.stage != ImportStageUi.Result || pending.saved) return@update state
            state.copy(importProgress = pending.copy(playlistTitle = text, titleError = null, saveError = null))
        }
    }

    /** 从结果页返回输入阶段修改链接，保留已输入文本并重新识别。 */
    fun editImportInput() {
        val pending = current.importProgress ?: return
        if (pending.stage != ImportStageUi.Result || pending.saved) return
        importSaveJob?.cancel()
        importSaveJob = null
        _state.update { state ->
            val latest = state.importProgress ?: return@update state
            if (latest.flowId != pending.flowId || latest.stage != ImportStageUi.Result) return@update state
            state.copy(
                importProgress =
                    latest.copy(
                        stage = ImportStageUi.Input,
                        phase = ImportFlowPhaseUi.Running,
                        result = null,
                        playlistTitle = "",
                        titleError = null,
                        saving = false,
                        saveError = null,
                        saved = false,
                        message = "",
                        actionLabel = null,
                        playlistId = null,
                        actionFlowId = null,
                        actionArguments = emptyMap(),
                        inputError = null,
                        inputNotice = "",
                        inspectingInput = false,
                    ),
            )
        }
        val text = current.importProgress?.inputText.orEmpty()
        if (text.isNotBlank()) onImportInputChanged(text)
    }

    /** 保存结果页确认后的匹配结果：0 匹配或空标题不提交；成功后刷新音乐库并停留在完成态。 */
    fun saveImportResult() {
        val pending = current.importProgress ?: return
        val result = pending.result ?: return
        if (pending.stage != ImportStageUi.Result || pending.saved || pending.saving) return
        val resultSpec = pending.spec?.result
        if (result.matched.isEmpty()) {
            _state.update { state ->
                val latest = state.importProgress ?: return@update state
                if (latest.flowId != pending.flowId || latest.stage != ImportStageUi.Result) return@update state
                state.copy(
                    importProgress =
                        latest.copy(
                            saveError =
                                resultSpec?.emptyMatchedMessage ?: "没有匹配到可播放的歌曲，无法创建空歌单",
                        ),
                )
            }
            return
        }
        val title = pending.playlistTitle.trim()
        if (title.isEmpty()) {
            _state.update { state ->
                val latest = state.importProgress ?: return@update state
                if (latest.flowId != pending.flowId || latest.stage != ImportStageUi.Result) return@update state
                state.copy(
                    importProgress =
                        latest.copy(titleError = resultSpec?.noTitleMessage ?: "歌单名称不能为空"),
                )
            }
            return
        }
        val port = interactiveImportPort()
        if (port == null) {
            _state.update { state ->
                val latest = state.importProgress ?: return@update state
                if (latest.flowId != pending.flowId || latest.stage != ImportStageUi.Result) return@update state
                state.copy(importProgress = latest.copy(saveError = "当前版本不支持保存导入结果"))
            }
            return
        }
        val request =
            ImportSaveRequestUi(
                flowId = pending.flowId,
                arguments = pending.arguments,
                resultToken = result.token,
                playlistTitle = title,
            )
        _state.update { state ->
            val latest = state.importProgress ?: return@update state
            if (latest.flowId != pending.flowId || latest.stage != ImportStageUi.Result) return@update state
            state.copy(
                importProgress =
                    latest.copy(
                        playlistTitle = title,
                        titleError = null,
                        saveError = null,
                        saving = true,
                    ),
            )
        }
        importSaveJob =
            scope.launch {
                val outcome =
                    try {
                        port.saveImportResult(request)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Throwable) {
                        ImportFlowResult(
                            phase = ImportFlowPhaseUi.Failed,
                            message = error.message?.takeIf { it.isNotBlank() } ?: "创建歌单失败，请稍后重试",
                        )
                    }
                val succeeded = outcome.phase == ImportFlowPhaseUi.Completed
                _state.update { state ->
                    val latest = state.importProgress ?: return@update state
                    if (latest.flowId != pending.flowId || latest.stage != ImportStageUi.Result) return@update state
                    if (succeeded) {
                        state.copy(
                            importProgress =
                                latest.copy(
                                    saving = false,
                                    saved = true,
                                    saveError = null,
                                    titleError = null,
                                    phase = ImportFlowPhaseUi.Completed,
                                    message = outcome.message.ifBlank { "已创建歌单《$title》" },
                                    actionLabel =
                                        outcome.actionLabel
                                            ?: resultSpec?.doneLabel
                                            ?: "完成",
                                    playlistId = outcome.playlistId,
                                    actionFlowId = outcome.actionFlowId,
                                    actionArguments = outcome.actionArguments,
                                ),
                        )
                    } else {
                        state.copy(
                            importProgress =
                                latest.copy(
                                    saving = false,
                                    saveError = outcome.message.ifBlank { "创建歌单失败，请稍后重试" },
                                ),
                        )
                    }
                }
                if (succeeded) refresh()
            }
    }

    /** 导入结果页的主按钮：完成则返回；其余终态按来源给出的动作或当前流程重新开始。 */
    fun performImportAction() {
        val pending = current.importProgress ?: return
        if (pending.stage == ImportStageUi.Result && !pending.saved) return
        if (pending.phase == ImportFlowPhaseUi.Running) return
        if (pending.phase == ImportFlowPhaseUi.Completed) {
            dismissImportFlow()
            return
        }
        if (pending.actionLabel == null) return
        val nextFlow = pending.actionFlowId ?: pending.flowId
        val nextArguments =
            if (pending.actionFlowId != null && pending.actionArguments.isNotEmpty()) {
                pending.actionArguments
            } else {
                pending.arguments
            }
        startImportFlow(nextFlow, nextArguments)
    }

    /** 离开导入页并清理全部流程任务与状态。 */
    fun dismissImportFlow() {
        cancelImportJobs()
        _state.update { state ->
            val top = state.backStack.lastOrNull()
            val stack = if (top is AppRoute.ImportProgress) state.backStack.dropLast(1) else state.backStack
            state.copy(backStack = stack, importProgress = null, message = null)
        }
    }

    /** 进入进度阶段后统一运行宿主流程，并把更新 / 结果映射到通用页面状态。 */
    private fun launchImportRun(request: ImportFlowRequest) {
        val flowId = request.flowId
        importJob =
            scope.launch {
                val result =
                    try {
                        ports.imports.runImportFlow(request) { update ->
                            _state.update { state ->
                                val pending = state.importProgress ?: return@update state
                                if (
                                    pending.flowId != flowId ||
                                    pending.phase != ImportFlowPhaseUi.Running ||
                                    pending.stage != ImportStageUi.Progress
                                ) {
                                    return@update state
                                }
                                state.copy(
                                    importProgress =
                                        pending.copy(
                                            title = update.title.ifBlank { pending.title },
                                            steps = update.steps,
                                            done = update.done,
                                            total = update.total,
                                            detail = update.detail,
                                        ),
                                )
                            }
                        }
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Throwable) {
                        ImportFlowResult(
                            phase = ImportFlowPhaseUi.Failed,
                            message = error.message?.takeIf { it.isNotBlank() } ?: "导入失败，请稍后重试",
                            actionLabel = "重试",
                        )
                    }
                _state.update { state ->
                    val pending = state.importProgress ?: return@update state
                    if (
                        pending.flowId != flowId ||
                        pending.phase != ImportFlowPhaseUi.Running ||
                        pending.stage != ImportStageUi.Progress
                    ) {
                        return@update state
                    }
                    val inputError = result.inputError
                    when {
                        !inputError.isNullOrBlank() -> {
                            state.copy(
                                importProgress =
                                    pending.copy(
                                        stage = ImportStageUi.Input,
                                        phase = ImportFlowPhaseUi.Running,
                                        inputError = inputError,
                                        inputNotice = "",
                                        inspectingInput = false,
                                        result = null,
                                        playlistTitle = "",
                                        titleError = null,
                                        saving = false,
                                        saveError = null,
                                        saved = false,
                                        message = "",
                                        actionLabel = null,
                                        steps = emptyList(),
                                        done = 0,
                                        total = 0,
                                        detail = "",
                                    ),
                            )
                        }

                        result.result != null -> {
                            state.copy(
                                importProgress =
                                    pending.copy(
                                        stage = ImportStageUi.Result,
                                        phase = result.phase,
                                        message = result.message,
                                        actionLabel = result.actionLabel,
                                        playlistId = result.playlistId,
                                        actionFlowId = result.actionFlowId,
                                        actionArguments = result.actionArguments,
                                        result = result.result,
                                        playlistTitle = result.result.suggestedTitle.trim(),
                                        titleError = null,
                                        saveError = null,
                                        saving = false,
                                        saved = false,
                                    ),
                            )
                        }

                        else -> {
                            state.copy(
                                importProgress =
                                    pending.copy(
                                        stage = ImportStageUi.Progress,
                                        phase = result.phase,
                                        message = result.message,
                                        actionLabel = result.actionLabel,
                                        playlistId = result.playlistId,
                                        actionFlowId = result.actionFlowId,
                                        actionArguments = result.actionArguments,
                                    ),
                            )
                        }
                    }
                }
                if (result.phase == ImportFlowPhaseUi.Completed && result.result == null) refresh()
            }
    }
    // endregion

    // region 本地歌单管理

    fun openPlaylistCreation(localPlaylists: List<PlaylistUi>) {
        _state.update { it.copy(playlistCreation = PlaylistCreationDialogState(localPlaylists)) }
    }

    fun dismissPlaylistCreation() {
        _state.update { it.copy(playlistCreation = null) }
    }

    fun requestTextInput(dialog: TextInputDialogState) {
        _state.update { it.copy(textInputDialog = dialog) }
    }

    fun dismissTextInput() {
        _state.update { it.copy(textInputDialog = null) }
    }

    /** 提交文本输入弹窗；空白名称不提交，弹窗保持打开并提示。 */
    fun submitTextInput(text: String) {
        val dialog = current.textInputDialog ?: return
        val clean = text.trim()
        if (clean.isEmpty()) {
            showMessage("名称不能为空")
            return
        }
        _state.update { it.copy(textInputDialog = null) }
        dialog.onConfirm(clean)
    }

    fun createLocalPlaylist(name: String) {
        scope.launch {
            val created = runCatching { ports.library.createLocalPlaylist(name) }.getOrNull()
            if (created != null) {
                refresh()
                showMessage("已创建歌单《${created.title}》")
            } else {
                showMessage("创建歌单失败，请稍后重试")
            }
        }
    }

    /** 「我的歌单」区域新建到网易云账号：创建成功后真实同步云端。 */
    fun createOnlinePlaylist(name: String) {
        scope.launch {
            val created = runCatching { ports.library.createOnlinePlaylist(name) }.getOrNull()
            if (created != null) {
                refresh()
                showMessage("已创建网易云歌单《${created.title}》")
            } else {
                showMessage("创建网易云歌单失败，请先登录网易云账号或稍后重试")
            }
        }
    }

    fun renameLocalPlaylist(
        playlistId: String,
        name: String,
    ) {
        scope.launch {
            val ok = runCatching { ports.library.renameLocalPlaylist(playlistId, name) }.getOrDefault(false)
            if (ok) {
                refresh()
                showMessage("已重命名为《$name》")
            } else {
                showMessage("重命名失败，请稍后重试")
            }
        }
    }

    /** 删除本地歌单；若当前正停留在该歌单详情页则同步返回上一页。 */
    fun deleteLocalPlaylist(
        playlistId: String,
        title: String,
    ) {
        scope.launch {
            val ok = runCatching { ports.library.deleteLocalPlaylist(playlistId) }.getOrDefault(false)
            if (!ok) {
                showMessage("删除歌单失败，请稍后重试")
                return@launch
            }
            _state.update { current ->
                val top = current.backStack.lastOrNull()
                val remaining =
                    if (top is AppRoute.LocalPlaylistDetail && top.playlist.sourceId == playlistId) {
                        current.backStack.dropLast(1)
                    } else {
                        current.backStack
                    }
                current.copy(backStack = remaining)
            }
            refresh()
            showMessage("已删除歌单《$title》")
        }
    }
    // endregion

    // region 歌曲动作与本地歌单加歌

    fun openTrackActions(context: TrackActionContext) {
        _state.update { it.copy(trackActionSheet = TrackActionSheetState(context)) }
    }

    fun dismissTrackActions() {
        _state.update { it.copy(trackActionSheet = null) }
    }

    /** 打开「添加到歌单」：本地歌单必读；网易云歌曲额外读取「我喜欢的音乐」与本人创建、可写入的在线歌单。 */
    fun openAddToPlaylist(track: TrackUi) {
        scope.launch {
            val netease = track.isNeteaseTrack()
            val localsJob = async { runCatching { ports.library.localPlaylists() }.getOrNull() }
            val likedJob =
                if (netease) {
                    async { runCatching { ports.library.likedPlaylist() }.getOrNull() }
                } else {
                    null
                }
            val onlineJob =
                if (netease) {
                    async {
                        runCatching { ports.library.personalPlaylists() }
                            .getOrNull()
                            ?.filter {
                                it.kind == PlaylistKindUi.Playlist &&
                                    PlaylistCapabilityIds.EDIT_TRACKS in it.capabilities
                            }
                    }
                } else {
                    null
                }
            val locals = localsJob.await()
            val online = onlineJob?.await()
            val liked = likedJob?.await()
            if (locals == null && online == null && liked == null) {
                showMessage("读取歌单失败，请稍后重试")
                return@launch
            }
            val editableOnline =
                (listOfNotNull(liked) + online.orEmpty())
                    .filter {
                        (it.kind == PlaylistKindUi.Playlist || it.kind == PlaylistKindUi.Liked) &&
                            PlaylistCapabilityIds.EDIT_TRACKS in it.capabilities &&
                            it.id > 0L
                    }.distinctBy { it.id }
            _state.update {
                it.copy(
                    trackActionSheet = null,
                    trackPlaylistPicker =
                        TrackPlaylistPickerState(
                            track = track,
                            localPlaylists = locals.orEmpty(),
                            onlineEditablePlaylists = editableOnline,
                        ),
                )
            }
        }
    }

    private fun TrackUi.isNeteaseTrack(): Boolean = !isLocal && (platformId.isBlank() || platformId == "wy")

    /** 本地歌曲外部标签编辑；动作只在 [TrackUi.canEditLocalTags] 为真时出现，控制器不按平台猜能力。 */
    fun editLocalTags(track: TrackUi) {
        if (!track.canEditLocalTags) return
        val prefix = track.platformId + ":"
        val audioUri = track.key.removePrefix(prefix).takeIf { track.key.startsWith(prefix) && it.isNotBlank() }
        if (audioUri == null) {
            showMessage("无法识别本地歌曲文件，暂时不能编辑标签")
            return
        }
        scope.launch {
            when (val result = ports.localTagEditor.editTag(audioUri)) {
                LocalTagEditResultUi.Saved -> {
                    refresh()
                    showMessage("标签已保存，本地歌曲信息已刷新")
                }

                LocalTagEditResultUi.Cancelled -> {
                    Unit
                }

                LocalTagEditResultUi.NotInstalled -> {
                    showMessage("未安装 Lyrico，请先安装 Lyrico 标签编辑器后重试（replica0110.github.io/Lyrico）")
                }

                is LocalTagEditResultUi.Failed -> {
                    showMessage(result.message)
                }
            }
        }
    }

    fun dismissTrackPlaylistPicker() {
        _state.update { it.copy(trackPlaylistPicker = null) }
    }

    fun addTrackToLocalPlaylist(
        playlistId: String,
        playlistTitle: String,
        track: TrackUi,
    ) {
        scope.launch {
            _state.update { current ->
                val picker = current.trackPlaylistPicker
                if (picker == null) current else current.copy(trackPlaylistPicker = picker.copy(busy = true))
            }
            val ok = runCatching { ports.library.addTracksToLocalPlaylist(playlistId, listOf(track)) }.getOrDefault(false)
            if (!ok) {
                _state.update { current ->
                    val picker = current.trackPlaylistPicker
                    if (picker == null) current else current.copy(trackPlaylistPicker = picker.copy(busy = false))
                }
                showMessage("添加到歌单失败，请稍后重试")
                return@launch
            }
            _state.update { it.copy(trackPlaylistPicker = null) }
            refresh()
            showMessage("已添加到歌单《$playlistTitle》")
        }
    }

    /** 把一首网易云歌曲加入本人创建的在线歌单，并真实同步网易云。 */
    fun addTrackToOnlinePlaylist(
        playlistId: Long,
        playlistTitle: String,
        track: TrackUi,
    ) {
        if (playlistId <= 0L) return
        scope.launch {
            _state.update { current ->
                val picker = current.trackPlaylistPicker
                if (picker == null) current else current.copy(trackPlaylistPicker = picker.copy(busy = true))
            }
            val ok =
                runCatching { ports.library.addTrackToOnlinePlaylist(playlistId, track) }
                    .getOrDefault(false)
            if (!ok) {
                _state.update { current ->
                    val picker = current.trackPlaylistPicker
                    if (picker == null) current else current.copy(trackPlaylistPicker = picker.copy(busy = false))
                }
                showMessage("添加到网易云歌单失败，请检查登录状态或稍后重试")
                return@launch
            }
            _state.update { it.copy(trackPlaylistPicker = null) }
            refresh()
            showMessage("已添加到网易云歌单《$playlistTitle》")
        }
    }

    /** 选择弹层里的「新建本地歌单并添加」：收起选择弹层并打开名称输入，创建后把当前歌曲加入新歌单。 */
    fun requestCreatePlaylistForTrack(track: TrackUi) {
        _state.update { it.copy(trackPlaylistPicker = null) }
        requestTextInput(
            TextInputDialogState(
                title = "新建歌单",
                label = "歌单名称",
                confirmLabel = "创建并添加",
                onConfirm = { name -> createLocalPlaylistWithTrack(name, track) },
            ),
        )
    }

    /** 选择弹层里的「新建网易云歌单并添加」：创建在线歌单后把当前网易云歌曲加进去。 */
    fun requestCreateOnlinePlaylistForTrack(track: TrackUi) {
        if (!track.isNeteaseTrack()) return
        _state.update { it.copy(trackPlaylistPicker = null) }
        requestTextInput(
            TextInputDialogState(
                title = "新建网易云歌单",
                label = "歌单名称",
                confirmLabel = "创建并添加",
                onConfirm = { name -> createOnlinePlaylistWithTrack(name, track) },
            ),
        )
    }

    fun createOnlinePlaylistWithTrack(
        name: String,
        track: TrackUi,
    ) {
        scope.launch {
            val created = runCatching { ports.library.createOnlinePlaylist(name) }.getOrNull()
            if (created == null) {
                showMessage("创建网易云歌单失败，请先登录网易云账号或稍后重试")
                return@launch
            }
            val ok =
                runCatching { ports.library.addTrackToOnlinePlaylist(created.id, track) }
                    .getOrDefault(false)
            refresh()
            showMessage(
                if (ok) {
                    "已创建网易云歌单《${created.title}》并添加歌曲"
                } else {
                    "已创建网易云歌单《${created.title}》，但添加歌曲失败"
                },
            )
        }
    }

    fun createLocalPlaylistWithTrack(
        name: String,
        track: TrackUi,
    ) {
        scope.launch {
            val created = runCatching { ports.library.createLocalPlaylist(name) }.getOrNull()
            if (created == null) {
                showMessage("创建歌单失败，请稍后重试")
                return@launch
            }
            val added =
                runCatching { ports.library.addTracksToLocalPlaylist(created.sourceId, listOf(track)) }
                    .getOrDefault(false)
            refresh()
            showMessage(
                if (added) {
                    "已创建并添加到歌单《${created.title}》"
                } else {
                    "已创建歌单《${created.title}》，但添加歌曲失败"
                },
            )
        }
    }

    /** 从当前本地歌单移除歌曲：只移出歌单，不删除下载与本地文件。 */
    fun removeTrackFromLocalPlaylist(
        playlistId: String,
        track: TrackUi,
    ) {
        scope.launch {
            val ok =
                runCatching { ports.library.removeTracksFromLocalPlaylist(playlistId, setOf(track.key)) }
                    .getOrDefault(false)
            if (ok) {
                refresh()
                showMessage("已从歌单移除《${track.title}》")
            } else {
                showMessage("移出歌单失败，请稍后重试")
            }
        }
    }

    /** 从本人创建的网易云歌单移除歌曲并同步云端；只移出歌单，不删除本地下载。 */
    fun removeTrackFromOnlinePlaylist(
        playlistId: Long,
        track: TrackUi,
    ) {
        if (playlistId <= 0L) return
        scope.launch {
            val ok =
                runCatching { ports.library.removeTrackFromOnlinePlaylist(playlistId, track) }
                    .getOrDefault(false)
            if (ok) {
                refresh()
                showMessage("已从网易云歌单移除《${track.title}》")
            } else {
                showMessage("移出网易云歌单失败，请稍后重试")
            }
        }
    }

    /** 本人创建的网易云歌单：上 / 下移动一首歌，并真实同步云端顺序。 */
    fun moveOnlinePlaylistTrack(
        playlistId: Long,
        orderedTrackKeys: List<String>,
        trackKey: String,
        offset: Int,
    ) {
        if (playlistId <= 0L) return
        val index = orderedTrackKeys.indexOf(trackKey)
        val targetIndex = index + offset
        if (index < 0 || targetIndex !in orderedTrackKeys.indices) return
        val reordered = orderedTrackKeys.toMutableList().apply { add(targetIndex, removeAt(index)) }
        reorderOnlinePlaylistTracks(playlistId, reordered)
    }

    /** 本人创建的在线歌单：按长按拖动后的新顺序提交并同步云端；[refreshOnSuccess] 为 false 时由详情页保留本页乐观顺序。 */
    fun reorderOnlinePlaylistTracks(
        playlistId: Long,
        orderedTrackKeys: List<String>,
        refreshOnSuccess: Boolean = true,
        onResult: (Boolean) -> Unit = {},
    ) {
        if (playlistId <= 0L || orderedTrackKeys.isEmpty()) return
        scope.launch {
            val ok =
                runCatching { ports.library.reorderOnlinePlaylistTracks(playlistId, orderedTrackKeys) }
                    .getOrDefault(false)
            if (ok) {
                if (refreshOnSuccess) refresh()
                showMessage("已调整歌曲顺序")
            } else {
                showMessage("调整歌曲顺序失败，请稍后重试")
            }
            onResult(ok)
        }
    }

    /** 收藏 / 取消收藏网易云歌单，真实同步网易云并刷新音乐库歌单。 */
    fun setPlaylistSubscribed(
        playlistId: Long,
        title: String,
        subscribe: Boolean,
    ) {
        if (playlistId <= 0L) return
        scope.launch {
            val ok =
                runCatching { ports.catalog.setPlaylistSubscribed(playlistId, subscribe) }
                    .getOrDefault(false)
            if (ok) {
                refresh()
                showMessage(if (subscribe) "已收藏歌单《$title》" else "已取消收藏歌单《$title》")
            } else {
                showMessage(if (subscribe) "收藏歌单失败，请稍后重试" else "取消收藏失败，请稍后重试")
            }
        }
    }
    // endregion

    // region 本地歌单排序

    /** 在本地歌单内上 / 下移动歌曲（[offset] 为 -1 / +1）：按当前顺序重排、写盘成功后刷新。 */
    fun moveLocalPlaylistTrack(
        playlistId: String,
        orderedTrackKeys: List<String>,
        trackKey: String,
        offset: Int,
    ) {
        val index = orderedTrackKeys.indexOf(trackKey)
        val targetIndex = index + offset
        if (index < 0 || targetIndex !in orderedTrackKeys.indices) return
        val reordered = orderedTrackKeys.toMutableList().apply { add(targetIndex, removeAt(index)) }
        scope.launch {
            val ok = runCatching { ports.library.reorderLocalPlaylistTracks(playlistId, reordered) }.getOrDefault(false)
            if (ok) {
                refresh()
                showMessage("已调整歌曲顺序")
            } else {
                showMessage("调整歌曲顺序失败，请稍后重试")
            }
        }
    }

    /** 把本地歌单在"我的歌单"的本地部分上 / 下移动一位（[offset] 为 -1 / +1）。 */
    fun moveLocalPlaylist(
        playlistId: String,
        offset: Int,
    ) {
        scope.launch {
            val playlists = runCatching { ports.library.localPlaylists() }.getOrNull()
            if (playlists == null) {
                showMessage("调整歌单顺序失败，请稍后重试")
                return@launch
            }
            val ids = playlists.map { it.sourceId }
            val index = ids.indexOf(playlistId)
            val targetIndex = index + offset
            if (index < 0 || targetIndex !in ids.indices) return@launch
            val reordered = ids.toMutableList().apply { add(targetIndex, removeAt(index)) }
            val ok = runCatching { ports.library.reorderLocalPlaylists(reordered) }.getOrDefault(false)
            if (ok) {
                refresh()
                showMessage("已调整歌单顺序")
            } else {
                showMessage("调整歌单顺序失败，请稍后重试")
            }
        }
    }
    // endregion

    fun refresh() {
        ports.library.invalidateLocalCache()
        _state.update { it.copy(refreshToken = it.refreshToken + 1) }
    }

    fun showMessage(text: String) {
        messageJob?.cancel()
        _state.update { it.copy(message = text) }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}
