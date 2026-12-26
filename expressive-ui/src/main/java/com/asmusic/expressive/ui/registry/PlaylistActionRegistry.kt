package com.asmusic.expressive.ui.registry

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 歌单管理动作的目标描述。
 *
 * [originId] 与 [capabilities] 由来源能力贡献者填写，动作提供者据此决定显隐与可用性，
 * 通用界面与动作渲染不判断歌单来源枚举。
 */
@Immutable
data class PlaylistActionTarget(
    val playlistId: String,
    val title: String,
    /** 歌单稳定 key（本地 / 在线统一），用于跨页面偏好（如自定义封面形状）。 */
    val stableKey: String = "",
    val originId: String = "",
    val capabilities: Set<String> = emptySet(),
    val isLocal: Boolean = false,
    /** 在同类可排序歌单中的位置；-1 表示未知或不可排序。 */
    val orderIndex: Int = -1,
    /** 同类可排序歌单总数；0 表示未知。 */
    val orderCount: Int = 0,
    /** 在线歌单当前账号是否已收藏（订阅）；由详情云端状态刷新后回填。 */
    val subscribed: Boolean = false,
)

/** 歌单管理动作的不可变描述；需要二次确认时由 [confirmationMessage] 提供确认文案。 */
@Immutable
data class PlaylistActionSpec(
    val id: String,
    val label: String,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val priority: Int = 0,
    val confirmationMessage: String? = null,
    /** 二次确认弹窗的主按钮文案；留空时使用 [label]。 */
    val confirmationConfirmLabel: String = "",
    val contentDescription: String? = null,
)

/** 歌单动作贡献者：重命名、删除、重扫、重匹配等由能力描述决定是否返回。 */
fun interface PlaylistActionProvider {
    fun actions(target: PlaylistActionTarget): List<PlaylistActionSpec>
}

/**
 * 歌单管理动作注册表：歌单详情与管理弹层只读取 [actionsFor] 并调用 [perform]，
 * 新动作只注册贡献者与处理器。
 */
class PlaylistActionRegistry {
    private val providers = mutableListOf<PlaylistActionProvider>()
    private val handlers = mutableMapOf<String, (PlaylistActionTarget) -> Unit>()

    fun register(provider: PlaylistActionProvider): PlaylistActionRegistry = apply { providers += provider }

    fun registerHandler(
        actionId: String,
        handler: (PlaylistActionTarget) -> Unit,
    ): PlaylistActionRegistry = apply { handlers[actionId] = handler }

    fun actionsFor(target: PlaylistActionTarget): List<PlaylistActionSpec> {
        val merged = LinkedHashMap<String, PlaylistActionSpec>()
        providers.forEach { provider ->
            provider.actions(target).forEach { spec ->
                if (spec.id.isBlank() || spec.label.isBlank()) return@forEach
                val existing = merged[spec.id]
                if (existing == null || spec.priority > existing.priority) merged[spec.id] = spec
            }
        }
        return merged.values.sortedWith(compareByDescending<PlaylistActionSpec> { it.priority }.thenBy { it.id })
    }

    /** 执行已注册且可用的歌单动作；动作未声明、被禁用或没有处理器时返回 false。 */
    fun perform(
        actionId: String,
        target: PlaylistActionTarget,
    ): Boolean {
        val spec = actionsFor(target).firstOrNull { it.id == actionId } ?: return false
        if (!spec.enabled) return false
        val handler = handlers[actionId] ?: return false
        handler(target)
        return true
    }
}
