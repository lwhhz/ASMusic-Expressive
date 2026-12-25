package com.asmusic.expressive.ui.registry

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.asmusic.expressive.ui.port.PlaylistUi

/** 请求「新建 / 添加歌单」入口时的上下文。 */
@Immutable
data class PlaylistCreationContext(
    val localPlaylists: List<PlaylistUi> = emptyList(),
)

/** 「新建 / 添加歌单」入口的不可变描述。 */
@Immutable
data class PlaylistCreationEntry(
    val id: String,
    val label: String,
    val description: String = "",
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
    val priority: Int = 0,
    val contentDescription: String? = null,
)

/** 歌单创建入口贡献者：手动新建、文件夹、链接导入或未来方式各自注册一项。 */
fun interface PlaylistCreationProvider {
    fun entries(context: PlaylistCreationContext): List<PlaylistCreationEntry>
}

/**
 * 歌单创建入口注册表：选择「新建 / 添加」的弹层只按 [entriesFor] 渲染，
 * 新增创建方式时只注册贡献者与处理器，不修改弹层或音乐库页面。
 */
class PlaylistCreationRegistry {
    private val providers = mutableListOf<PlaylistCreationProvider>()
    private val handlers = mutableMapOf<String, (PlaylistCreationContext) -> Unit>()

    fun register(provider: PlaylistCreationProvider): PlaylistCreationRegistry = apply { providers += provider }

    fun registerHandler(
        entryId: String,
        handler: (PlaylistCreationContext) -> Unit,
    ): PlaylistCreationRegistry = apply { handlers[entryId] = handler }

    fun entriesFor(context: PlaylistCreationContext): List<PlaylistCreationEntry> {
        val merged = LinkedHashMap<String, PlaylistCreationEntry>()
        providers.forEach { provider ->
            provider.entries(context).forEach { entry ->
                if (entry.id.isBlank() || entry.label.isBlank()) return@forEach
                val existing = merged[entry.id]
                if (existing == null || entry.priority > existing.priority) merged[entry.id] = entry
            }
        }
        return merged.values.sortedWith(compareByDescending<PlaylistCreationEntry> { it.priority }.thenBy { it.id })
    }

    /** 执行已注册且可用的创建入口；入口未声明、被禁用或没有处理器时返回 false。 */
    fun perform(
        entryId: String,
        context: PlaylistCreationContext,
    ): Boolean {
        val entry = entriesFor(context).firstOrNull { it.id == entryId } ?: return false
        if (!entry.enabled) return false
        val handler = handlers[entryId] ?: return false
        handler(context)
        return true
    }
}
