package com.kyant.backdrop.catalog.tags

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File

/** JNI 入口：由 `libtaglib_bridge.so` 内的 TagLib 只读解析。仅可安全用于流式 fd。 */
internal object TagLibNative {
    @Volatile private var loaded = false

    private fun ensureLoaded(): Boolean {
        if (loaded) return true
        return try {
            System.loadLibrary("taglib_bridge")
            loaded = true
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun readTags(
        fd: Int,
        includeLyrics: Boolean,
    ): String? = if (ensureLoaded()) runCatching { nativeReadTags(fd, includeLyrics) }.getOrNull() else null

    fun readArtwork(
        fd: Int,
        maxBytes: Int,
    ): ByteArray? = if (ensureLoaded()) runCatching { nativeReadArtwork(fd, maxBytes) }.getOrNull() else null

    private external fun nativeReadTags(
        fd: Int,
        includeLyrics: Boolean,
    ): String?

    private external fun nativeReadArtwork(
        fd: Int,
        maxBytes: Int,
    ): ByteArray?
}

/**
 * 只读本地标签读取接口：从 `content://` 或 `file://` 的文件描述符流式读取，不复制原文件、
 * 不依赖真实路径；TagLib 不支持或解析失败时返回 null，由调用方逐字段回退。
 */
internal interface LocalTagReader {
    fun read(
        uri: String,
        includeLyrics: Boolean = false,
    ): LocalTagData?

    fun readArtwork(
        uri: String,
        maxBytes: Int,
    ): ByteArray?
}

internal class AndroidLocalTagReader(
    context: Context,
) : LocalTagReader {
    private val app = context.applicationContext
    private val resolver = app.contentResolver

    override fun read(
        uri: String,
        includeLyrics: Boolean,
    ): LocalTagData? = withFd(uri) { fd -> TagLibNative.readTags(fd, includeLyrics)?.let(LocalTagData::parse) }

    override fun readArtwork(
        uri: String,
        maxBytes: Int,
    ): ByteArray? = withFd(uri) { fd -> TagLibNative.readArtwork(fd, maxBytes) }

    private inline fun <T> withFd(
        uri: String,
        block: (Int) -> T?,
    ): T? {
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return null
        return try {
            when (parsed.scheme?.lowercase()) {
                "content" -> {
                    resolver.openFileDescriptor(parsed, "r")?.use { pfd -> block(pfd.fd) }
                }

                "file" -> {
                    val path = parsed.path ?: return null
                    ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        block(pfd.fd)
                    }
                }

                else -> {
                    null
                }
            }
        } catch (_: Throwable) {
            null
        }
    }
}
