package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * QQ / 酷狗原生取流（不依赖用户导入 JS 音源）。
 *
 *  - QQ：`/getMusicPlay?songmid=&mediaId=&quality=&resType=full`，`mediaId` 取
 *    `Song.platformExtra`（搜索/详情保存的 `file.media_mid` 或 `strMediaMid`），缺失回退 songmid；
 *  - 酷狗：`/song/url?hash=&album_audio_id=&quality=`，登录 cookie 与 dfid 通过
 *    `Authorization` 头传入（不进 URL 日志）；
 *  - 请求档位来自 [PlatformQualityPolicy.ladder]，只向下回退，不越级升档；
 *  - 上游返回的候选地址统一升级为 HTTPS 后并发探测可用性，仅 HTTPS 可播。
 */
internal class PlatformStreamResolver(
    private val ensureReady: suspend (MusicPlatform) -> Boolean,
    private val isLoggedIn: (MusicPlatform) -> Boolean,
    private val kugouAuth: suspend () -> String?,
    private val firstPlayable: suspend (candidates: List<String>, budgetMs: Long) -> String?,
    private val fetch: suspend (url: String, headers: Map<String, String>) -> NodeHttpResponse? =
        { url, headers -> NodeHttp.getResponse(url, headers) },
    private val qqBase: String = DEFAULT_QQ_BASE,
    private val kgBase: String = DEFAULT_KG_BASE,
    private val probeBudgetMs: Long = PROBE_BUDGET_MS,
) {
    suspend fun resolve(
        song: Song,
        targetLevel: String,
    ): StreamOutcome {
        val platform = song.platform
        if (!PlatformQualityPolicy.supports(platform)) return StreamOutcome.failure(StreamFailureReason.Unavailable)
        if (!ensureReady(platform)) return StreamOutcome.failure(StreamFailureReason.ServiceNotReady)
        if (platform == MusicPlatform.QQMusic && !isLoggedIn(platform)) {
            return StreamOutcome.failure(StreamFailureReason.LoginRequired)
        }
        if (song.sourceId.isBlank()) return StreamOutcome.failure(StreamFailureReason.MissingMedia)
        val auth = if (platform == MusicPlatform.Kugou) kugouAuth() else null
        var reason: StreamFailureReason? = null
        for (quality in PlatformQualityPolicy.ladder(targetLevel)) {
            val attempt =
                when (platform) {
                    MusicPlatform.QQMusic -> attemptQq(song, quality)
                    MusicPlatform.Kugou -> attemptKugou(song, quality, auth)
                    else -> StreamOutcome.failure(StreamFailureReason.Unavailable)
                }
            if (attempt.stream != null) return attempt
            val failure = attempt.failure ?: StreamFailureReason.Unavailable
            reason = PlatformStreamPolicy.moreSpecific(reason, failure)
            if (PlatformStreamPolicy.shouldStopLadder(failure)) break
        }
        return StreamOutcome.failure(reason ?: StreamFailureReason.Unavailable)
    }

    private suspend fun attemptQq(
        song: Song,
        quality: String,
    ): StreamOutcome {
        val songMid = song.sourceId.trim()
        // 搜索/详情已把 file.media_mid（或专辑曲目的 strMediaMid）写进 platformExtra；
        // 旧条目缺失时回退 songmid（上游 filename 两侧都用同一串）。
        val mediaId = song.platformExtra.trim().ifBlank { songMid }
        val url =
            qqBase + "/getMusicPlay?songmid=" + encode(songMid) +
                "&mediaId=" + encode(mediaId) + "&quality=" + encode(quality) + "&resType=full"
        val response = fetch(url, emptyMap()) ?: return StreamOutcome.failure(StreamFailureReason.ServiceNotReady)
        if (response.code !in 200..299) return StreamOutcome.failure(StreamFailureReason.ServiceNotReady)
        val json = response.json ?: return StreamOutcome.failure(StreamFailureReason.Unavailable)
        val data = json.optJSONObject("data") ?: return StreamOutcome.failure(StreamFailureReason.Unavailable)
        val playEntry = data.optJSONObject("playUrl")?.optJSONObject(songMid)
        val reqData = data.optJSONObject("req_0")?.optJSONObject("data")
        val midInfo = reqData?.optJSONArray("midurlinfo")?.optJSONObject(0)
        if (playEntry == null && midInfo == null) return StreamOutcome.failure(StreamFailureReason.Unavailable)
        val rawUrls = ArrayList<String>()
        playEntry?.optString("url")?.takeIf { it.isNotBlank() }?.let { rawUrls += it }
        val purl = midInfo?.optString("purl").orEmpty()
        val sip = reqData?.optJSONArray("sip")
        if (purl.isNotBlank() && sip != null) {
            val path = if (purl.startsWith("/")) purl else "/$purl"
            for (i in 0 until sip.length()) {
                val host = sip.optString(i).trim().trimEnd('/')
                if (host.isNotEmpty()) rawUrls += host + path
            }
        }
        if (rawUrls.isEmpty()) {
            val resultCode = midInfo?.optInt("result", -1) ?: -1
            // 成功响应的 `error` 可能是布尔 false，只有字符串才是真正的错误文案。
            val error = playEntry?.opt("error") as? String ?: ""
            return StreamOutcome.failure(PlatformStreamPolicy.classifyQq(resultCode, error))
        }
        val candidates = PlatformStreamPolicy.httpsCandidates(rawUrls)
        if (candidates.isEmpty()) return StreamOutcome.failure(StreamFailureReason.Unavailable)
        val playable =
            firstPlayable(candidates, probeBudgetMs) ?: return StreamOutcome.failure(
                if (PlatformStreamPolicy.allPlainHttp(rawUrls)) {
                    StreamFailureReason.HttpsUnavailable
                } else {
                    StreamFailureReason.Unavailable
                },
            )
        return StreamOutcome.success(playable, PlatformQualityPolicy.effectiveLevel(quality))
    }

    private suspend fun attemptKugou(
        song: Song,
        quality: String,
        auth: String?,
    ): StreamOutcome {
        val hash = song.sourceId.trim()
        val albumAudioId = song.platformExtra.trim().takeIf { it.isNotEmpty() && it.all(Char::isDigit) } ?: "0"
        val url =
            kgBase + "/song/url?hash=" + encode(hash) +
                "&album_audio_id=" + albumAudioId + "&quality=" + encode(quality)
        val headers = auth?.takeIf { it.isNotBlank() }?.let { mapOf("Authorization" to it) }.orEmpty()
        val response = fetch(url, headers) ?: return StreamOutcome.failure(StreamFailureReason.ServiceNotReady)
        val json = response.json
        if (json == null) {
            return StreamOutcome.failure(
                if (response.code !in 200..299) StreamFailureReason.ServiceNotReady else StreamFailureReason.Unavailable,
            )
        }
        val errorCode = json.optInt("error_code", 0)
        if (errorCode == 152) return StreamOutcome.failure(StreamFailureReason.LoginExpired)
        if (response.code !in 200..299 && errorCode == 0 && json.length() == 0) {
            return StreamOutcome.failure(StreamFailureReason.ServiceNotReady)
        }
        val status = json.optInt("status", -1)
        val errcode = json.optInt("errcode", 0)
        val message = json.optString("error").orEmpty()
        val failProcess = stringList(json.opt("fail_process"))
        val rawUrls = stringList(json.opt("url")) + stringList(json.opt("backupUrl"))
        if (status == 1 && rawUrls.isNotEmpty()) {
            val candidates = PlatformStreamPolicy.httpsCandidates(rawUrls)
            if (candidates.isEmpty()) return StreamOutcome.failure(StreamFailureReason.Unavailable)
            val playable =
                firstPlayable(candidates, probeBudgetMs) ?: return StreamOutcome.failure(
                    if (PlatformStreamPolicy.allPlainHttp(rawUrls)) {
                        StreamFailureReason.HttpsUnavailable
                    } else {
                        StreamFailureReason.Unavailable
                    },
                )
            return StreamOutcome.success(playable, PlatformQualityPolicy.effectiveLevel(quality))
        }
        if (status == -1 && errcode == 0 && errorCode == 0 && rawUrls.isEmpty()) {
            return StreamOutcome.failure(StreamFailureReason.Unavailable)
        }
        val loggedIn = isLoggedIn(MusicPlatform.Kugou)
        return StreamOutcome.failure(
            PlatformStreamPolicy.classifyKugou(status, errcode, errorCode, message, failProcess, loggedIn),
        )
    }

    private fun stringList(value: Any?): List<String> =
        when (value) {
            is JSONArray -> {
                (0 until value.length()).mapNotNull { index ->
                    value.optString(index).trim().takeIf { it.isNotEmpty() }
                }
            }

            is String -> {
                if (value.isNotBlank()) listOf(value.trim()) else emptyList()
            }

            else -> {
                emptyList()
            }
        }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        const val DEFAULT_QQ_BASE = "http://127.0.0.1:32124"
        const val DEFAULT_KG_BASE = "http://127.0.0.1:32125"

        /** 单档位候选 URL 的并发探测预算。 */
        const val PROBE_BUDGET_MS = 3_000L
    }
}
