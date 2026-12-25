package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.CacheInfo
import com.kyant.backdrop.catalog.appstore.music.SelfCheckItem
import com.kyant.backdrop.catalog.appstore.music.SelfCheckLevel

/**
 * 软件全面自检的编排（从 [MusicBridgeImpl.fullSelfCheck] 抽出）：按「运行环境 / 网络与接口 /
 * 平台账号 / 播放内核 / Node 运行时 / 音源与歌词源 / 缓存与存储 / 权限与后台」八组顺序产出
 * [SelfCheckItem]。所有外部事实（设备信息、容器状态、网络探测、Node 状态、缓存读写）都由
 * 调用方以 lambda 注入，本类只负责判定与文案组织。
 */
internal class FullSelfCheckRunner(
    private val runtimeInfo: () -> RuntimeInfo,
    private val directMode: () -> Boolean,
    private val serverUrl: () -> String,
    private val probeHost: () -> Boolean,
    private val probeSongName: suspend () -> String?,
    private val loggedIn: () -> Boolean,
    private val profileNickname: suspend () -> String?,
    private val platformAccounts: () -> List<Pair<String, String?>>,
    private val serviceHealth: () -> Pair<String?, String?>?,
    private val playbackInfo: () -> PlaybackInfo,
    private val nativeFiles: () -> List<Pair<String, Long?>>,
    private val ensureNode: () -> Boolean,
    private val nodeLastError: () -> String?,
    private val enabledScriptNames: () -> List<String>,
    private val missingScriptCount: () -> Int,
    private val lyricToggles: () -> Triple<Boolean, Boolean, Boolean>,
    private val cacheProbe: suspend () -> Boolean,
    private val cacheInfo: suspend () -> CacheInfo?,
    private val usableMb: () -> Long,
    private val notificationGranted: () -> Boolean,
    private val batteryAllowed: () -> Boolean,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    data class RuntimeInfo(
        val versionName: String,
        val versionCode: Int,
        val sdkInt: Int,
        val release: String,
        val manufacturer: String,
        val model: String,
        val supportedAbis: List<String>,
        val heapUsedMb: Long,
        val heapMaxMb: Long,
    )

    data class PlaybackInfo(
        val hasSong: Boolean,
        val currentText: String?,
        val queueSize: Int,
        val playing: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val urlCacheSize: Int,
    )

    suspend fun run(): List<SelfCheckItem> {
        val items = mutableListOf<SelfCheckItem>()

        fun add(
            group: String,
            label: String,
            level: SelfCheckLevel,
            detail: String,
        ) {
            items += SelfCheckItem(label, level == SelfCheckLevel.Pass, detail, level, group)
        }

        fun ok(
            group: String,
            label: String,
            detail: String,
        ) = add(group, label, SelfCheckLevel.Pass, detail)

        fun warn(
            group: String,
            label: String,
            detail: String,
        ) = add(group, label, SelfCheckLevel.Warn, detail)

        fun fail(
            group: String,
            label: String,
            detail: String,
        ) = add(group, label, SelfCheckLevel.Fail, detail)

        // ---------------- 运行环境 ----------------
        val rt = runtimeInfo()
        ok("运行环境", "应用版本", "${rt.versionName} (${rt.versionCode})")
        ok(
            "运行环境",
            "系统版本",
            "Android ${rt.release} · API ${rt.sdkInt} · ${rt.manufacturer} ${rt.model}",
        )
        // jniLibs 只有 arm64-v8a 一份；x86 模拟器上 Node 必然不可用，先把原因写清楚。
        val abiText = rt.supportedAbis.joinToString(" / ")
        if (rt.supportedAbis.any { it == "arm64-v8a" }) {
            ok("运行环境", "CPU 架构", abiText)
        } else {
            warn("运行环境", "CPU 架构", "$abiText · 未提供 arm64-v8a，Node 音源不可用")
        }
        val heapDetail = SelfCheckPolicy.heapDetail(rt.heapUsedMb, rt.heapMaxMb)
        if (SelfCheckPolicy.heapWarn(rt.heapUsedMb, rt.heapMaxMb)) {
            warn("运行环境", "堆内存", "$heapDetail · 接近上限，可能被系统回收")
        } else {
            ok("运行环境", "堆内存", heapDetail)
        }

        // ---------------- 网络与接口 ----------------
        val direct = directMode()
        val baseUrl = serverUrl()
        val host =
            if (direct) {
                "music.163.com"
            } else {
                baseUrl.removePrefix("https://").removePrefix("http://").substringBefore('/')
            }
        val hostLabel = if (direct) "music.163.com" else "代理 $host"
        val probeStart = now()
        val hostOk = probeHost()
        val probeMs = now() - probeStart
        if (hostOk) {
            ok("网络与接口", "域名连通", "$hostLabel · ${probeMs}ms")
        } else {
            fail("网络与接口", "域名连通", "$hostLabel 不可达（${probeMs}ms）")
        }

        val apiStart = now()
        val probeSong = probeSongName()
        val apiMs = now() - apiStart
        if (probeSong != null) {
            ok(
                "网络与接口",
                "网易云接口",
                "${if (direct) "直连" else "代理"} · $probeSong · ${apiMs}ms",
            )
        } else {
            fail("网络与接口", "网易云接口", "song/detail 无返回（${apiMs}ms），接口可能被限制")
        }

        if (!loggedIn()) {
            warn("网络与接口", "账号状态", "未登录 · 仅能匿名搜索与试听")
        } else {
            val profileStart = now()
            val nickname = profileNickname()
            val profileMs = now() - profileStart
            if (nickname != null) {
                ok("网络与接口", "账号状态", "$nickname · cookie 有效 · ${profileMs}ms")
            } else {
                fail("网络与接口", "账号状态", "cookie 已失效，请重新扫码登录")
            }
        }

        // ---------------- 平台账号（M5/T12） ----------------
        val accounts = platformAccounts()
        if (accounts.isEmpty()) {
            warn("平台账号", "QQ / 酷狗", "未登录 · 聚合搜索里只能匿名检索")
        } else {
            accounts.forEach { (label, nickname) ->
                ok("平台账号", label, SelfCheckPolicy.platformAccountDetail(nickname))
            }
        }
        // 内置 Node 服务：播放取流与 QQ / 酷狗 接口都依赖它，因此单独列一行。
        val health = serviceHealth()
        if (health == null) {
            warn("平台账号", "内置服务", "未启动 · 播放或进入账号页后会自动拉起")
        } else {
            ok("平台账号", "内置服务", SelfCheckPolicy.builtInServiceDetail(health.first, health.second))
        }

        // ---------------- 播放内核 ----------------
        // 注意：这里在 IO 线程上跑，不能碰 ExoPlayer 的状态（必须在其 looper 线程读，
        // 否则抛 IllegalStateException，只能拿到 -1）。只取实例是否存在 + MusicState
        // 里已经同步好的快照。
        val playback = playbackInfo()
        val positionText =
            SelfCheckPolicy.playbackPosition(
                hasSong = playback.hasSong,
                playing = playback.playing,
                positionMs = playback.positionMs,
                durationMs = playback.durationMs,
            )
        val trackText = playback.currentText ?: "当前无歌曲"
        ok("播放内核", "播放器实例", "ExoPlayer 已创建 · $positionText")
        ok("播放内核", "当前曲目", "$trackText · 队列 ${playback.queueSize} 首")
        ok("播放内核", "解析缓存", "${playback.urlCacheSize} 条待用链接（按歌曲+音质缓存 5 分钟）")

        // ---------------- Node 运行时（音源） ----------------
        nativeFiles().forEach { (name, sizeBytes) ->
            if (sizeBytes != null) {
                // 只报大小：完整路径长达三行，会把这个页面撑成两屏。
                // 小于 1 MB 用 KB，否则那 4.5 KB 的壳会显示成 "0.0 MB"。
                ok("Node 运行时", name, SelfCheckPolicy.fileSizeLabel(sizeBytes))
            } else {
                fail("Node 运行时", name, "缺失 · 需要重新安装带 jniLibs 的完整包")
            }
        }
        val nodeStart = now()
        val nodeOk = ensureNode()
        val nodeMs = now() - nodeStart
        if (nodeOk) {
            ok("Node 运行时", "解析服务", "127.0.0.1:32123 健康 · ${nodeMs}ms")
        } else {
            fail(
                "Node 运行时",
                "解析服务",
                nodeLastError() ?: "端口 32123 无响应（${nodeMs}ms）",
            )
        }

        // ---------------- 音源与歌词源 ----------------
        val scriptVerdict = SelfCheckPolicy.scriptCheck(enabledScriptNames(), missingScriptCount())
        val scriptDetail =
            QuickJsSourceResolver.lastRunSummary?.let { "${scriptVerdict.detail} · $it" } ?: scriptVerdict.detail
        when (scriptVerdict.level) {
            SelfCheckLevel.Pass -> ok("音源与歌词源", "音源脚本", scriptDetail)
            SelfCheckLevel.Warn -> warn("音源与歌词源", "音源脚本", scriptDetail)
            SelfCheckLevel.Fail -> fail("音源与歌词源", "音源脚本", scriptDetail)
        }
        val (ttml, kugouKrc, wordByWord) = lyricToggles()
        ok(
            "音源与歌词源",
            "歌词源",
            SelfCheckPolicy.lyricSourcesDetail(ttml, kugouKrc, wordByWord),
        )

        // ---------------- 缓存与存储 ----------------
        val cacheStart = now()
        val cacheOk = cacheProbe()
        val cacheMs = now() - cacheStart
        if (cacheOk) {
            ok("缓存与存储", "缓存读写", "写入并回读成功 · ${cacheMs}ms")
        } else {
            fail("缓存与存储", "缓存读写", "缓存目录不可写，设置里的清理功能会失效")
        }

        val info = cacheInfo()
        if (info != null) {
            val mb = { bytes: Long -> "${bytes / 1024 / 1024} MB" }
            ok(
                "缓存与存储",
                "缓存占用",
                "音频 ${mb(info.audioBytes)} · 图像 ${mb(info.imageBytes)} · 数据 ${mb(info.dataBytes)}",
            )
        }

        val freeMb = usableMb()
        if (SelfCheckPolicy.storageFreeLevel(freeMb) == SelfCheckLevel.Pass) {
            ok("缓存与存储", "可用空间", SelfCheckPolicy.storageFreeText(freeMb))
        } else {
            warn("缓存与存储", "可用空间", SelfCheckPolicy.storageFreeDetail(freeMb))
        }

        // ---------------- 权限与后台 ----------------
        if (notificationGranted()) {
            ok("权限与后台", "通知权限", "系统媒体控制可用")
        } else {
            warn("权限与后台", "通知权限", "通知被关闭，媒体控制与播放状态不可见")
        }
        if (batteryAllowed()) {
            ok("权限与后台", "后台常驻", "已允许无限制后台运行")
        } else {
            warn("权限与后台", "后台常驻", "建议设为无限制，避免解析服务被回收")
        }

        return items
    }
}
