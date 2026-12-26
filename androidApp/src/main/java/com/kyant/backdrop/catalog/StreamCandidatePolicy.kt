package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import org.json.JSONObject

/**
 * 音源脚本取流的纯规则（从 [MusicBridgeImpl.resolveStream] / [MusicBridgeImpl.probeUrl] /
 * [MusicBridgeImpl.resolveCandidates] 抽出）：
 * - 探测结果判定：任何 2xx / 3xx 都算可用；416 表示 Range 不被支持，需要改用 HEAD 再探一次；
 * - 候选排序：丢弃空链接，按延迟升序，去重；
 * - 脚本检索协议用的歌曲 JSON：本地歌曲不需要脚本解析（返回 null）；平台内真实 ID 为空时
 *   回落到歌曲 id，并同时写入 sourceId / songmid / hash 三个字段；QQ 的 mediaId / strMediaMid
 *   与酷狗的 albumAudioId 从 platformExtra 透传，供第三方 LX 音源直接取流。
 */
internal object StreamCandidatePolicy {
    fun isAcceptableProbeCode(code: Int?): Boolean = code != null && code in 200..399

    fun shouldRetryWithHead(code: Int?): Boolean = code == 416

    fun orderCandidates(results: List<NodeScriptResult>): List<String> =
        results
            .filter { !it.url.isNullOrBlank() }
            .sortedBy { it.latencyMs }
            .mapNotNull { it.url?.let(::normalizeStreamUrl) }
            .filter { it.isNotBlank() }
            .distinct()

    /**
     * 第三方音源（QQ / 酷狗等 CDN）经常返回 http:// 地址，而 App 全局禁止明文流量；
     * 这些 CDN 同时支持 HTTPS，因此与官方地址一样统一升级协议，不放宽 cleartext 策略。
     */
    fun normalizeStreamUrl(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true)) {
            "https://" + trimmed.substring("http://".length)
        } else {
            trimmed
        }
    }

    fun songQuery(song: Song): String? {
        if (song.platform == MusicPlatform.Local) return null
        val sourceId = song.sourceId.ifBlank { song.id.toString() }
        val platformExtra = song.platformExtra.trim()
        val qqMediaId = if (song.platform == MusicPlatform.QQMusic) platformExtra.ifBlank { sourceId } else ""
        val kugouAlbumAudioId = if (song.platform == MusicPlatform.Kugou) platformExtra else ""
        return JSONObject()
            .put("id", song.id)
            .put("name", song.name)
            .put("artist", song.artist)
            .put("album", song.album)
            .put("duration", song.durationMs)
            .put("cover", song.coverUrl ?: "")
            // 多平台：脚本协议用 source 选平台（wy/tx/kg），用平台内真实 ID 检索。
            .put("source", song.platform.id)
            .put("sourceId", sourceId)
            .put("songmid", sourceId)
            .put("hash", sourceId)
            .put("platformExtra", platformExtra)
            .put("mediaId", qqMediaId)
            .put("strMediaMid", qqMediaId)
            .put("albumAudioId", kugouAlbumAudioId)
            .put("albumId", song.albumId)
            .toString()
    }
}
