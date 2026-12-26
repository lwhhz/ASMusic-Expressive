package com.kyant.backdrop.catalog.expressive

import android.content.ContextWrapper
import com.asmusic.expressive.ui.port.AppUpdateCheckResultUi
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class AppUpdateManagerTest {
    @Test
    fun newerVersionNameComparesSemanticParts() {
        assertTrue(isNewerVersionName("1.4.2", "1.4.1"))
        assertTrue(isNewerVersionName("v1.5.0", "1.4.9"))
        assertTrue(isNewerVersionName("2.0", "1.9.9"))
        assertFalse(isNewerVersionName("1.4.1", "1.4.1"))
        assertFalse(isNewerVersionName("1.4.0", "1.4.1"))
        assertFalse(isNewerVersionName("1.4.1-preview", "1.4.1"))
        assertFalse(isNewerVersionName("preview", "1.4.1"))
    }

    @Test
    fun cleanUpdateDirectoryRemovesPreviousApkPartAndTempEntriesButKeepsDirectory() {
        val directory = Files.createTempDirectory("explayer-updates-test").toFile()
        try {
            File(directory, "Explayer-1.4.2-arm64.apk").writeText("old apk")
            File(directory, "Explayer-1.4.3-arm64.apk.part").writeText("partial download")
            File(directory, "old.tmp").writeText("junk")
            val nested = File(directory, "stale").apply { mkdirs() }
            File(nested, "leftover").writeText("junk")

            cleanUpdateDirectory(directory)

            assertTrue(directory.exists())
            assertEquals(0, directory.listFiles()?.size ?: -1)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun cleanUpdateDirectoryIsNoOpWhenDirectoryDoesNotExist() {
        val directory = File(Files.createTempDirectory("explayer-updates-missing").toFile(), "not-created")
        try {
            assertFalse(directory.exists())
            cleanUpdateDirectory(directory)
            assertFalse(directory.exists())
        } finally {
            directory.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun checkForUpdateAvailableReturnsNewVersionReleaseNotes() {
        val requests = ConcurrentHashMap<String, AtomicInteger>()
        withReleaseServer(
            requests = requests,
            responses =
                mapOf(
                    "/repos/owner/repo/releases/latest" to
                        releaseJson(
                            tag = "v1.4.6",
                            body = "1.4.6 更新日志：合并 PR #1 并新增更新日志弹窗",
                            withApk = true,
                        ),
                ),
        ) { baseUrl ->
            val result = checkUpdate(baseUrl, currentVersionName = "1.4.5")

            assertTrue(result is AppUpdateCheckResultUi.Available)
            val info = (result as AppUpdateCheckResultUi.Available).info
            assertEquals("1.4.6", info.versionName)
            assertEquals("1.4.6 更新日志：合并 PR #1 并新增更新日志弹窗", info.releaseNotes)
            assertEquals(1, requests["/repos/owner/repo/releases/latest"]?.get())
        }
    }

    @Test
    fun checkForUpdateUpToDateUsesLatestReleaseNotesWhenCurrentIsLatest() {
        val requests = ConcurrentHashMap<String, AtomicInteger>()
        withReleaseServer(
            requests = requests,
            responses =
                mapOf(
                    "/repos/owner/repo/releases/latest" to
                        releaseJson(
                            tag = "v1.4.5",
                            body = "1.4.5 当前版本更新日志",
                            withApk = true,
                        ),
                ),
        ) { baseUrl ->
            val result = checkUpdate(baseUrl, currentVersionName = "1.4.5")

            assertTrue(result is AppUpdateCheckResultUi.UpToDate)
            val upToDate = result as AppUpdateCheckResultUi.UpToDate
            assertEquals("1.4.5", upToDate.versionName)
            assertEquals("1.4.5 当前版本更新日志", upToDate.releaseNotes)
            assertEquals(1, requests.size)
        }
    }

    @Test
    fun checkForUpdateUpToDateFetchesCurrentVersionTagNotesWhenCurrentIsNewerThanLatestStable() {
        val requests = ConcurrentHashMap<String, AtomicInteger>()
        withReleaseServer(
            requests = requests,
            responses =
                mapOf(
                    "/repos/owner/repo/releases/latest" to
                        releaseJson(
                            tag = "v1.4.4",
                            body = "1.4.4 旧版本更新日志",
                            withApk = true,
                        ),
                    "/repos/owner/repo/releases/tags/v1.4.5" to
                        releaseJson(
                            tag = "v1.4.5",
                            body = "1.4.5 当前版本更新日志",
                            withApk = false,
                        ),
                ),
        ) { baseUrl ->
            val result = checkUpdate(baseUrl, currentVersionName = "1.4.5")

            assertTrue(result is AppUpdateCheckResultUi.UpToDate)
            val upToDate = result as AppUpdateCheckResultUi.UpToDate
            assertEquals("1.4.5", upToDate.versionName)
            assertEquals("1.4.5 当前版本更新日志", upToDate.releaseNotes)
            assertEquals(1, requests["/repos/owner/repo/releases/tags/v1.4.5"]?.get())
        }
    }

    private fun checkUpdate(
        baseUrl: String,
        currentVersionName: String,
    ): AppUpdateCheckResultUi {
        val manager =
            AppUpdateManager(
                context = ContextWrapper(null),
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                currentVersionName = currentVersionName,
                repository = "owner/repo",
                ioDispatcher = Dispatchers.Unconfined,
                apiBaseUrl = baseUrl,
            )
        return runBlocking { manager.checkForUpdate() }
    }

    private fun releaseJson(
        tag: String,
        body: String,
        withApk: Boolean,
    ): String {
        val assetName = "Explayer-${tag.removePrefix("v")}-arm64.apk"
        val digest = "a".repeat(64)
        val assets =
            if (withApk) {
                """
                [
                  {
                    "name": "$assetName",
                    "browser_download_url": "https://example.com/app.apk",
                    "size": 1234,
                    "digest": "sha256:$digest"
                  }
                ]
                """.trimIndent()
            } else {
                "[]"
            }
        val releaseUrl = "https://github.com/lwhhz/Explayer/releases/tag/$tag"
        return """
            {
              "tag_name": "$tag",
              "body": "$body",
              "html_url": "$releaseUrl",
              "draft": false,
              "prerelease": false,
              "assets": $assets
            }
            """.trimIndent()
    }

    private fun withReleaseServer(
        requests: ConcurrentHashMap<String, AtomicInteger>,
        responses: Map<String, String>,
        block: (baseUrl: String) -> Unit,
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            requests.computeIfAbsent(path) { AtomicInteger() }.incrementAndGet()
            val response = responses[path]
            val bytes = (response ?: "{}").toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            val status = if (response == null) 404 else 200
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            block("http://127.0.0.1:${server.address.port}")
        } finally {
            server.stop(0)
        }
    }
}
