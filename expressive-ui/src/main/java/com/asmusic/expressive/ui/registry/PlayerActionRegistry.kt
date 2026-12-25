package com.asmusic.expressive.ui.registry

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.port.TrackUi

/**
 * 播放页工具栏的上下文：当前歌曲、能力/状态信息以及页面级弹层回调。
 * 动作显隐只由这里的状态决定，工具栏与注册表都不识别具体平台枚举。
 */
class PlayerActionContext(
    val track: TrackUi,
    val downloaded: Boolean = track.downloaded,
    val hasLyrics: Boolean = false,
    val lyricsMessage: String? = null,
    val currentLyricText: () -> String? = { null },
    val currentLyricTranslation: () -> String? = { null },
    val onOpenComments: () -> Unit = {},
    val onOpenLyrics: () -> Unit = {},
)

/**
 * 播放页动作的不可变描述；[id] 同时是动作唯一标识。
 * 新增动作只需注册 [PlayerActionProvider]，无需修改通用工具栏的行结构。
 */
data class PlayerActionSpec(
    val id: String,
    val icon: ImageVector,
    val label: String,
    val priority: Int = 0,
    val isVisible: Boolean = true,
    val onClick: () -> Unit = {},
    val contentDescription: String? = null,
    val iconOffsetY: Dp = 0.dp,
    val tintAlpha: Float = 1f,
)

/** 播放页动作贡献者：只声明当前上下文可用的动作，不负责渲染。 */
fun interface PlayerActionProvider {
    fun actions(context: PlayerActionContext): List<PlayerActionSpec>
}

/**
 * 播放页动作注册表：工具栏只读取 [visibleActionsFor] 并按优先级顺序渲染；
 * 同一动作 id 保留 priority 更高的一项，结果按 priority 降序、id 升序排列。
 */
class PlayerActionRegistry {
    private val providers = mutableListOf<PlayerActionProvider>()

    fun register(provider: PlayerActionProvider): PlayerActionRegistry = apply { providers += provider }

    fun actionsFor(context: PlayerActionContext): List<PlayerActionSpec> {
        val merged = LinkedHashMap<String, PlayerActionSpec>()
        providers.forEach { provider ->
            provider.actions(context).forEach { spec ->
                if (spec.id.isBlank() || spec.label.isBlank()) return@forEach
                val existing = merged[spec.id]
                if (existing == null || spec.priority > existing.priority) merged[spec.id] = spec
            }
        }
        return merged.values.sortedWith(
            compareByDescending<PlayerActionSpec> { it.priority }.thenBy { it.id },
        )
    }

    fun visibleActionsFor(context: PlayerActionContext): List<PlayerActionSpec> = actionsFor(context).filter { it.isVisible }
}
