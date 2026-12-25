package com.asmusic.expressive.ui.registry

import androidx.compose.runtime.Immutable

/** 标签上下文属性：用于让来源贡献者区分歌曲、专辑等展示场景的读屏文案。 */
const val BADGE_ATTR_SUBJECT_KIND = "subjectKind"

internal const val BADGE_SUBJECT_TRACK = "track"

/**
 * 标签的语义色调。由通用 badge 组件映射到 `MaterialTheme.colorScheme` 角色，
 * 业务层只声明语义，不直接写颜色。
 */
enum class BadgeTone {
    /** 中性辅助信息。 */
    Neutral,

    /** 品牌/强调信息，例如本地歌单的「本地」标识。 */
    Accent,

    /** 来源平台归属。 */
    Source,

    /** 临时状态，例如「适配中 / 已适配」。 */
    Status,
}

/**
 * 可渲染标签的不可变描述。共享界面只渲染 [BadgeSpec]，不知道它来自平台、本地歌单还是任务状态。
 */
@Immutable
data class BadgeSpec(
    val id: String,
    val text: String,
    val tone: BadgeTone = BadgeTone.Neutral,
    val contentDescription: String = text,
    val priority: Int = 0,
)

/** 请求标签时传入的通用描述，不含具体业务枚举。 */
@Immutable
data class BadgeSubject(
    val key: String,
    val platformId: String = "",
    val platformLabel: String = "",
    val sourceLabels: List<String> = emptyList(),
    val isLocal: Boolean = false,
    val attributes: Map<String, String> = emptyMap(),
)

/** 标签贡献者：根据 [BadgeSubject] 返回它负责的标签，不负责渲染。 */
fun interface BadgeProvider {
    fun badges(subject: BadgeSubject): List<BadgeSpec>
}

/**
 * 标签注册表：新增来源、本地或状态标签时只注册新的 [BadgeProvider]，
 * 不修改通用 badge 组件或页面壳层。
 *
 * 同一 [BadgeSpec.id] 被多个贡献者声明时保留 priority 更高的一项；结果按 priority 降序、id 升序排列。
 */
class BadgeRegistry(
    initial: List<BadgeProvider> = emptyList(),
) {
    private val providers = mutableListOf<BadgeProvider>().apply { addAll(initial) }

    fun register(provider: BadgeProvider): BadgeRegistry = apply { providers += provider }

    fun badgesFor(subject: BadgeSubject): List<BadgeSpec> {
        val merged = LinkedHashMap<String, BadgeSpec>()
        providers.forEach { provider ->
            provider.badges(subject).forEach { spec ->
                if (spec.id.isBlank() || spec.text.isBlank()) return@forEach
                val existing = merged[spec.id]
                if (existing == null || spec.priority > existing.priority) merged[spec.id] = spec
            }
        }
        return merged.values.sortedWith(
            compareByDescending<BadgeSpec> { it.priority }.thenBy { it.id },
        )
    }
}
