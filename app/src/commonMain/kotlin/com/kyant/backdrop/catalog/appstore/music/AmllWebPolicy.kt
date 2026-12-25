package com.kyant.backdrop.catalog.appstore.music

/**
 * Security boundaries for the local AMLL lyric page. The page is served from an
 * https origin backed by [android.webkit.WebViewAssetLoader] (instead of `file://`),
 * so only this origin, the fixed local content paths and validated bridge messages
 * are accepted.
 */
object AmllWebPolicy {
    const val HOST = "appassets.androidplatform.net"
    const val ORIGIN = "https://$HOST"
    const val INDEX_URL = "$ORIGIN/assets/amll/index.html"
    const val FONT_URL = "$ORIGIN/user/font/imported"
    const val COVER_PREFIX = "$ORIGIN/user/cover/"
    const val SEEK_PREFIX = "$ORIGIN/user/seek/"

    const val MAX_FONT_BYTES = 40L * 1024L * 1024L
    const val MAX_COVER_BYTES = 5L * 1024L * 1024L
    const val MAX_SEEK_MS = 24L * 60L * 60L * 1000L

    private val HTTP_HOST = Regex("^https?://([^/?#]+)", RegexOption.IGNORE_CASE)
    private val SAFE_FONT_NAME = Regex("^[A-Za-z0-9._-]+\\.(ttf|otf)$", RegexOption.IGNORE_CASE)
    private val SAFE_COVER_NAME = Regex("^[0-9a-f]{1,8}\\.img$")

    /** Only the bundled entry document may stay in the WebView. */
    fun isAllowedPageUrl(url: String?): Boolean = url == INDEX_URL

    /** Navigation outside the local asset origin is handed to the system browser. */
    fun isExternalBrowserUrl(url: String?): Boolean {
        if (url.isNullOrBlank() || url.any { it <= ' ' }) return false
        val match = HTTP_HOST.find(url) ?: return false
        val authority = match.groupValues[1].substringAfterLast('@')
        val host = authority.substringBefore(':').lowercase()
        return host.isNotEmpty() && host != HOST
    }

    /** Message origins reported by WebView include only scheme://host[:port]. */
    fun isAllowedMessageOrigin(origin: String?): Boolean {
        val normalized = origin?.trim()?.trimEnd('/') ?: return false
        return normalized == ORIGIN
    }

    /** Parse a `seek:<milliseconds>` WebMessageListener payload. */
    fun parseSeekMessage(data: String?): Long? {
        if (data == null || !data.startsWith("seek:")) return null
        return parseSeekMs(data.substring(5))
    }

    /** API-23 fallback: page calls this local path when WebMessageListener is unavailable. */
    fun parseSeekUrl(url: String?): Long? {
        if (url == null || !url.startsWith(SEEK_PREFIX)) return null
        val raw = url.substring(SEEK_PREFIX.length)
        if (raw.isEmpty() || raw.any { !it.isDigit() }) return null
        return parseSeekMs(raw)
    }

    fun isSafeFontFile(name: String): Boolean = name.length <= 128 && SAFE_FONT_NAME.matches(name) && !name.contains("..")

    fun isSafeCoverFile(name: String): Boolean = SAFE_COVER_NAME.matches(name)

    fun coverUrl(name: String): String = COVER_PREFIX + name

    private fun parseSeekMs(raw: String): Long? {
        if (raw.isEmpty() || raw.length > 12 || raw.any { !it.isDigit() }) return null
        val ms = raw.toLongOrNull() ?: return null
        return ms.takeIf { it in 0L..MAX_SEEK_MS }
    }
}
