package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.SelfCheckLevel

/**
 * 完整自检页里的纯展示 / 判定规则（从 [MusicBridgeImpl.fullSelfCheck] 抽出）：
 * - 堆内存占用达到 85% 及以上才告警；
 * - 可用空间：读不到（<0）或不足 500MB 告警，不足 10GB 显示 MB，达到 10GB 显示 GB；
 * - 播放进度格式 `m:ss`；播放内核状态文案：空闲 / 播放中 m:ss / m:ss / 已暂停；
 * - Node 运行时文件大小：不足 1MB 用 KB（向上取整），否则保留 1 位小数的 MB。
 */
internal object SelfCheckPolicy {
    /** 一行自检的结论：级别 + 详情文案。 */
    data class Verdict(
        val level: SelfCheckLevel,
        val detail: String,
    )

    const val HEAP_WARN_PERCENT = 85
    const val STORAGE_WARN_MB = 500L
    const val STORAGE_GB_THRESHOLD_MB = 10_240L

    fun heapRatio(
        usedMb: Long,
        maxMb: Long,
    ): Int = if (maxMb > 0) (usedMb * 100 / maxMb).toInt() else 0

    fun heapWarn(
        usedMb: Long,
        maxMb: Long,
    ): Boolean = heapRatio(usedMb, maxMb) >= HEAP_WARN_PERCENT

    fun heapDetail(
        usedMb: Long,
        maxMb: Long,
    ): String = "已用 ${usedMb}MB / 上限 ${maxMb}MB（${heapRatio(usedMb, maxMb)}%）"

    fun storageFreeLevel(usableMb: Long): SelfCheckLevel =
        if (usableMb < 0 || usableMb < STORAGE_WARN_MB) SelfCheckLevel.Warn else SelfCheckLevel.Pass

    fun storageFreeText(usableMb: Long): String =
        when {
            usableMb < 0 -> "无法读取"
            usableMb >= STORAGE_GB_THRESHOLD_MB -> String.format("%.1f GB", usableMb / 1024.0)
            else -> "${usableMb}MB"
        }

    fun storageFreeDetail(usableMb: Long): String {
        val text = storageFreeText(usableMb)
        return if (usableMb in 0 until STORAGE_WARN_MB) "$text · 空间不足，缓存与下载可能失败" else text
    }

    fun duration(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
    }

    fun playbackPosition(
        hasSong: Boolean,
        playing: Boolean,
        positionMs: Long,
        durationMs: Long,
    ): String =
        when {
            !hasSong -> "空闲"
            playing -> "播放中 ${duration(positionMs)} / ${duration(durationMs)}"
            else -> "已暂停"
        }

    fun fileSizeLabel(bytes: Long): String =
        if (bytes < 1024 * 1024) {
            "${(bytes + 1023) / 1024} KB"
        } else {
            String.format("%.1f MB", bytes / 1024.0 / 1024.0)
        }

    fun platformAccountDetail(nickname: String?): String = (nickname ?: "已登录") + " · 凭据已保存"

    fun builtInServiceDetail(
        tx: String?,
        kg: String?,
    ): String = "QQ=" + tx.orEmpty().ifBlank { "?" } + " · 酷狗=" + kg.orEmpty().ifBlank { "?" }

    /** 音源脚本自检：没有启用 → 警告；有缺失 → 失败；否则通过并列出名称。 */
    fun scriptCheck(
        enabledNames: List<String>,
        missingCount: Int,
    ): Verdict =
        when {
            enabledNames.isEmpty() -> {
                Verdict(
                    SelfCheckLevel.Warn,
                    "没有启用的脚本，网易云歌曲回退官方接口；其他平台需要 JS 音源",
                )
            }

            missingCount > 0 -> {
                Verdict(
                    SelfCheckLevel.Fail,
                    "$missingCount 个脚本文件缺失，可在「自检与修复」里修复",
                )
            }

            else -> {
                Verdict(
                    SelfCheckLevel.Pass,
                    "${enabledNames.size} 个已启用 · ${enabledNames.joinToString()}",
                )
            }
        }

    fun lyricSourcesDetail(
        ttml: Boolean,
        kugouKrc: Boolean,
        wordByWord: Boolean,
    ): String = "TTML ${if (ttml) "开" else "关"} · 酷狗 KRC ${if (kugouKrc) "开" else "关"} · 逐字 ${if (wordByWord) "开" else "关"}"
}
