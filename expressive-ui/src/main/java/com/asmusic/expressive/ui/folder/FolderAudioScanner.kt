package com.asmusic.expressive.ui.folder

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.Locale

/** 支持的音频判断：MIME 以 `audio/` 开头，或扩展名在常见音频白名单内。 */
object FolderAudioTypes {
    val extensions: Set<String> =
        setOf("mp3", "flac", "m4a", "aac", "ogg", "oga", "opus", "wav", "amr", "wma", "ape")

    fun extensionOf(displayName: String): String =
        displayName
            .substringAfterLast('.', "")
            .lowercase(Locale.ROOT)

    fun isSupportedExtension(displayName: String): Boolean = extensionOf(displayName) in extensions

    fun isSupportedMime(mimeType: String?): Boolean = mimeType?.lowercase(Locale.ROOT)?.startsWith("audio/") == true

    fun isSupported(document: FolderDocument): Boolean =
        !document.isDirectory && (isSupportedMime(document.mimeType) || isSupportedExtension(document.displayName))
}

/** 扫描上限：防止异常目录树（软链接环、超大目录）卡死或占用过多内存。 */
data class FolderScanLimits(
    val maxDepth: Int = 8,
    val maxEntries: Int = 5000,
    val maxAudioFiles: Int = 2000,
)

/** 文件夹扫描得到的一条音频，保留原文档 URI 用于播放，并附带从文件名推断的展示信息。 */
data class FolderAudioEntry(
    val documentUri: String,
    val displayName: String,
    val relativePath: String,
    val relativeDirectory: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val trackNumber: Int?,
    val parsedTitle: String,
    val parsedArtist: String?,
)

/** 文件夹递归扫描结果与统计。 */
data class FolderScanResult(
    val entries: List<FolderAudioEntry>,
    val visitedDirectories: Int,
    val skippedNonAudio: Int,
    val skippedUnreadable: Int,
    val truncated: Boolean,
)

/**
 * 递归扫描文档树：过滤支持的音频、跳过非音频与不可读目录，
 * 结果按「相对目录自然序 → 曲目号 → 文件名自然序」确定初始顺序。
 */
class FolderAudioScanner(
    private val reader: FolderTreeReader,
    private val limits: FolderScanLimits = FolderScanLimits(),
) {
    private data class PendingDirectory(
        val documentId: String?,
        val relativePath: String,
        val depth: Int,
    )

    suspend fun scan(treeUri: String): FolderScanResult {
        val entries = ArrayList<FolderAudioEntry>()
        val queue = ArrayDeque<PendingDirectory>()
        queue += PendingDirectory(documentId = null, relativePath = "", depth = 0)
        var visitedDirectories = 0
        var skippedNonAudio = 0
        var skippedUnreadable = 0
        var listedEntries = 0
        var truncated = false

        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            if (entries.size >= limits.maxAudioFiles || listedEntries >= limits.maxEntries) {
                truncated = true
                break
            }
            val directory = queue.removeFirst()
            val children =
                try {
                    reader.listChildren(treeUri, directory.documentId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    skippedUnreadable++
                    continue
                }
            visitedDirectories++
            for (document in children) {
                if (listedEntries >= limits.maxEntries) {
                    truncated = true
                    break
                }
                listedEntries++
                val relativePath =
                    if (directory.relativePath.isEmpty()) {
                        document.displayName
                    } else {
                        "${directory.relativePath}/${document.displayName}"
                    }
                when {
                    document.isDirectory -> {
                        if (directory.depth >= limits.maxDepth) {
                            truncated = true
                        } else {
                            queue +=
                                PendingDirectory(
                                    documentId = document.documentId,
                                    relativePath = relativePath,
                                    depth = directory.depth + 1,
                                )
                        }
                    }

                    FolderAudioTypes.isSupported(document) -> {
                        if (entries.size >= limits.maxAudioFiles) {
                            truncated = true
                            break
                        }
                        val parsed = TrackFileNameParser.parse(document.displayName)
                        entries +=
                            FolderAudioEntry(
                                documentUri = document.documentUri,
                                displayName = document.displayName,
                                relativePath = relativePath,
                                relativeDirectory = directory.relativePath,
                                sizeBytes = document.sizeBytes,
                                lastModified = document.lastModified,
                                trackNumber = parsed.trackNumber,
                                parsedTitle = parsed.title,
                                parsedArtist = parsed.artist,
                            )
                    }

                    else -> {
                        skippedNonAudio++
                    }
                }
            }
        }
        entries.sortWith(entryOrder)
        return FolderScanResult(
            entries = entries,
            visitedDirectories = visitedDirectories,
            skippedNonAudio = skippedNonAudio,
            skippedUnreadable = skippedUnreadable,
            truncated = truncated,
        )
    }

    private companion object {
        val entryOrder =
            Comparator<FolderAudioEntry> { a, b ->
                val byDirectory = NaturalOrder.compare(a.relativeDirectory, b.relativeDirectory)
                if (byDirectory != 0) return@Comparator byDirectory
                val trackA = a.trackNumber ?: Int.MAX_VALUE
                val trackB = b.trackNumber ?: Int.MAX_VALUE
                if (trackA != trackB) return@Comparator trackA.compareTo(trackB)
                val byName = NaturalOrder.compare(a.displayName, b.displayName)
                if (byName != 0) return@Comparator byName
                a.documentUri.compareTo(b.documentUri)
            }
    }
}

/** 自然排序：连续数字按数值比较（2 < 10），字母不区分大小写，其余按码点稳定比较。 */
internal object NaturalOrder : Comparator<String> {
    override fun compare(
        a: String,
        b: String,
    ): Int = compareNatural(a, b)

    fun compareNatural(
        a: String,
        b: String,
    ): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val charA = a[i]
            val charB = b[j]
            if (charA.isDigit() && charB.isDigit()) {
                var endA = i
                while (endA < a.length && a[endA].isDigit()) endA++
                var endB = j
                while (endB < b.length && b[endB].isDigit()) endB++
                val digitsA = a.substring(i, endA).trimStart('0')
                val digitsB = b.substring(j, endB).trimStart('0')
                val byLength = digitsA.length.compareTo(digitsB.length)
                if (byLength != 0) return byLength
                val byValue = digitsA.compareTo(digitsB)
                if (byValue != 0) return byValue
                i = endA
                j = endB
            } else {
                val lowerA = charA.lowercaseChar()
                val lowerB = charB.lowercaseChar()
                if (lowerA != lowerB) return lowerA.compareTo(lowerB)
                i++
                j++
            }
        }
        val remaining = (a.length - i).compareTo(b.length - j)
        if (remaining != 0) return remaining
        return a.compareTo(b)
    }
}
