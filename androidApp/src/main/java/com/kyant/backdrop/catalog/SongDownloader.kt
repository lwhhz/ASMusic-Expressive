package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex

/**
 * 批量下载编排。
 *
 * 从 [MusicBridgeImpl.downloadSongs] 抽出：
 * - 过滤本地歌曲并按 platformKey 去重（[DownloadPolicy.batch]）；空批提示「所选歌曲已在本机」；
 * - Android 9 及以下需要存储权限：未授权时先申请，拒绝 / 无法申请分别提示；
 * - 已在下载队列里的歌曲跳过；全部重复时提示「所选歌曲已在下载队列中」；
 * - 排队后异步串行执行（内部 Mutex 保证多批不并发）：已存在则跳过，取不到 URL 记为失败，
 *   单首异常只记录不中断，取消异常照常向上传播；每个成功 / 跳过的歌曲写回已下载标记；
 * - 结束后按 [DownloadPolicy.summary] 提示统计，并无论成败都把本批移出下载队列。
 *
 * 权限、队列集合、本地存储、取流、下载、状态写回、提示与异步执行都通过构造参数注入。
 */
internal class SongDownloader(
    private val legacyStorageDenied: () -> Boolean,
    private val requestLegacyStoragePermission: (onResult: (Boolean?) -> Unit) -> Unit,
    private val tryEnqueue: (String) -> Boolean,
    private val dequeue: (String) -> Unit,
    private val isAlreadyStored: suspend (Song) -> Boolean,
    private val resolveUrl: suspend (Song, String?) -> String?,
    private val download: suspend (Song, String) -> Unit,
    private val markDownloaded: (Song) -> Unit,
    /** 下载完成后的旁路任务（如在线歌词预取），失败不影响下载结果。 */
    private val onDownloaded: (Song) -> Unit = {},
    private val notify: (String) -> Unit,
    private val runAsync: (suspend () -> Unit) -> Unit,
    private val reportFailure: (Throwable) -> Unit,
) {
    private val mutex = Mutex()

    fun enqueue(
        songs: List<Song>,
        qualityLevel: String? = null,
    ) {
        val batch = DownloadPolicy.batch(songs)
        if (batch.isEmpty()) {
            notify("所选歌曲已在本机")
            return
        }
        if (legacyStorageDenied()) {
            requestLegacyStoragePermission { granted ->
                when (granted) {
                    true -> enqueue(batch, qualityLevel)
                    false -> notify("请允许存储权限后再下载")
                    null -> notify("请在应用内开启存储权限后再下载")
                }
            }
            return
        }
        val added = batch.filter { tryEnqueue(it.platformKey) }
        if (added.isEmpty()) {
            notify("所选歌曲已在下载队列中")
            return
        }
        notify("已排队下载 " + added.size + " 首")
        runAsync { runBatch(added, qualityLevel) }
    }

    private suspend fun runBatch(
        added: List<Song>,
        qualityLevel: String?,
    ) {
        var saved = 0
        var skipped = 0
        try {
            mutex.lock()
            try {
                for (song in added) {
                    try {
                        if (isAlreadyStored(song)) {
                            skipped++
                        } else {
                            val url = resolveUrl(song, qualityLevel) ?: continue
                            download(song, url)
                            saved++
                        }
                        markDownloaded(song)
                        runCatching { onDownloaded(song) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        reportFailure(error)
                    }
                }
            } finally {
                mutex.unlock()
            }
            val failed = added.size - saved - skipped
            notify(DownloadPolicy.summary(saved, skipped, failed))
        } finally {
            added.forEach { dequeue(it.platformKey) }
        }
    }
}
