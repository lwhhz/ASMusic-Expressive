package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform

/** 平台取流失败原因；用于给用户展示与具体原因匹配的提示，而不是笼统要求导入 JS 音源。 */
internal enum class StreamFailureReason {
    ServiceNotReady,
    LoginRequired,
    LoginExpired,
    MissingMedia,
    NoPermission,
    QualityUnavailable,
    HttpsUnavailable,
    Unavailable,
}

/** 一次取流结果：成功带链接与实际生效档位；失败带原因。 */
internal data class StreamOutcome(
    val stream: ResolvedStream? = null,
    val failure: StreamFailureReason? = null,
) {
    val isSuccess: Boolean get() = stream != null

    companion object {
        fun success(
            url: String,
            effectiveLevel: String,
        ): StreamOutcome = StreamOutcome(ResolvedStream(url, effectiveLevel))

        fun failure(reason: StreamFailureReason): StreamOutcome = StreamOutcome(failure = reason)
    }
}

/**
 * QQ / 酷狗取流的纯规则：
 *  - 上游播放地址只允许 HTTPS：`http://` / `//` 统一升级为 `https://`，其余协议丢弃，
 *    不放宽全局明文 HTTP 策略；
 *  - 上游错误码映射为可解释的失败原因（需登录 / 登录失效 / 无版权或会员 / 当前音质不可用等）。
 */
internal object PlatformStreamPolicy {
    /**
     * 把上游 URL 归一为 HTTPS；非 http(s) 协议返回 null。
     * `http://` 保留主机与参数只换协议，因为同一 CDN 通常同时支持 HTTPS。
     */
    fun normalizeHttps(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return when {
            trimmed.startsWith("https://", ignoreCase = true) -> {
                "https://" + trimmed.substring("https://".length)
            }

            trimmed.startsWith("http://", ignoreCase = true) -> {
                "https://" + trimmed.substring("http://".length)
            }

            trimmed.startsWith("//") -> {
                "https:" + trimmed
            }

            else -> {
                null
            }
        }
    }

    fun httpsCandidates(rawUrls: List<String>): List<String> =
        rawUrls.mapNotNull { normalizeHttps(it) }.filter { it.isNotBlank() }.distinct()

    /** 上游返回的候选是否全部为 http://（升级 HTTPS 后仍探测失败时据此给出协议被拦截的提示）。 */
    fun allPlainHttp(rawUrls: List<String>): Boolean {
        val nonEmpty = rawUrls.map { it.trim() }.filter { it.isNotEmpty() }
        return nonEmpty.isNotEmpty() && nonEmpty.all { it.startsWith("http://", ignoreCase = true) }
    }

    /** QQ `/getMusicPlay?resType=full` 的 `midurlinfo[0].result` 与 `playUrl[mid].error` 映射。 */
    fun classifyQq(
        resultCode: Int,
        error: String,
    ): StreamFailureReason =
        when {
            resultCode == 104003 -> {
                StreamFailureReason.NoPermission
            }

            resultCode == 101404 || error.contains("不存在") || error.contains("下架") -> {
                StreamFailureReason.MissingMedia
            }

            error.isNotBlank() -> {
                StreamFailureReason.NoPermission
            }

            else -> {
                StreamFailureReason.QualityUnavailable
            }
        }

    /** 酷狗 `/song/url` 的 `status` / `errcode` / `error_code` / `fail_process` 映射。 */
    fun classifyKugou(
        status: Int,
        errcode: Int,
        errorCode: Int,
        message: String,
        failProcess: List<String>,
        loggedIn: Boolean,
    ): StreamFailureReason {
        if (errorCode == 152 || errcode == 152) return StreamFailureReason.LoginExpired
        if (errcode == 20028 || message.contains("验证")) return StreamFailureReason.LoginExpired
        val needBuy = failProcess.any { it.equals("buy", ignoreCase = true) || it.equals("pkg", ignoreCase = true) }
        if (needBuy || status == 2) {
            // 未登录时上游同样返回 pkg/buy，此时优先提示先登录；已登录仍失败才是无会员/无版权。
            return if (loggedIn) StreamFailureReason.NoPermission else StreamFailureReason.LoginRequired
        }
        return StreamFailureReason.QualityUnavailable
    }

    /** 多档位全部失败时保留更具体的原因；登录失效/未登录/服务未就绪/缺标识优先于无权限。 */
    fun moreSpecific(
        current: StreamFailureReason?,
        candidate: StreamFailureReason,
    ): StreamFailureReason = if (current == null || priority(candidate) >= priority(current)) candidate else current

    /** 这些原因重试更低档位没有意义，应直接结束档位回退。 */
    fun shouldStopLadder(reason: StreamFailureReason): Boolean =
        when (reason) {
            StreamFailureReason.ServiceNotReady,
            StreamFailureReason.LoginRequired,
            StreamFailureReason.LoginExpired,
            StreamFailureReason.MissingMedia,
            -> true

            else -> false
        }

    private fun priority(reason: StreamFailureReason): Int =
        when (reason) {
            StreamFailureReason.LoginExpired -> 8
            StreamFailureReason.LoginRequired -> 7
            StreamFailureReason.ServiceNotReady -> 6
            StreamFailureReason.MissingMedia -> 5
            StreamFailureReason.NoPermission -> 4
            StreamFailureReason.HttpsUnavailable -> 3
            StreamFailureReason.QualityUnavailable -> 2
            StreamFailureReason.Unavailable -> 1
        }

    fun failureMessage(
        platform: MusicPlatform,
        reason: StreamFailureReason?,
        switchingQuality: Boolean = false,
    ): String {
        val prefix = if (switchingQuality) "无法解析当前音质：" else "无法播放："
        val label = platform.label
        return when (reason) {
            StreamFailureReason.ServiceNotReady -> {
                prefix + "内置音乐服务未就绪，请稍后重试"
            }

            StreamFailureReason.LoginRequired -> {
                if (platform == MusicPlatform.Kugou) {
                    prefix + "请先登录酷狗音乐，或该歌曲需要会员权限"
                } else {
                    prefix + "请先登录" + label
                }
            }

            StreamFailureReason.LoginExpired -> {
                prefix + label + "登录已失效，请重新登录"
            }

            StreamFailureReason.MissingMedia -> {
                prefix + "歌曲缺少可用播放标识，请重新搜索后再试"
            }

            StreamFailureReason.NoPermission -> {
                prefix + "无版权或当前账号无会员权限"
            }

            StreamFailureReason.QualityUnavailable -> {
                prefix + "当前音质不可用"
            }

            StreamFailureReason.HttpsUnavailable -> {
                prefix + "播放地址不支持 HTTPS，已按安全策略拦截"
            }

            StreamFailureReason.Unavailable, null -> {
                prefix + label + "取流失败，请稍后重试"
            }
        }
    }
}
