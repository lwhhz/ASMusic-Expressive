package com.kyant.backdrop.catalog

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * 歌词海报分享：把渲染好的位图落盘到共享缓存目录，再通过 FileProvider 交给系统分享面板。
 *
 * 从 [MusicBridgeImpl.sharePosterBitmap] 抽出，[launch] 注入便于单测不发真实 Intent。
 */
internal class LyricPosterSharer(
    private val context: Context,
    private val launch: (Intent) -> Unit,
) {
    fun sharePosterBitmap(bitmap: Bitmap) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val file = File(dir, "lyric-poster-${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri =
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                // The system share sheet reads the URI to build its thumbnail: it needs the
                // grant as ClipData as well, otherwise the preview stays a placeholder.
                clipData = ClipData.newRawUri("poster", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        val chooser =
            Intent.createChooser(send, "分享歌词海报").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        launch(chooser)
    }
}
