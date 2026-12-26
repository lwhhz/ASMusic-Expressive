package com.asmusic.expressive.ui.registry

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.asmusic.expressive.ui.port.TrackUi

/**
 * 歌曲「更多」动作的上下文：歌曲本身、当前所在本地歌单（不在本地歌单详情时为 null），
 * 以及本地歌单内的完整歌曲顺序（用于判断上移 / 下移是否可用）。
 */
@Immutable
data class TrackActionContext(
    val track: TrackUi,
    val localPlaylistId: String? = null,
    val orderedTrackKeys: List<String> = emptyList(),
    /** 当前所在且可编辑的本人创建的网易云歌单 id；其歌曲顺序与本地歌单独立。 */
    val onlinePlaylistId: Long? = null,
)

/** 歌曲动作的不可变描述；[id] 同时是语义动作 id，用于绑定处理器。 */
@Immutable
data class TrackActionSpec(
    val id: String,
    val label: String,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val priority: Int = 0,
    val contentDescription: String? = null,
)

/** 歌曲动作贡献者：只声明当前上下文可用的动作，不负责渲染或执行。 */
fun interface TrackActionProvider {
    fun actions(context: TrackActionContext): List<TrackActionSpec>
}

/**
 * 歌曲动作注册表：`TrackRow` 与各列表页只读取 [actionsFor] 并在点击时调用 [perform]；
 * 新增歌曲操作时注册 [TrackActionProvider] 与对应处理器即可。
 *
 * 同一动作 id 保留 priority 更高的一项；结果按 priority 降序、id 升序排列。
 */
class TrackActionRegistry {
    private val providers = mutableListOf<TrackActionProvider>()
    private val handlers = mutableMapOf<String, (TrackActionContext) -> Unit>()

    fun register(provider: TrackActionProvider): TrackActionRegistry = apply { providers += provider }

    fun registerHandler(
        actionId: String,
        handler: (TrackActionContext) -> Unit,
    ): TrackActionRegistry = apply { handlers[actionId] = handler }

    fun actionsFor(context: TrackActionContext): List<TrackActionSpec> {
        val merged = LinkedHashMap<String, TrackActionSpec>()
        providers.forEach { provider ->
            provider.actions(context).forEach { spec ->
                if (spec.id.isBlank() || spec.label.isBlank()) return@forEach
                val existing = merged[spec.id]
                if (existing == null || spec.priority > existing.priority) merged[spec.id] = spec
            }
        }
        return merged.values.sortedWith(compareByDescending<TrackActionSpec> { it.priority }.thenBy { it.id })
    }

    /** 执行已注册且可用的动作；动作未声明、被禁用或没有处理器时返回 false。 */
    fun perform(
        actionId: String,
        context: TrackActionContext,
    ): Boolean {
        val spec = actionsFor(context).firstOrNull { it.id == actionId } ?: return false
        if (!spec.enabled) return false
        val handler = handlers[actionId] ?: return false
        handler(context)
        return true
    }
}
