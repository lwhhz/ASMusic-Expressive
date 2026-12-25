package com.asmusic.expressive.ui.registry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppUiState

/** 音乐库分区的不可变描述；[order] 越小越靠前。 */
@Immutable
data class LibrarySectionSpec(
    val id: String,
    val label: String,
    val order: Int = 0,
)

/**
 * 音乐库分区注册表：分区标签与内容都由贡献者注册，`LibraryScreen` 只负责渲染标签行与当前分区内容。
 * 新增分区时只注册描述与内容，不修改音乐库页面结构。
 */
@Stable
class LibrarySectionRegistry {
    private class Entry(
        val spec: LibrarySectionSpec,
        val content: @Composable (AppController, AppUiState) -> Unit,
    )

    private val entries = mutableListOf<Entry>()

    fun register(
        spec: LibrarySectionSpec,
        content: @Composable (AppController, AppUiState) -> Unit,
    ): LibrarySectionRegistry =
        apply {
            entries.removeAll { it.spec.id == spec.id }
            entries += Entry(spec, content)
        }

    fun specs(): List<LibrarySectionSpec> =
        entries
            .map { it.spec }
            .sortedWith(compareBy<LibrarySectionSpec> { it.order }.thenBy { it.id })

    /** 渲染 [sectionId] 对应的分区内容；没有注册时返回 false，由调用方决定兜底。 */
    @Composable
    fun SectionContent(
        sectionId: String,
        controller: AppController,
        state: AppUiState,
    ): Boolean {
        val entry = entries.firstOrNull { it.spec.id == sectionId } ?: return false
        entry.content(controller, state)
        return true
    }
}
