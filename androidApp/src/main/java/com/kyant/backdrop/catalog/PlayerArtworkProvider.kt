package com.kyant.backdrop.catalog

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.content.FileProvider
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import com.kyant.backdrop.catalog.appstore.music.platformKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/** 供系统媒体会话、通知与文件标签复用的本地封面。 */
data class PlayerArtwork(
    val uri: Uri,
    val bytes: ByteArray,
)

/**
 * 把歌曲封面收敛成本地 JPEG：系统媒体控件、锁屏与通知无法稳定读取远端 / 明文封面 URL，
 * 统一使用 FileProvider content URI + 本地字节，写进 MediaMetadata 的 artworkData / artworkUri。
 *
 * 缓存目录 `cacheDir/artwork/` 与 `res/xml/file_paths.xml` 的 artwork 路径对应，最多保留 40 张。
 */
internal class PlayerArtworkProvider(
    context: Context,
    private val loadImage: suspend (String, Int) -> ImageBitmap?,
    cacheDir: File = File(context.cacheDir, "artwork"),
    private val maxEdge: Int = 512,
    private val maxCachedFiles: Int = 40,
) {
    private val appContext = context.applicationContext
    private val authority = "${appContext.packageName}.fileprovider"
    private val directory = cacheDir

    suspend fun load(song: Song): PlayerArtwork? =
        withContext(Dispatchers.IO) {
            val isLocal = song.platform == MusicPlatform.Local
            val coverUrl =
                if (isLocal) {
                    "embedded:" + song.sourceId
                } else {
                    song.coverUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return@withContext null
                }
            val file = File(directory, "art_${cacheKey(song, coverUrl)}.jpg")
            if (file.isFile && file.length() > 0L) return@withContext toArtwork(file)
            val image =
                if (isLocal) {
                    LocalEmbeddedArtwork.image(appContext, song.sourceId, maxEdge)
                } else {
                    runCatching { loadImage(coverUrl, maxEdge) }.getOrNull()
                }
                    ?: return@withContext null
            val source = image.asAndroidBitmap()
            val scaled = scaleDown(source, maxEdge)
            if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) return@withContext null
            val temp = File(directory, "${file.name}.tmp")
            val written =
                runCatching {
                    FileOutputStream(temp).use { out ->
                        require(scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)) { "封面编码失败" }
                        out.fd.sync()
                    }
                }.isSuccess
            if (scaled !== source) scaled.recycle()
            if (!written) {
                temp.delete()
                return@withContext null
            }
            if (file.exists()) file.delete()
            if (!temp.renameTo(file)) {
                temp.delete()
                return@withContext null
            }
            trimCache()
            toArtwork(file)
        }

    private fun toArtwork(file: File): PlayerArtwork? =
        runCatching {
            val uri = FileProvider.getUriForFile(appContext, authority, file)
            PlayerArtwork(uri = uri, bytes = file.readBytes())
        }.getOrNull()

    private fun cacheKey(
        song: Song,
        coverUrl: String,
    ): String {
        val digest =
            MessageDigest
                .getInstance("SHA-256")
                .digest("${song.platformKey}|$coverUrl|${song.sizeBytes}|${song.localFileModifiedMs}".toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }

    private fun scaleDown(
        source: Bitmap,
        edge: Int,
    ): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= edge || longest <= 0) return source
        val ratio = edge.toFloat() / longest
        val width = (source.width * ratio).toInt().coerceAtLeast(1)
        val height = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, width, height, true)
    }

    private fun trimCache() {
        val files = directory.listFiles { file -> file.isFile && file.name.startsWith("art_") } ?: return
        if (files.size <= maxCachedFiles) return
        files
            .sortedByDescending { it.lastModified() }
            .drop(maxCachedFiles)
            .forEach { runCatching { it.delete() } }
    }
}
