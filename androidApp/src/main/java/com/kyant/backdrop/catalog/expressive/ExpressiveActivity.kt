package com.kyant.backdrop.catalog.expressive

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.asmusic.expressive.ui.ExpressiveApp
import com.asmusic.expressive.ui.design.ExpressiveSafeDrawingInsets
import com.kyant.backdrop.catalog.AppHost
import com.kyant.backdrop.catalog.MusicRuntime
import com.kyant.backdrop.catalog.PlaybackService
import com.kyant.backdrop.catalog.appstore.music.MusicServices
import com.kyant.backdrop.catalog.installPlatformBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class ExpressiveActivity :
    ComponentActivity(),
    AppHost,
    ExternalTagEditHost {
    private lateinit var picker: ActivityResultLauncher<String>
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var systemMotionReduced by mutableStateOf(false)
    private var appEntryEpoch by mutableIntStateOf(0)
    private var safeDrawingInsets by mutableStateOf<ExpressiveSafeDrawingInsets?>(null)
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private var mediaPermissionResult: ((Boolean) -> Unit)? = null
    private var musicAdapter: LegacyMusicAdapter? = null
    private val mediaPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val callback = mediaPermissionResult
            mediaPermissionResult = null
            callback?.invoke(granted)
        }

    private var folderPickCallback: ((FolderPickResult) -> Unit)? = null

    private var safWriteCallback: ((Boolean) -> Unit)? = null
    private var safWriteDocumentUri: String? = null
    private val safWritePicker =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            val callback = safWriteCallback
            val documentUri = safWriteDocumentUri
            safWriteCallback = null
            safWriteDocumentUri = null
            if (uri == null || documentUri == null) {
                callback?.invoke(false)
                return@registerForActivityResult
            }
            val store = SafFolderPermissionStore(contentResolver)
            val granted = store.takePersistableAccess(uri) && store.isDocumentWritable(documentUri)
            callback?.invoke(granted)
        }

    override fun requestSafWriteAccess(
        documentUri: String,
        onResult: (Boolean) -> Unit,
    ) {
        if (safWriteCallback != null) {
            onResult(false)
            return
        }
        val treeUri =
            com.asmusic.expressive.ui.folder.SafTreeUris
                .treeUriOfDocument(documentUri)
                ?.let(Uri::parse)
        if (treeUri == null) {
            onResult(false)
            return
        }
        safWriteCallback = onResult
        safWriteDocumentUri = documentUri
        runCatching { safWritePicker.launch(treeUri) }.onFailure {
            safWriteCallback = null
            safWriteDocumentUri = null
            onResult(false)
        }
    }

    private var writeAccessCallback: ((Boolean) -> Unit)? = null
    private var pendingLyricoCallback: ((LyricoEditOutcome) -> Unit)? = null
    private var pendingLyricoUri: String? = null
    private val writeAccessLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            val callback = writeAccessCallback
            writeAccessCallback = null
            callback?.invoke(result.resultCode == Activity.RESULT_OK)
        }
    private val lyricoEditLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = pendingLyricoCallback
            val originalUri = pendingLyricoUri
            pendingLyricoCallback = null
            pendingLyricoUri = null
            val outcome =
                if (result.resultCode == Activity.RESULT_OK) {
                    LyricoEditOutcome.Saved(result.data?.data?.toString() ?: originalUri)
                } else {
                    LyricoEditOutcome.Cancelled
                }
            callback?.invoke(outcome)
        }
    private val folderPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            val callback = folderPickCallback
            folderPickCallback = null
            val result =
                when {
                    uri == null -> {
                        FolderPickResult.Cancelled
                    }

                    SafFolderPermissionStore(contentResolver).takePersistableAccess(uri) -> {
                        FolderPickResult.Picked(uri.toString())
                    }

                    else -> {
                        FolderPickResult.PermissionDenied
                    }
                }
            callback?.invoke(result)
        }

    /** 调起系统目录选择器，并把只读持久授权结果交回调用方。 */
    private fun pickFolderTree(onResult: (FolderPickResult) -> Unit) {
        if (folderPickCallback != null) {
            onResult(FolderPickResult.Failed("正在选择其他文件夹，请稍候"))
            return
        }
        folderPickCallback = onResult
        runCatching { folderPicker.launch((null as Uri?)) }.onFailure {
            folderPickCallback = null
            onResult(FolderPickResult.Failed("无法打开系统文件夹选择器"))
        }
    }

    override fun requestRecoverableWrite(
        intentSender: IntentSender,
        onResult: (Boolean) -> Unit,
    ) {
        launchWriteAccess(intentSender, onResult)
    }

    override fun requestMediaStoreWrite(
        uri: Uri,
        onResult: (Boolean) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            onResult(false)
            return
        }
        val pendingIntent =
            runCatching { MediaStore.createWriteRequest(contentResolver, listOf(uri)) }.getOrNull()
        if (pendingIntent == null) {
            onResult(false)
            return
        }
        launchWriteAccess(pendingIntent.intentSender, onResult)
    }

    override fun requestLegacyWritePermission(onResult: (Boolean) -> Unit) {
        requestMediaPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) { granted -> onResult(granted) }
    }

    private fun launchWriteAccess(
        intentSender: IntentSender,
        onResult: (Boolean) -> Unit,
    ) {
        if (writeAccessCallback != null) {
            onResult(false)
            return
        }
        writeAccessCallback = onResult
        runCatching {
            writeAccessLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
        }.onFailure {
            writeAccessCallback = null
            onResult(false)
        }
    }

    override fun launchLyricoEditor(
        uri: Uri,
        onResult: (LyricoEditOutcome) -> Unit,
    ) {
        if (pendingLyricoCallback != null) {
            onResult(LyricoEditOutcome.Failed("外部标签编辑器正在打开，请稍候"))
            return
        }
        pendingLyricoCallback = onResult
        pendingLyricoUri = uri.toString()
        runCatching {
            lyricoEditLauncher.launch(LyricoContract.buildEditIntent(uri))
        }.onFailure { error ->
            pendingLyricoCallback = null
            pendingLyricoUri = null
            onResult(
                if (error is ActivityNotFoundException) {
                    LyricoEditOutcome.NotInstalled
                } else {
                    LyricoEditOutcome.Failed("无法打开 Lyrico：${error.message ?: "未知错误"}")
                },
            )
        }
    }

    override fun requestMediaPermission(
        permission: String,
        onResult: (Boolean) -> Unit,
    ) {
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            onResult(true)
        } else if (mediaPermissionResult == null) {
            mediaPermissionResult = onResult
            mediaPermission.launch(permission)
        } else {
            onResult(false)
        }
    }

    override fun launchScriptPicker() {
        if (::picker.isInitialized) runCatching { picker.launch("*/*") }
    }

    override fun sendAppToBack() {
        moveTaskToBack(true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppHost.register(this)
        installPlatformBridge(this)
        picker =
            registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                if (uri == null) return@registerForActivityResult
                val name = queryDisplayName(uri) ?: "imported.js"
                val content =
                    runCatching {
                        contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                val message =
                    if (content.isNullOrBlank()) {
                        "文件读取失败"
                    } else {
                        val info = MusicServices.bridge.importScript(name, content)
                        when {
                            info == null -> "脚本格式无法识别"
                            info.enabled -> "已导入 ${info.name}"
                            else -> "已导入 ${info.name}，请在脚本列表中手动启用"
                        }
                    }
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            }

        MusicRuntime.ensure(applicationContext)
        Thread { runCatching { MusicRuntime.playerOrNull()?.warmCache() } }.start()
        startService(Intent(this, PlaybackService::class.java))
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val adapter =
            LegacyMusicAdapter(
                bridge = MusicServices.bridge,
                context = applicationContext,
                scope = uiScope,
                folderPicker = ::pickFolderTree,
                externalTagEditHost = this,
            ).also { musicAdapter = it }
        systemMotionReduced = readSystemReduceMotion()
        setContent {
            ExpressiveApp(
                ports = adapter.ports,
                systemMotionReduced = systemMotionReduced,
                safeDrawingInsets = safeDrawingInsets,
                appEntryEpoch = appEntryEpoch,
                onDarkThemeChange = { dark ->
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                },
            )
        }
        installSafeDrawingInsetsObserver()
    }

    /**
     * Compose's cached safe-drawing insets can stop updating after a config-change rotation
     * (observed on ColorOS / Android 17: the landscape display-cutout inset stays applied after
     * rotating back to portrait, squeezing the UI). Read the content view's live insets instead
     * and forward them to [ExpressiveApp] so every rotation keeps the correct safe padding.
     */
    private fun installSafeDrawingInsetsObserver() {
        val content = findViewById<View>(android.R.id.content) ?: return
        ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val safe =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or
                        WindowInsetsCompat.Type.displayCutout() or
                        WindowInsetsCompat.Type.ime(),
                )
            val next = ExpressiveSafeDrawingInsets(safe.left, safe.top, safe.right, safe.bottom)
            if (safeDrawingInsets != next) {
                safeDrawingInsets = next
                Snapshot.sendApplyNotifications()
            }
            insets
        }
        content.requestApplyInsets()
    }

    override fun onStart() {
        super.onStart()
        // Cold launch and every return from background bump the entry epoch so the top-level
        // header actions reroll their MaterialShape silhouettes with the official morph.
        appEntryEpoch += 1
    }

    override fun onResume() {
        super.onResume()
        systemMotionReduced = readSystemReduceMotion()
        musicAdapter?.onHostResume()
    }

    override fun onDestroy() {
        musicAdapter = null
        AppHost.unregister(this)
        uiScope.cancel()
        super.onDestroy()
    }

    private fun readSystemReduceMotion(): Boolean =
        runCatching {
            android.provider.Settings.Global.getFloat(
                contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)

    private fun queryDisplayName(uri: android.net.Uri): String? =
        runCatching {
            contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
}
