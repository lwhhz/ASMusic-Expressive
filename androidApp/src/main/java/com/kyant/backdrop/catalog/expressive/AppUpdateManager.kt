package com.kyant.backdrop.catalog.expressive

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.asmusic.expressive.ui.port.AppUpdateCheckResultUi
import com.asmusic.expressive.ui.port.AppUpdateInfoUi
import com.asmusic.expressive.ui.port.AppUpdatePort
import com.asmusic.expressive.ui.port.AppUpdateStateUi
import com.kyant.backdrop.catalog.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Checks the repository's latest stable GitHub Release, downloads its APK into the app cache and
 * hands it to the system package installer through [FileProvider].
 */
internal class AppUpdateManager(
    context: Context,
    private val scope: CoroutineScope,
    private val currentVersionName: String = BuildConfig.VERSION_NAME,
    private val repository: String = DEFAULT_REPOSITORY,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    apiBaseUrl: String = DEFAULT_API_BASE,
) : AppUpdatePort {
    private val appContext = context.applicationContext
    private val releaseApiBase = apiBaseUrl.trimEnd('/')
    private val _state = MutableStateFlow(AppUpdateStateUi())
    override val state: StateFlow<AppUpdateStateUi> = _state.asStateFlow()

    private var downloadJob: Job? = null
    private var downloadedFile: File? = null
    private var pendingPermissionFile: File? = null

    override suspend fun checkForUpdate(): AppUpdateCheckResultUi =
        withContext(ioDispatcher) {
            try {
                val latest = fetchLatestRelease()
                if (isNewerVersionName(latest.versionName, currentVersionName)) {
                    _state.update { it.copy(available = latest, error = null) }
                    AppUpdateCheckResultUi.Available(latest)
                } else {
                    val notes =
                        if (!isNewerVersionName(currentVersionName, latest.versionName)) {
                            latest.releaseNotes
                        } else {
                            fetchCurrentVersionReleaseNotes()
                        }
                    _state.update { it.copy(available = null, error = null) }
                    AppUpdateCheckResultUi.UpToDate(
                        versionName = currentVersionName,
                        releaseNotes = notes,
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                AppUpdateCheckResultUi.Failed("检查更新失败：${error.message ?: "请检查网络后重试"}")
            }
        }

    override fun downloadAndInstall(info: AppUpdateInfoUi) {
        if (downloadJob?.isActive == true) return
        _state.update {
            it.copy(
                available = info,
                downloading = true,
                downloadedBytes = 0L,
                totalBytes = info.sizeBytes,
                installRequested = false,
                error = null,
            )
        }
        downloadJob =
            scope.launch {
                try {
                    val file = withContext(ioDispatcher) { downloadApk(info) }
                    downloadedFile = file
                    _state.update {
                        val total = maxOf(it.totalBytes, file.length())
                        it.copy(
                            downloading = false,
                            downloadedBytes = total,
                            totalBytes = total,
                            installRequested = true,
                            error = null,
                        )
                    }
                    requestSystemInstall(file)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    _state.update {
                        it.copy(
                            downloading = false,
                            error = "下载失败：${error.message ?: "请稍后重试"}",
                        )
                    }
                }
            }
    }

    override fun requestInstall() {
        val file = downloadedFile ?: return
        requestSystemInstall(file)
    }

    override fun onHostResume() {
        val file = pendingPermissionFile ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || appContext.packageManager.canRequestPackageInstalls()) {
            pendingPermissionFile = null
            launchInstaller(file)
        }
    }

    private fun requestSystemInstall(file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !appContext.packageManager.canRequestPackageInstalls()) {
            pendingPermissionFile = file
            runCatching {
                val intent =
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${appContext.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(intent)
            }.onFailure { error ->
                pendingPermissionFile = null
                _state.update {
                    it.copy(
                        installRequested = false,
                        error = "无法打开安装权限设置：${error.message ?: "未知错误"}",
                    )
                }
            }
            return
        }
        launchInstaller(file)
    }

    private fun launchInstaller(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
            val intent =
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            appContext.startActivity(intent)
            pendingPermissionFile = null
            _state.update { it.copy(installRequested = true, downloading = false, error = null) }
        }.onFailure { error ->
            pendingPermissionFile = null
            _state.update {
                it.copy(
                    installRequested = false,
                    error = "无法发起安装：${error.message ?: "未知错误"}",
                )
            }
        }
    }

    private fun fetchLatestRelease(): AppUpdateInfoUi {
        val json = fetchReleaseJson("$releaseApiBase/repos/$repository/releases/latest")
        if (json.optBoolean("draft") || json.optBoolean("prerelease")) {
            throw IOException("最新发布不是正式版本")
        }
        val tag = json.optString("tag_name").trim().ifBlank { throw IOException("缺少版本标签") }
        val version = tag.trimStart('v', 'V').substringBefore('-').substringBefore('+')
        parseVersionParts(version).takeIf { it.isNotEmpty() } ?: throw IOException("版本号格式无法识别")
        val asset = selectApkAsset(json.optJSONArray("assets"))
        val digest =
            asset
                .optString("digest")
                .takeIf { it.startsWith("sha256:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.lowercase()
                ?.takeIf { it.length == 64 }
        return AppUpdateInfoUi(
            versionName = version,
            tagName = tag,
            releaseNotes = json.optString("body", ""),
            assetName = asset.getString("name"),
            downloadUrl = asset.getString("browser_download_url"),
            sizeBytes = asset.optLong("size", 0L),
            sha256 = digest,
            releaseUrl = json.optString("html_url", ""),
        )
    }

    /** 当前安装版本比最新正式版还新（或对应 Release 不是 Latest）时，按版本标签取回它自己的更新日志。 */
    private fun fetchCurrentVersionReleaseNotes(): String {
        val candidates = listOf("v$currentVersionName", currentVersionName).distinct()
        for (tag in candidates) {
            val encoded = URLEncoder.encode(tag, Charsets.UTF_8.name()).replace("+", "%20")
            val json =
                runCatching {
                    fetchReleaseJson("$releaseApiBase/repos/$repository/releases/tags/$encoded")
                }.getOrNull() ?: continue
            return json.optString("body", "")
        }
        return ""
    }

    private fun fetchReleaseJson(url: String): JSONObject {
        val connection =
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "Explayer-Android/$currentVersionName")
            }
        val text =
            try {
                val code = connection.responseCode
                if (code != HttpURLConnection.HTTP_OK) throw IOException("服务返回 HTTP $code")
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                connection.disconnect()
            }
        return JSONObject(text)
    }

    private fun selectApkAsset(assets: JSONArray?): JSONObject {
        if (assets == null) throw IOException("该版本没有可下载的安装包")
        var fallback: JSONObject? = null
        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            val name = asset.optString("name")
            if (!name.startsWith("Explayer-", ignoreCase = true) || !name.endsWith(".apk", ignoreCase = true)) continue
            if (name.contains("arm64", ignoreCase = true)) return asset
            if (fallback == null) fallback = asset
        }
        return fallback ?: throw IOException("该版本没有可下载的安装包")
    }

    private fun downloadApk(info: AppUpdateInfoUi): File {
        val directory = File(appContext.cacheDir, UPDATE_DIR).apply { if (!exists()) mkdirs() }
        // 新的下载任务开始前清理历史安装包、未完成的 .part 以及遗留临时文件。
        cleanUpdateDirectory(directory)
        val safeName = info.assetName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val finalFile = File(directory, safeName)
        val partFile = File(directory, "$safeName.part")
        val connection = openDownloadConnection(info.downloadUrl)
        try {
            val contentLength = connection.contentLengthLong
            val totalBytes = if (contentLength > 0L) contentLength else info.sizeBytes
            _state.update { it.copy(totalBytes = totalBytes) }
            var downloaded = 0L
            var lastReport = 0L
            connection.inputStream.use { input ->
                partFile.outputStream().buffered(64 * 1024).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        val now = System.currentTimeMillis()
                        if (now - lastReport >= 80L || (totalBytes > 0L && downloaded >= totalBytes)) {
                            lastReport = now
                            _state.update { it.copy(downloadedBytes = downloaded) }
                        }
                    }
                }
            }
            if (info.sizeBytes > 0L && partFile.length() != info.sizeBytes) {
                partFile.delete()
                throw IOException("安装包大小与发布信息不一致")
            }
            if (!info.sha256.isNullOrBlank()) {
                val actual = sha256(partFile)
                if (!actual.equals(info.sha256, ignoreCase = true)) {
                    partFile.delete()
                    throw IOException("安装包摘要校验失败")
                }
            }
            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            if (totalBytes > 0L) _state.update { it.copy(downloadedBytes = totalBytes, totalBytes = totalBytes) }
            return finalFile
        } catch (error: Throwable) {
            // 失败或取消时移除半成品，避免残留占用缓存空间。
            partFile.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun openDownloadConnection(rawUrl: String): HttpURLConnection {
        var current = URL(rawUrl)
        repeat(MAX_REDIRECTS + 1) {
            val connection =
                (current.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("User-Agent", "Explayer-Android/$currentVersionName")
                }
            val code = connection.responseCode
            when {
                code == HttpURLConnection.HTTP_OK -> {
                    return connection
                }

                code in 300..399 -> {
                    val location = connection.getHeaderField("Location")
                    connection.disconnect()
                    if (location.isNullOrBlank()) throw IOException("下载重定向地址为空")
                    current = URL(current, location)
                }

                else -> {
                    connection.disconnect()
                    throw IOException("下载服务返回 HTTP $code")
                }
            }
        }
        throw IOException("下载重定向次数过多")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(64 * 1024).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val DEFAULT_REPOSITORY = "lwhhz/Explayer"
        const val DEFAULT_API_BASE = "https://api.github.com"
        const val UPDATE_DIR = "updates"
        const val MAX_REDIRECTS = 5
    }
}

/** 清理更新下载目录中的历史安装包、未完成 .part 与临时子目录；目录不存在时直接返回。 */
internal fun cleanUpdateDirectory(directory: File) {
    if (!directory.exists()) return
    directory.listFiles()?.forEach { entry -> entry.deleteRecursively() }
}

internal fun isNewerVersionName(
    latest: String,
    current: String,
): Boolean {
    val latestParts = parseVersionParts(latest)
    val currentParts = parseVersionParts(current)
    if (latestParts.isEmpty() || currentParts.isEmpty()) return false
    val size = maxOf(latestParts.size, currentParts.size)
    for (index in 0 until size) {
        val left = latestParts.getOrElse(index) { 0 }
        val right = currentParts.getOrElse(index) { 0 }
        if (left != right) return left > right
    }
    return false
}

private fun parseVersionParts(version: String): List<Int> =
    version
        .trim()
        .trimStart('v', 'V')
        .substringBefore('-')
        .substringBefore('+')
        .split('.')
        .mapNotNull { it.toIntOrNull() }
        .takeIf { it.isNotEmpty() }
        .orEmpty()
