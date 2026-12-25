package com.asmusic.expressive.ui.components

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.asmusic.expressive.ui.design.LocalArtwork
import com.asmusic.expressive.ui.design.MotionPolicy
import com.asmusic.expressive.ui.port.LyricLineUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import android.graphics.Color as AndroidColor

private const val AMLL_COVER_MAX_EDGE = 1024
private const val AMLL_COVER_JPEG_QUALITY = 92

private object AmllHost {
    const val HOST = "appassets.androidplatform.net"
    const val ORIGIN = "https://$HOST"
    const val INDEX_URL = "$ORIGIN/assets/amll/index.html"
    const val COVER_PATH = "/user/cover/"
    const val COVER_URL_PREFIX = "$ORIGIN$COVER_PATH"
    const val SEEK_PATH = "/user/seek/"
    const val SEEK_PREFIX = "$ORIGIN$SEEK_PATH"

    fun isAllowedPage(url: String?): Boolean = url != null && url.startsWith(INDEX_URL)

    fun parseSeekUrl(url: String?): Long? {
        if (url == null || !url.startsWith(SEEK_PREFIX)) return null
        return url.removePrefix(SEEK_PREFIX).substringBefore('?').toLongOrNull()
    }

    fun parseSeekMessage(data: String?): Long? {
        if (data == null || !data.startsWith("seek:")) return null
        return data.removePrefix("seek:").toLongOrNull()
    }
}

/**
 * Immersive lyric surface rendered by the existing offline AMLL bundle (`assets/amll`).
 *
 * The WebView only loads the local bundle over the `appassets.androidplatform.net` origin;
 * cover art is fetched through [LocalArtwork] and served from the app cache over the same
 * origin. The player stays the single source of truth: time and play state are pushed in
 * on every change and the page never advances on its own. Only one instance is mounted,
 * and it is destroyed as soon as the immersive mode leaves the composition.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AmllImmersiveLyrics(
    trackKey: String,
    coverUrl: String?,
    lines: List<LyricLineUi>,
    positionMs: Long,
    playing: Boolean,
    fontSizeSp: Float,
    maskProfanity: Boolean,
    resumeDelaySec: Float,
    reduceMotion: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val artwork = LocalArtwork.current
    val activity = remember(context) { context.findActivity() }
    val seekCallback = rememberUpdatedState(onSeek)
    val latestPosition = rememberUpdatedState(positionMs)
    val latestPlaying = rememberUpdatedState(playing)
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val coverDir = remember(context) { File(context.cacheDir, "expressive_amll_cover").apply { mkdirs() } }

    var pageReady by remember { mutableStateOf(false) }
    var cover by remember(trackKey, coverUrl) { mutableStateOf<String?>(null) }
    val webView = remember { mutableStateOf<WebView?>(null) }
    // Reduced motion turns the Pixi fluid background into a static blurred cover.
    val staticBg = !MotionPolicy.useAmllFluidBackground(reduceMotion)

    LaunchedEffect(trackKey, coverUrl) {
        cover =
            if (coverUrl.isNullOrBlank()) {
                null
            } else {
                withContext(Dispatchers.IO) {
                    val image = runCatching { artwork.image(coverUrl, AMLL_COVER_MAX_EDGE) }.getOrNull()
                    val bitmap = image?.let { runCatching { it.asAndroidBitmap() }.getOrNull() }
                    if (bitmap == null) {
                        null
                    } else {
                        val name =
                            "cover_" +
                                Integer.toHexString(coverUrl.hashCode()) +
                                "_${bitmap.width}x${bitmap.height}.jpg"
                        val file = File(coverDir, name)
                        if (!file.isFile || file.length() == 0L) {
                            runCatching {
                                FileOutputStream(file).use { out ->
                                    bitmap.compress(Bitmap.CompressFormat.JPEG, AMLL_COVER_JPEG_QUALITY, out)
                                }
                            }
                        }
                        if (file.isFile && file.length() > 0L) {
                            "${AmllHost.COVER_URL_PREFIX}$name"
                        } else {
                            null
                        }
                    }
                }
            }
    }

    DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (controller != null) {
            val previousLightStatusBars = controller.isAppearanceLightStatusBars
            val previousLightNavigationBars = controller.isAppearanceLightNavigationBars
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            // Immersive lyrics sit on a black surface; keep any transient system bar icons light.
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            onDispose {
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.isAppearanceLightStatusBars = previousLightStatusBars
                controller.isAppearanceLightNavigationBars = previousLightNavigationBars
            }
        } else {
            onDispose {}
        }
    }

    Box(modifier) {
        AndroidView(
            factory = { ctx ->
                val appContext = ctx.applicationContext
                val assetLoader =
                    WebViewAssetLoader
                        .Builder()
                        .setDomain(AmllHost.HOST)
                        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(appContext))
                        .addPathHandler(AmllHost.COVER_PATH, ExpressiveCoverPathHandler(coverDir))
                        .build()
                WebView(ctx)
                    .apply {
                        setBackgroundColor(AndroidColor.BLACK)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        @Suppress("DEPRECATION")
                        settings.allowFileAccessFromFileURLs = false
                        @Suppress("DEPRECATION")
                        settings.allowUniversalAccessFromFileURLs = false
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.setSupportZoom(false)
                        isVerticalScrollBarEnabled = false
                        isHorizontalScrollBarEnabled = false
                        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                            WebViewCompat.addWebMessageListener(
                                this,
                                "AmllHost",
                                setOf(AmllHost.ORIGIN),
                                object : WebViewCompat.WebMessageListener {
                                    override fun onPostMessage(
                                        view: WebView,
                                        message: WebMessageCompat,
                                        sourceOrigin: Uri,
                                        isMainFrame: Boolean,
                                        replyProxy: JavaScriptReplyProxy,
                                    ) {
                                        if (!isMainFrame) return
                                        if (!sourceOrigin.toString().startsWith(AmllHost.ORIGIN)) return
                                        val target = AmllHost.parseSeekMessage(message.data) ?: return
                                        mainHandler.post { seekCallback.value(target) }
                                    }
                                },
                            )
                        }
                        webViewClient =
                            object : WebViewClient() {
                                override fun onPageStarted(
                                    view: WebView,
                                    url: String?,
                                    favicon: Bitmap?,
                                ) {
                                    if (AmllHost.isAllowedPage(url)) pageReady = false
                                }

                                override fun onPageFinished(
                                    view: WebView,
                                    url: String?,
                                ) {
                                    if (!AmllHost.isAllowedPage(url)) return
                                    pageReady = false
                                    view.post { pageReady = true }
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView,
                                    request: WebResourceRequest,
                                ): WebResourceResponse? {
                                    val uri = request.url
                                    if (uri.scheme != "https" || uri.host != AmllHost.HOST) {
                                        return blockedResponse()
                                    }
                                    return assetLoader.shouldInterceptRequest(uri) ?: blockedResponse()
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    request: WebResourceRequest,
                                ): Boolean = handleUrl(request.url)

                                @Deprecated("Deprecated in Java")
                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    url: String?,
                                ): Boolean = handleUrl(url?.let { Uri.parse(it) })

                                private fun handleUrl(uri: Uri?): Boolean {
                                    val url = uri?.toString()
                                    AmllHost.parseSeekUrl(url)?.let { target ->
                                        mainHandler.post { seekCallback.value(target) }
                                        return true
                                    }
                                    return !AmllHost.isAllowedPage(url)
                                }
                            }
                        loadUrl(AmllHost.INDEX_URL)
                    }.also { webView.value = it }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }

    LaunchedEffect(pageReady, lines) {
        if (!pageReady) return@LaunchedEffect
        val view = webView.value ?: return@LaunchedEffect
        view.evaluateJavascript(
            "amllSetLyric(\"\", ${jsString(linesJson(lines))})",
            null,
        )
        // Re-apply the current time after replacing the lyric so a paused player also
        // snaps to the right line instead of staying at the beginning of the song.
        view.evaluateJavascript("amllSetTime(${latestPosition.value.coerceAtLeast(0L)})", null)
        view.evaluateJavascript("amllSetPlaying(${if (latestPlaying.value) "true" else "false"})", null)
    }

    LaunchedEffect(pageReady, fontSizeSp, maskProfanity, resumeDelaySec) {
        if (!pageReady) return@LaunchedEffect
        val view = webView.value ?: return@LaunchedEffect
        val style =
            JSONObject()
                .put("size", fontSizeSp.toDouble())
                .put("weight", 700)
                .put("family", 0)
                .put("resume", resumeDelaySec.toDouble())
                .put("fontUrl", "")
                .toString()
        view.evaluateJavascript("amllSetStyle(${jsString(style)})", null)
        view.evaluateJavascript("amllSetMask(${if (maskProfanity) "true" else "false"})", null)
        view.evaluateJavascript("amllFontsReady()", null)
    }

    LaunchedEffect(pageReady, cover, staticBg) {
        if (!pageReady) return@LaunchedEffect
        val view = webView.value ?: return@LaunchedEffect
        view.evaluateJavascript("amllSetCover(${jsString(cover ?: "")})", null)
        view.evaluateJavascript("amllSetStaticBg(${if (staticBg) "true" else "false"})", null)
    }

    LaunchedEffect(pageReady, positionMs) {
        if (!pageReady) return@LaunchedEffect
        webView.value?.evaluateJavascript("amllSetTime(${positionMs.coerceAtLeast(0L)})", null)
    }

    LaunchedEffect(pageReady, playing) {
        if (!pageReady) return@LaunchedEffect
        webView.value?.evaluateJavascript("amllSetPlaying(${if (playing) "true" else "false"})", null)
    }

    DisposableEffect(Unit) {
        onDispose {
            webView.value?.let { view ->
                runCatching {
                    view.stopLoading()
                    view.loadUrl("about:blank")
                    view.destroy()
                }
            }
            webView.value = null
        }
    }
}

private fun linesJson(lines: List<LyricLineUi>): String {
    val array = JSONArray()
    lines.forEach { line ->
        val item =
            JSONObject()
                .put("t", line.timeMs)
                .put("text", line.text)
        if (!line.translation.isNullOrBlank()) item.put("tr", line.translation)
        if (line.words.size > 1) {
            val words = JSONArray()
            line.words.forEach { word ->
                words.put(
                    JSONObject()
                        .put("t", word.timeMs)
                        .put("d", word.durationMs.coerceAtLeast(1L))
                        .put("s", word.text),
                )
            }
            item.put("w", words)
        }
        array.put(item)
    }
    return array.toString()
}

/** JS string literal for `evaluateJavascript`, escaping HTML-significant code units too. */
private fun jsString(value: String): String {
    val sb = StringBuilder(value.length + 2)
    sb.append('"')
    for (ch in value) {
        when (ch) {
            '"' -> {
                sb.append("\\\"")
            }

            '\\' -> {
                sb.append("\\\\")
            }

            '\n' -> {
                sb.append("\\n")
            }

            '\r' -> {
                sb.append("\\r")
            }

            '\t' -> {
                sb.append("\\t")
            }

            '<' -> {
                sb.append("\\u003c")
            }

            '>' -> {
                sb.append("\\u003e")
            }

            '&' -> {
                sb.append("\\u0026")
            }

            '\u2028' -> {
                sb.append("\\u2028")
            }

            '\u2029' -> {
                sb.append("\\u2029")
            }

            else -> {
                if (ch < ' ') {
                    sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    sb.append(ch)
                }
            }
        }
    }
    sb.append('"')
    return sb.toString()
}

private fun blockedResponse(): WebResourceResponse =
    WebResourceResponse(
        "text/plain",
        "utf-8",
        403,
        "Forbidden",
        emptyMap(),
        ByteArrayInputStream(ByteArray(0)),
    )

/** Serves only compressed cover files written by this component inside its own cache dir. */
private class ExpressiveCoverPathHandler(
    private val coverDir: File,
) : WebViewAssetLoader.PathHandler {
    private val safeName = Regex("[A-Za-z0-9_.-]+\\.(jpg|jpeg|png|webp)")

    override fun handle(path: String): WebResourceResponse? {
        if (!safeName.matches(path)) return null
        val root = runCatching { coverDir.canonicalFile }.getOrNull() ?: return null
        val file = runCatching { File(root, path).canonicalFile }.getOrNull() ?: return null
        if (file.parentFile != root || !file.isFile) return null
        val length = file.length()
        if (length <= 0L || length > MAX_COVER_BYTES) return null
        val stream = runCatching { file.inputStream() }.getOrNull() ?: return null
        val mime =
            when {
                path.endsWith(".png", ignoreCase = true) -> "image/png"
                path.endsWith(".webp", ignoreCase = true) -> "image/webp"
                else -> "image/jpeg"
            }
        return WebResourceResponse(
            mime,
            null,
            200,
            "OK",
            mapOf(
                "Cache-Control" to "no-store",
                "X-Content-Type-Options" to "nosniff",
            ),
            stream,
        )
    }

    private companion object {
        const val MAX_COVER_BYTES = 8L * 1024 * 1024
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
