package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.FolderAudioScanner
import com.asmusic.expressive.ui.folder.FolderScanLimits
import com.asmusic.expressive.ui.folder.FolderScanResult
import com.asmusic.expressive.ui.folder.FolderTreeReader
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal enum class FolderScanStage {
    /** 递归遍历文档树、过滤音频与排序。 */
    SCANNING_FILES,

    /** 逐个音频读取标签并生成歌曲。 */
    READING_TAGS,
}

internal data class FolderScanProgress(
    val stage: FolderScanStage,
    val done: Int,
    val total: Int,
)

internal data class FolderScanOutcome(
    val scan: FolderScanResult,
    val songs: List<Song>,
    val tagFailures: Int,
)

/**
 * 把文件夹扫描纯逻辑、SAF 读取与标签读取串成一次后台扫描：
 * 扫描文件 → 逐个读取标签（失败回退文件名信息）→ 生成 `platform = Local`、
 * `sourceId = 文档 URI` 的歌曲；全程可取消，并通过 [onProgress] 汇报阶段与数量。
 */
internal class FolderPlaylistScanner(
    private val reader: FolderTreeReader,
    private val tagReader: FolderTagReader,
    private val limits: FolderScanLimits = FolderScanLimits(),
    private val onProgress: suspend (FolderScanProgress) -> Unit = {},
) {
    suspend fun scan(treeUri: String): FolderScanOutcome =
        withContext(Dispatchers.IO) {
            onProgress(FolderScanProgress(FolderScanStage.SCANNING_FILES, 0, 0))
            val result = FolderAudioScanner(reader, limits).scan(treeUri)
            val total = result.entries.size
            val songs = ArrayList<Song>(total)
            var tagFailures = 0
            if (total > 0) onProgress(FolderScanProgress(FolderScanStage.READING_TAGS, 0, total))
            result.entries.forEachIndexed { index, entry ->
                currentCoroutineContext().ensureActive()
                val tags = readTags(entry.documentUri)
                if (tags == null) tagFailures++
                songs += FolderTrackMapper.toSong(entry, tags)
                if (total > 0) onProgress(FolderScanProgress(FolderScanStage.READING_TAGS, index + 1, total))
            }
            FolderScanOutcome(scan = result, songs = songs, tagFailures = tagFailures)
        }

    private fun readTags(documentUri: String): FolderTrackTags? =
        try {
            tagReader.read(documentUri)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
}
