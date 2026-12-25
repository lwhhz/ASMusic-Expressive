package com.kyant.backdrop.catalog.expressive

import kotlinx.coroutines.CancellationException
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/** 导入链接解析后的一条源曲目；只保存匹配与展示所需信息，不包含任何播放地址。 */
internal data class SourcePlaylistEntry(
    val title: String,
    val artists: List<String> = emptyList(),
    val album: String? = null,
    val durationMs: Long? = null,
    val isrc: String? = null,
    val platformTrackId: String? = null,
)

/** 链接解析器输出的源歌单；[platform] 对国内平台沿用 [com.kyant.backdrop.catalog.appstore.music.MusicPlatform.id]。 */
internal data class SourcePlaylist(
    val platform: String,
    val platformName: String,
    val playlistId: String,
    val title: String,
    val coverUrl: String? = null,
    val entries: List<SourcePlaylistEntry> = emptyList(),
    val truncated: Boolean = false,
    val sourceUrl: String = "",
)

internal object SourcePlaylistPlatforms {
    const val NETEASE: String = "wy"
    const val QQ: String = "tx"
    const val KUGOU: String = "kg"
    const val SPOTIFY: String = "spotify"
    const val APPLE_MUSIC: String = "apple_music"
    const val YOUTUBE_MUSIC: String = "youtube_music"
    const val DEEZER: String = "deezer"
}

/** 通过安全校验后的公开歌单链接。查询参数保留原始编码，按需用 [queryValue] 解码读取。 */
internal data class PlaylistUrl(
    val raw: String,
    val host: String,
    val path: String,
    val query: String,
    val fragment: String,
) {
    val fragmentPath: String
        get() =
            fragment.substringBefore('?').let { part ->
                if (part.startsWith("/")) part else ""
            }

    val effectivePath: String
        get() = if (path.isBlank() || path == "/") fragmentPath.ifEmpty { "/" } else path

    fun queryValue(name: String): String? {
        parseQueryString(query)[name]?.let { return it }
        if ('?' in fragment) {
            return parseQueryString(fragment.substringAfter('?'))[name]
        }
        return null
    }

    fun isHostUnder(domain: String): Boolean {
        val suffix = domain.lowercase(Locale.ROOT)
        val normalized = host.lowercase(Locale.ROOT)
        return normalized == suffix || normalized.endsWith(".$suffix")
    }

    companion object {
        fun parse(raw: String): PlaylistUrlParse = parsePlaylistUrl(raw)

        fun parseOrNull(raw: String): PlaylistUrl? = (parsePlaylistUrl(raw) as? PlaylistUrlParse.Ok)?.url

        private fun parseQueryString(query: String): Map<String, String> {
            if (query.isBlank()) return emptyMap()
            val out = LinkedHashMap<String, String>()
            query.split('&').forEach { pair ->
                if (pair.isBlank()) return@forEach
                val key = decodeQueryPart(pair.substringBefore('='))
                val value = decodeQueryPart(pair.substringAfter('=', ""))
                if (key.isNotBlank() && key !in out) out[key] = value
            }
            return out
        }

        private fun decodeQueryPart(part: String): String = runCatching { URLDecoder.decode(part, "UTF-8") }.getOrDefault(part)
    }
}

internal sealed interface PlaylistUrlParse {
    data class Ok(
        val url: PlaylistUrl,
    ) : PlaylistUrlParse

    data class Invalid(
        val message: String,
    ) : PlaylistUrlParse
}

private val IPV4_LITERAL = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")

private fun parsePlaylistUrl(raw: String): PlaylistUrlParse {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return PlaylistUrlParse.Invalid("无法识别链接，请检查链接是否完整")
    if (!trimmed.startsWith("https://", ignoreCase = true)) {
        return PlaylistUrlParse.Invalid("仅支持 HTTPS 链接，请使用公开分享链接")
    }
    val uri =
        runCatching { URI(trimmed) }.getOrNull()
            ?: return PlaylistUrlParse.Invalid("无法识别链接，请检查链接是否完整")
    val host =
        uri.host
            ?.lowercase(Locale.ROOT)
            ?.trimEnd('.')
            ?.takeIf { it.isNotBlank() }
            ?: return PlaylistUrlParse.Invalid("无法识别链接，请检查链接是否完整")
    if (uri.userInfo != null) return PlaylistUrlParse.Invalid("链接格式不受支持")
    if (host == "localhost" || host.endsWith(".localhost") || IPV4_LITERAL.matches(host) || ':' in host || '[' in host) {
        return PlaylistUrlParse.Invalid("不支持本地或内网地址")
    }
    if (uri.port != -1 && uri.port != 443) return PlaylistUrlParse.Invalid("链接端口不受支持")
    if (!uri.scheme.equals("https", ignoreCase = true)) {
        return PlaylistUrlParse.Invalid("仅支持 HTTPS 链接，请使用公开分享链接")
    }
    return PlaylistUrlParse.Ok(
        PlaylistUrl(
            raw = trimmed,
            host = host,
            path = uri.rawPath.orEmpty().ifBlank { "/" },
            query = uri.rawQuery.orEmpty(),
            fragment = uri.rawFragment.orEmpty(),
        ),
    )
}

internal sealed interface PlaylistLinkExtraction {
    data class Found(
        val url: PlaylistUrl,
    ) : PlaylistLinkExtraction

    data class Rejected(
        val message: String,
    ) : PlaylistLinkExtraction

    data object Missing : PlaylistLinkExtraction
}

/** 从任意分享文案中提取第一个 http(s) 链接并做基础安全校验。 */
internal object PlaylistLinkExtractor {
    private val URL_REGEX =
        Regex(
            """(?i)https?://[^\s<>"'\u3000\u300a\u300b\u3010\u3011\u300c\u300d\u201c\u201d\u2018\u2019\u3001\u3002\uff0c\uff01\uff1f\uff1b\uff1a]+""",
        )
    private const val TRAILING_PUNCTUATION = ".,;:!?)]}>\"'。，；：！？、）】》」』…"

    fun extract(text: String): PlaylistLinkExtraction {
        val match = URL_REGEX.find(text)?.value?.trimEnd { it in TRAILING_PUNCTUATION } ?: return PlaylistLinkExtraction.Missing
        return when (val parsed = PlaylistUrl.parse(match)) {
            is PlaylistUrlParse.Ok -> PlaylistLinkExtraction.Found(parsed.url)
            is PlaylistUrlParse.Invalid -> PlaylistLinkExtraction.Rejected(parsed.message)
        }
    }
}

internal data class PlaylistHttpRequest(
    val method: String = "GET",
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
)

internal data class PlaylistHttpResponse(
    val status: Int,
    val body: String = "",
    val headers: Map<String, String> = emptyMap(),
) {
    fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
}

/** 传输层读取响应体超过上限时抛出；由 [PlaylistHttpClient] 转换为 [PlaylistFetchFailure.ResponseTooLarge]。 */
internal class PlaylistResponseTooLargeException : Exception()

/** 可注入的 HTTP 传输：实现方不得自动跟随重定向，也不得附带本机平台 cookie。 */
internal fun interface PlaylistHttpTransport {
    suspend fun execute(request: PlaylistHttpRequest): PlaylistHttpResponse
}

internal enum class PlaylistFetchFailure {
    Network,
    HttpStatus,
    TooManyRedirects,
    DisallowedHost,
    InsecureScheme,
    ResponseTooLarge,
}

internal sealed interface PlaylistFetchResult {
    data class Success(
        val body: String,
        val finalUrl: String,
    ) : PlaylistFetchResult

    data class Failure(
        val kind: PlaylistFetchFailure,
        val message: String,
    ) : PlaylistFetchResult
}

/**
 * 受限 HTTP 客户端：只访问 HTTPS，逐跳校验域名白名单（最多 5 跳），拒绝 Cookie/Authorization 头，
 * 并限制响应体大小；解析器只能通过它访问公开页面与接口。
 */
internal class PlaylistHttpClient(
    private val transport: PlaylistHttpTransport,
    private val allowedDomains: Set<String>,
    private val maxRedirects: Int = 5,
    private val maxBodyBytes: Int = 4 * 1024 * 1024,
) {
    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): PlaylistFetchResult = request("GET", url, headers, null)

    fun allows(url: PlaylistUrl): Boolean = allowedDomains.any { url.isHostUnder(it) }

    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
    ): PlaylistFetchResult {
        var currentUrl = url
        var hops = 0
        while (true) {
            val parsed =
                when (val result = PlaylistUrl.parse(currentUrl)) {
                    is PlaylistUrlParse.Ok -> {
                        result.url
                    }

                    is PlaylistUrlParse.Invalid -> {
                        val kind =
                            if (currentUrl.startsWith("http://", ignoreCase = true)) {
                                PlaylistFetchFailure.InsecureScheme
                            } else {
                                PlaylistFetchFailure.DisallowedHost
                            }
                        return PlaylistFetchResult.Failure(kind, result.message)
                    }
                }
            if (!allows(parsed)) {
                return PlaylistFetchResult.Failure(PlaylistFetchFailure.DisallowedHost, "链接指向了不受信任的域名")
            }
            val safeHeaders = headers.filterKeys { it.lowercase(Locale.ROOT) !in FORBIDDEN_HEADERS }
            val response =
                try {
                    transport.execute(
                        PlaylistHttpRequest(
                            method = method,
                            url = parsed.raw,
                            headers = safeHeaders,
                            body = body,
                        ),
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: PlaylistResponseTooLargeException) {
                    return PlaylistFetchResult.Failure(PlaylistFetchFailure.ResponseTooLarge, "歌单内容过大，暂不支持导入")
                } catch (_: java.net.SocketTimeoutException) {
                    return PlaylistFetchResult.Failure(PlaylistFetchFailure.Network, "网络请求超时，请稍后重试")
                } catch (_: java.io.InterruptedIOException) {
                    return PlaylistFetchResult.Failure(PlaylistFetchFailure.Network, "网络请求超时，请稍后重试")
                } catch (_: Throwable) {
                    return PlaylistFetchResult.Failure(PlaylistFetchFailure.Network, "网络请求失败，请检查网络后重试")
                }
            if (response.status in REDIRECT_STATUSES) {
                if (hops >= maxRedirects) {
                    return PlaylistFetchResult.Failure(PlaylistFetchFailure.TooManyRedirects, "链接跳转次数过多")
                }
                val location =
                    response.header("Location")?.trim()?.takeIf { it.isNotBlank() }
                        ?: return PlaylistFetchResult.Failure(PlaylistFetchFailure.Network, "链接跳转失败")
                val resolved =
                    runCatching { URI(parsed.raw).resolve(location).toString() }.getOrNull()
                        ?: return PlaylistFetchResult.Failure(PlaylistFetchFailure.Network, "链接跳转失败")
                if (!resolved.startsWith("https://", ignoreCase = true)) {
                    return PlaylistFetchResult.Failure(PlaylistFetchFailure.InsecureScheme, "链接跳转到了不安全的地址")
                }
                currentUrl = resolved
                hops++
                continue
            }
            if (response.status !in 200..299) {
                return PlaylistFetchResult.Failure(PlaylistFetchFailure.HttpStatus, httpStatusMessage(response.status))
            }
            if (response.body.toByteArray(Charsets.UTF_8).size > maxBodyBytes) {
                return PlaylistFetchResult.Failure(PlaylistFetchFailure.ResponseTooLarge, "歌单内容过大，暂不支持导入")
            }
            return PlaylistFetchResult.Success(body = response.body, finalUrl = parsed.raw)
        }
    }

    private fun httpStatusMessage(status: Int): String =
        when (status) {
            403 -> "该歌单未公开或无权访问"
            404, 410 -> "链接已失效或内容不存在"
            429 -> "请求过于频繁，请稍后重试"
            else -> "请求失败（HTTP $status）"
        }

    private companion object {
        val REDIRECT_STATUSES = setOf(301, 302, 303, 307, 308)
        val FORBIDDEN_HEADERS = setOf("cookie", "set-cookie", "authorization", "proxy-authorization")
    }
}

internal interface PlaylistLinkResolver {
    val platformId: String
    val platformName: String

    /** 该解析器允许访问的域名（含子域名）；初始链接与重定向每一跳都必须落在其中。 */
    val allowedDomains: Set<String>

    /** 按域名/路径规则判断链接是否归本解析器处理；单曲链接也由本解析器识别后给出明确失败原因。 */
    fun matches(url: PlaylistUrl): Boolean

    suspend fun resolve(
        url: PlaylistUrl,
        http: PlaylistHttpClient,
    ): PlaylistResolveResult
}

internal enum class PlaylistResolveFailure {
    InvalidLink,
    SingleTrack,
    NotFound,
    Unavailable,
    Network,
    Parse,
    Empty,
}

internal sealed interface PlaylistResolveResult {
    data class Success(
        val playlist: SourcePlaylist,
    ) : PlaylistResolveResult

    data class Unsupported(
        val platformName: String? = null,
        val message: String = unsupportedMessage(platformName),
    ) : PlaylistResolveResult

    data class Failed(
        val kind: PlaylistResolveFailure,
        val message: String,
    ) : PlaylistResolveResult

    companion object {
        fun unsupportedMessage(platformName: String?): String =
            if (platformName.isNullOrBlank()) "暂不支持该平台链接" else "暂不支持该平台链接（$platformName）"
    }
}

internal data class UnsupportedPlaylistPlatform(
    val name: String,
    val domains: Set<String>,
)

internal object UnsupportedPlaylistPlatforms {
    val all: List<UnsupportedPlaylistPlatform> =
        listOf(
            UnsupportedPlaylistPlatform("酷我音乐", setOf("kuwo.cn")),
            UnsupportedPlaylistPlatform("汽水音乐", setOf("qishui.douyin.com", "music.douyin.com")),
            UnsupportedPlaylistPlatform("咪咕音乐", setOf("music.migu.cn", "migu.cn")),
            UnsupportedPlaylistPlatform("Tidal", setOf("tidal.com")),
            UnsupportedPlaylistPlatform("Amazon Music", setOf("music.amazon.com", "music.amazon.co.jp", "music.amazon.co.uk")),
            UnsupportedPlaylistPlatform("SoundCloud", setOf("soundcloud.com", "on.soundcloud.com")),
        )
}

internal sealed interface PlaylistLinkIdentity {
    data class Supported(
        val platformId: String,
        val platformName: String,
        val url: PlaylistUrl,
    ) : PlaylistLinkIdentity

    data class Unsupported(
        val platformName: String?,
        val message: String,
    ) : PlaylistLinkIdentity

    data class Invalid(
        val message: String,
    ) : PlaylistLinkIdentity
}

/**
 * 歌单链接解析注册表：按注册顺序匹配解析器，调度层与界面不判断平台枚举。
 * 新增平台只需实现 [PlaylistLinkResolver] 并注册，无需修改导入流程。
 */
internal class PlaylistLinkResolverRegistry(
    resolvers: List<PlaylistLinkResolver>,
    private val unsupportedPlatforms: List<UnsupportedPlaylistPlatform> = UnsupportedPlaylistPlatforms.all,
) {
    private val resolvers: List<PlaylistLinkResolver> = resolvers.toList()

    val supportedPlatforms: List<String> = this.resolvers.map { it.platformName }

    fun identify(text: String): PlaylistLinkIdentity =
        when (val extracted = PlaylistLinkExtractor.extract(text)) {
            PlaylistLinkExtraction.Missing -> {
                PlaylistLinkIdentity.Invalid("没有找到链接，请粘贴歌单分享文本或链接")
            }

            is PlaylistLinkExtraction.Rejected -> {
                PlaylistLinkIdentity.Invalid(extracted.message)
            }

            is PlaylistLinkExtraction.Found -> {
                val url = extracted.url
                val resolver = resolvers.firstOrNull { it.matches(url) }
                if (resolver != null) {
                    PlaylistLinkIdentity.Supported(resolver.platformId, resolver.platformName, url)
                } else {
                    val unsupported = unsupportedPlatforms.firstOrNull { item -> item.domains.any { url.isHostUnder(it) } }
                    PlaylistLinkIdentity.Unsupported(
                        platformName = unsupported?.name,
                        message = PlaylistResolveResult.unsupportedMessage(unsupported?.name),
                    )
                }
            }
        }

    suspend fun resolve(
        text: String,
        transport: PlaylistHttpTransport,
    ): PlaylistResolveResult {
        val identity =
            when (val identified = identify(text)) {
                is PlaylistLinkIdentity.Invalid -> return PlaylistResolveResult.Failed(
                    PlaylistResolveFailure.InvalidLink,
                    identified.message,
                )

                is PlaylistLinkIdentity.Unsupported -> return PlaylistResolveResult.Unsupported(identified.platformName, identified.message)

                is PlaylistLinkIdentity.Supported -> identified
            }
        val resolver =
            resolvers.firstOrNull { it.platformId == identity.platformId }
                ?: return PlaylistResolveResult.Unsupported(identity.platformName)
        val http = PlaylistHttpClient(transport, resolver.allowedDomains)
        return try {
            resolver.resolve(identity.url, http)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            PlaylistResolveResult.Failed(PlaylistResolveFailure.Parse, "解析歌单失败，页面可能已更新或内容不可用")
        }
    }
}

internal object PlaylistHtmlScripts {
    /** 提取 `<script ... id="脚本id" ...>内容</script>` 的原始正文（不区分大小写，支持属性任意顺序）。 */
    fun byId(
        html: String,
        id: String,
    ): String? {
        val openTag =
            Regex("""<script\b[^>]*\bid\s*=\s*["']${Regex.escape(id)}["'][^>]*>""", RegexOption.IGNORE_CASE)
                .find(html) ?: return null
        val contentStart = openTag.range.last + 1
        val contentEnd = html.indexOf("</script>", contentStart, ignoreCase = true)
        if (contentEnd < 0) return null
        return html.substring(contentStart, contentEnd)
    }
}

internal object PlaylistHttpUserAgents {
    const val DESKTOP: String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    const val MOBILE: String =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
}

/** 链接解析通用文本工具：HTML 实体、HTTPS 升级、歌手拆分、时长解析与递归 JSON 查找。 */
internal object PlaylistLinkText {
    private val NAMED_ENTITIES =
        mapOf(
            "amp" to "&",
            "lt" to "<",
            "gt" to ">",
            "quot" to "\"",
            "apos" to "'",
            "nbsp" to " ",
            "ndash" to "–",
            "mdash" to "—",
            "hellip" to "…",
            "middot" to "·",
        )
    private val ENTITY_REGEX = Regex("""&(#x[0-9a-fA-F]+|#\d+|[a-zA-Z]+);""")
    private val ARTIST_SPLIT = Regex("""\s*(?:、|，|,)\s*""")

    fun decodeHtmlEntities(text: String): String {
        if ('&' !in text) return text
        return ENTITY_REGEX.replace(text) { match ->
            val body = match.groupValues[1]
            when {
                body.startsWith("#x", ignoreCase = true) -> {
                    body.substring(2).toIntOrNull(16)?.let(::codePointToString) ?: match.value
                }

                body.startsWith("#") -> {
                    body.substring(1).toIntOrNull()?.let(::codePointToString) ?: match.value
                }

                else -> {
                    NAMED_ENTITIES[body.lowercase(Locale.ROOT)] ?: match.value
                }
            }
        }
    }

    private fun codePointToString(codePoint: Int): String? =
        if (Character.isValidCodePoint(codePoint)) String(Character.toChars(codePoint)) else null

    fun upgradeHttps(url: String?): String? {
        val trimmed = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (trimmed.startsWith("http://", ignoreCase = true)) {
            "https://" + trimmed.substring(7)
        } else {
            trimmed
        }
    }

    fun splitArtists(value: String?): List<String> =
        value
            ?.let { ARTIST_SPLIT.split(it) }
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

    /** 解析 `mm:ss` 或 `hh:mm:ss` 时长为毫秒；无法解析时返回 null。 */
    fun parseClockDurationMs(text: String?): Long? {
        val trimmed = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.any { it.isLetter() }) return null
        val parts = trimmed.split(':')
        if (parts.size !in 2..3) return null
        val numbers = parts.map { it.trim().toLongOrNull() ?: return null }
        if (numbers.any { it < 0 }) return null
        return if (numbers.size == 2) {
            (numbers[0] * 60 + numbers[1]) * 1000L
        } else {
            (numbers[0] * 3600 + numbers[1] * 60 + numbers[2]) * 1000L
        }
    }

    fun collectObjectsByKey(
        value: Any?,
        key: String,
        out: MutableList<org.json.JSONObject>,
    ) {
        when (value) {
            is org.json.JSONObject -> {
                val child = value.optJSONObject(key)
                if (child != null) out += child
                val keys = value.keys()
                while (keys.hasNext()) {
                    collectObjectsByKey(value.opt(keys.next()), key, out)
                }
            }

            is org.json.JSONArray -> {
                for (i in 0 until value.length()) {
                    collectObjectsByKey(value.opt(i), key, out)
                }
            }
        }
    }
}
