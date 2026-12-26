package com.asmusic.expressive.ui.local

import androidx.compose.runtime.Immutable
import com.asmusic.expressive.ui.port.LocalFolderCrumbUi
import com.asmusic.expressive.ui.port.LocalFolderEntryUi
import com.asmusic.expressive.ui.port.LocalFolderPageUi
import com.asmusic.expressive.ui.port.TrackUi
import java.net.URLEncoder

/** 一首本地歌曲及其所在的存储卷与目录段（不含文件名）。 */
@Immutable
data class LocalFolderTrack(
    val volumeId: String,
    val volumeLabel: String,
    val folderSegments: List<String>,
    val track: TrackUi,
)

/**
 * 本地音乐目录树。只为真实歌曲及其祖先目录建节点，因此没有歌曲后代的目录天然不会出现；
 * 每个节点的计数是子树内全部歌曲数。树构建后只读，可直接在多次目录导航间复用。
 */
class LocalFolderTree private constructor(
    private val volumes: List<Node>,
    private val syntheticRoot: Node,
    private val nodesById: Map<String, Node>,
) {
    private val defaultRoot: Node? =
        when (volumes.size) {
            0 -> null
            1 -> volumes.first()
            else -> syntheticRoot
        }

    fun page(folderId: String?): LocalFolderPageUi {
        if (defaultRoot == null) {
            return LocalFolderPageUi(title = "本地音乐")
        }
        val node =
            if (folderId == null) {
                defaultRoot
            } else {
                nodesById[folderId] ?: defaultRoot
            }
        return LocalFolderPageUi(
            id = node.id,
            title = node.label,
            breadcrumbs = breadcrumbsFor(node),
            folders =
                node.children.values
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
                    .map { child ->
                        LocalFolderEntryUi(id = child.id.orEmpty(), name = child.label, songCount = child.totalCount)
                    },
            tracks = node.tracks.toList(),
            allTracks = node.allTracks,
            totalSongCount = node.totalCount,
        )
    }

    private fun breadcrumbsFor(node: Node): List<LocalFolderCrumbUi> {
        if (node === syntheticRoot) return listOf(LocalFolderCrumbUi(null, syntheticRoot.label))
        val chain = mutableListOf<Node>()
        var cursor: Node? = node
        while (cursor != null && cursor !== syntheticRoot && !cursor.isVolume) {
            chain += cursor
            cursor = cursor.parent
        }
        chain.reverse()
        val volume = cursor?.takeIf { it.isVolume }
        return buildList {
            if (volumes.size <= 1) {
                add(LocalFolderCrumbUi(null, volume?.label ?: node.label))
            } else {
                add(LocalFolderCrumbUi(null, syntheticRoot.label))
                if (volume != null) add(LocalFolderCrumbUi(volume.id, volume.label))
            }
            chain.forEach { add(LocalFolderCrumbUi(it.id, it.label)) }
        }
    }

    companion object {
        fun build(entries: List<LocalFolderTrack>): LocalFolderTree {
            val volumesByKey = linkedMapOf<String, Node>()
            val nodesById = mutableMapOf<String, Node>()
            val syntheticRoot = Node(id = null, label = "本地音乐", isVolume = false, parent = null)

            entries.forEach { entry ->
                val volumeKey = entry.volumeId.trim().ifBlank { "local" }
                val volumeLabel = entry.volumeLabel.trim().ifBlank { volumeKey }
                val volume =
                    volumesByKey.getOrPut(volumeKey) {
                        val volumeId = "v:${encodeSegment(volumeKey)}"
                        Node(
                            id = volumeId,
                            label = volumeLabel,
                            isVolume = true,
                            parent = syntheticRoot,
                        ).also { nodesById[volumeId] = it }
                    }
                var cursor = volume
                entry.folderSegments
                    .asSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { segment ->
                        val existing = cursor.children[segment]
                        val child =
                            existing ?: Node(
                                id = "${cursor.id}/${encodeSegment(segment)}",
                                label = segment,
                                isVolume = false,
                                parent = cursor,
                            ).also {
                                cursor.children[segment] = it
                                nodesById[it.id.orEmpty()] = it
                            }
                        cursor = child
                    }
                cursor.tracks += entry.track
            }

            syntheticRoot.children.putAll(volumesByKey)
            volumesByKey.values.forEach { volume ->
                computeSubtree(volume)
            }
            computeSubtree(syntheticRoot)

            return LocalFolderTree(
                volumes = volumesByKey.values.toList(),
                syntheticRoot = syntheticRoot,
                nodesById = nodesById,
            )
        }

        private fun computeSubtree(node: Node) {
            // 目录内优先按碟号、曲目号排序（来自内嵌标签），没有曲目号的歌曲按标题排在后面。
            node.tracks.sortWith(
                compareBy<TrackUi>(
                    { if (it.trackNo > 0) 0 else 1 },
                    { if (it.discNo > 0) it.discNo else Int.MAX_VALUE },
                    { if (it.trackNo > 0) it.trackNo else Int.MAX_VALUE },
                    { it.title.lowercase() },
                ),
            )
            var count = node.tracks.size
            val ordered = mutableListOf<TrackUi>()
            ordered += node.tracks
            node.children.values
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
                .forEach { child ->
                    computeSubtree(child)
                    count += child.totalCount
                    ordered += child.allTracks
                }
            node.totalCount = count
            node.allTracks = ordered
        }

        private fun encodeSegment(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
    }

    private class Node(
        val id: String?,
        val label: String,
        val isVolume: Boolean,
        val parent: Node?,
    ) {
        val children = linkedMapOf<String, Node>()
        val tracks = mutableListOf<TrackUi>()
        var allTracks: List<TrackUi> = emptyList()
        var totalCount: Int = 0
    }
}
