package com.kyant.backdrop.catalog

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.kyant.backdrop.catalog.appstore.music.BoundedIo
import com.kyant.backdrop.catalog.appstore.music.RemoteLimits
import okhttp3.ResponseBody

/** Bounded response read for OkHttp bodies; rejects oversized Content-Length and chunks. */
internal fun ResponseBody.readBoundedBytes(maxBytes: Long): ByteArray? {
    if (contentLength() > maxBytes) return null
    return byteStream().use { BoundedIo.readBounded(it, maxBytes) }
}

internal fun ResponseBody.readBoundedText(maxBytes: Long): String? = readBoundedBytes(maxBytes)?.toString(Charsets.UTF_8)

/**
 * 网易云歌单/评论/歌手等接口仍会返回 http:// 图片地址，而 App 禁止全局明文流量。
 * 各音乐平台图片 CDN 都支持 HTTPS，加载前统一升级协议，避免封面、头像被拦截。
 */
internal fun normalizeRemoteImageUrl(url: String): String {
    val trimmed = url.trim()
    return if (trimmed.startsWith("http://", ignoreCase = true)) {
        "https://" + trimmed.substring("http://".length)
    } else {
        trimmed
    }
}

/** Decodes remote image bytes with dimension checks and power-of-two downsampling. */
internal object RemoteImageDecoder {
    fun decode(
        bytes: ByteArray?,
        maxEdge: Int,
    ): ImageBitmap? {
        if (bytes == null || bytes.isEmpty() || bytes.size > RemoteLimits.MAX_IMAGE_BYTES) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) }.getOrNull()
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (!RemoteLimits.isAcceptableDimensions(width, height)) return null
        val opts =
            BitmapFactory.Options().apply {
                inSampleSize = RemoteLimits.sampleSizeFor(width, height, maxEdge)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
        return runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
        }.getOrNull()
    }
}
