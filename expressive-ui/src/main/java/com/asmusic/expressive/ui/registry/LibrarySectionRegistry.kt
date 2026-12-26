package com.asmusic.expressive.ui.registry

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.port.LocalFolderPageUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi

/** 音乐库分区的不可变描述；[order] 越小越靠前。 */
@Immutable
data class LibrarySectionSpec(
    val id: String,
    val label: String,
    val order: Int = 0,
)

/** 音乐库分区渲染时可见的数据快照，由 `LibraryScreen` 加载后传入。 */
@Immutable
data class LibrarySectionData(
    val playlists: List<PlaylistUi> = emptyList(),
    val liked: List<TrackUi> = emptyList(),
    val recent: List<TrackUi> = emptyList(),
    val localPlaylists: List<PlaylistUi> = emptyList(),
    val localTracks: List<TrackUi> = emptyList(),
    /** 本地分区入口页：已按有歌目录路径整理，不再直接展示扁平歌曲列表。 */
    val localRoot: LocalFolderPageUi = LocalFolderPageUi(),
    val downloaded: List<TrackUi> = emptyList(),
    val hasPermission: Boolean = false,
)

/** 分区渲染上下文：控制器、页面状态、已加载数据、当前网格列数与扩展注册表。 */
@Stable
class LibrarySectionScope(
    val controller: AppController,
    val state: AppUiState,
    val data: LibrarySectionData,
    val columns: Int,
    val registries: ExpressiveRegistries,
)

/** 分区内容以 `LazyListScope` 扩展的形式追加条目，复用音乐库外层 `LazyColumn` 的滚动与懒加载。 */
typealias LibrarySectionContent = LazyListScope.(LibrarySectionScope) -> Unit

/**
 * 音乐库分区注册表：分区标签与内容都由贡献者注册，`LibraryScreen` 只负责渲染标签行与当前分区内容。
 * 新增分区时只注册描述与内容，不修改音乐库页面结构。
 */
@Stable
class LibrarySectionRegistry {
    private class Entry(
        val spec: LibrarySectionSpec,
        val content: LibrarySectionContent,
    )

    private val entries = linkedMapOf<String, Entry>()

    fun register(
        spec: LibrarySectionSpec,
        content: LibrarySectionContent,
    ): LibrarySectionRegistry =
        apply {
            entries[spec.id] = Entry(spec, content)
        }

    fun specs(): List<LibrarySectionSpec> =
        entries.values
            .map { it.spec }
            .sortedWith(compareBy<LibrarySectionSpec> { it.order }.thenBy { it.id })

    fun contentFor(sectionId: String): LibrarySectionContent? = entries[sectionId]?.content
}
