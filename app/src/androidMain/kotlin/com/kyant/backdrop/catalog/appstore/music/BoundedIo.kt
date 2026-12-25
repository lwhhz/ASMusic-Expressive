package com.kyant.backdrop.catalog.appstore.music

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection

/** Streams a response while enforcing a hard byte cap; returns null as soon as it is exceeded. */
object BoundedIo {
    fun readBounded(
        input: InputStream,
        maxBytes: Long,
    ): ByteArray? {
        if (maxBytes <= 0L) return null
        val out = ByteArrayOutputStream(minOf(maxBytes, 64L * 1024L).toInt().coerceAtLeast(64))
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    fun declaredLengthExceeds(
        connection: HttpURLConnection,
        maxBytes: Long,
    ): Boolean {
        val raw = connection.getHeaderField("Content-Length")?.trim() ?: return false
        val length = raw.toLongOrNull() ?: return false
        return length > maxBytes
    }
}
