package com.kyant.backdrop.catalog

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import com.kyant.backdrop.catalog.appstore.music.RemoteLimits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * 封面 / 头像图片加载与封面取色。
 *
 * 从 [MusicBridgeImpl.image] / [MusicBridgeImpl.coverPalette] 抽出：
 * - 同一张图（按 `url@maxEdge` 去重）并发请求合并成一个协程，避免列表多行共用一张封面时
 *   重复下载与重复解码；请求结束立即清理 inflight 表，后续请求走缓存；
 * - `maxEdge` 必须透传给缓存，否则列表行请求小尺寸也会落回大尺寸副本；
 * - 磁盘缓存的图片按 [RemoteLimits.IMAGE_DISK_EDGE] 尺寸落盘；
 * - 取色失败（封面加载异常）返回 null，不影响调用方。
 */
internal class ImageRepository(
    private val scope: CoroutineScope,
    private val readCache: suspend (String, Int) -> ImageBitmap?,
    private val writeCache: suspend (String, ImageBitmap) -> ImageBitmap,
    private val fetchRemote: suspend (String, Int) -> ImageBitmap?,
    private val toBitmap: (ImageBitmap) -> Bitmap = { it.asAndroidBitmap() },
    private val extractPalette: (Bitmap, Int) -> List<Int> = { bitmap, count -> CoverPalette.extract(bitmap, count) },
    private val diskEdge: Int = RemoteLimits.IMAGE_DISK_EDGE,
) {
    private val inflight = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()

    suspend fun image(
        url: String,
        maxEdge: Int,
    ): ImageBitmap? {
        val normalized = normalizeRemoteImageUrl(url)
        val key = "$normalized@$maxEdge"
        inflight[key]?.let { return it.await() }
        val job = scope.async(start = CoroutineStart.LAZY) { loadImage(normalized, maxEdge) }
        val existing = inflight.putIfAbsent(key, job)
        if (existing != null) {
            job.cancel()
            return existing.await()
        }
        job.start()
        return try {
            job.await()
        } finally {
            inflight.remove(key, job)
        }
    }

    private suspend fun loadImage(
        url: String,
        maxEdge: Int,
    ): ImageBitmap? =
        withContext(Dispatchers.IO) {
            // maxEdge 必须透传：否则列表行请求 128/256 px 也会走 512 的默认档，
            // 内存里全是同一张图的大尺寸副本。
            readCache(url, maxEdge)?.let { return@withContext it }
            val bitmap = fetchRemote(url, diskEdge) ?: return@withContext null
            writeCache(url, bitmap)
        }

    suspend fun coverPalette(url: String): List<Int>? =
        withContext(Dispatchers.IO) {
            val bitmap =
                runCatching { image(url, DEFAULT_EDGE) }.getOrNull()?.let(toBitmap)
                    ?: return@withContext null
            extractPalette(bitmap, PALETTE_COLORS)
        }

    private companion object {
        const val DEFAULT_EDGE = 512
        const val PALETTE_COLORS = 4
    }
}
