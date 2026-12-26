package com.kyant.backdrop.catalog

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** Reads an audio file's embedded artwork without changing the MediaStore scan cost. */
internal object LocalEmbeddedArtwork {
    fun image(
        context: Context,
        sourceUri: String,
        maxEdge: Int,
    ): ImageBitmap? {
        val bytes = embeddedPicture(context, sourceUri) ?: return null
        val bitmap = scaledBitmap(bytes, maxEdge) ?: return null
        return bitmap.asImageBitmap()
    }

    fun embeddedPicture(
        context: Context,
        sourceUri: String,
    ): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(sourceUri))
            retriever.embeddedPicture?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun scaledBitmap(
        bytes: ByteArray,
        maxEdge: Int,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
            },
        )
    }

    private fun sampleSize(
        width: Int,
        height: Int,
        maxEdge: Int,
    ): Int {
        val target = maxEdge.coerceAtLeast(1)
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= target) sample *= 2
        return sample
    }
}
