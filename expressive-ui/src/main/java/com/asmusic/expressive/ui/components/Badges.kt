package com.asmusic.expressive.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.registry.BadgeSpec
import com.asmusic.expressive.ui.registry.BadgeTone

/**
 * 通用标签渲染：只读取 [BadgeSpec] 的文本、色调与读屏语义，不识别平台、歌单来源或任务类型。
 *
 * 标签不参与点击；容器用 [clearAndSetSemantics] 只朗读 [BadgeSpec.contentDescription]，
 * 避免读屏把标签文本重复读两遍。颜色来自 `MaterialTheme.colorScheme` 语义角色，
 * 浅色 / 深色 / 动态取色下都由主题兜底对比度。
 */
@Composable
fun ExpressiveBadge(
    spec: BadgeSpec,
    modifier: Modifier = Modifier,
) {
    val (container, content) = badgeColors(spec.tone)
    Surface(
        modifier = modifier.clearAndSetSemantics { contentDescription = spec.contentDescription },
        shape = MaterialTheme.shapes.small,
        color = container,
        contentColor = content,
        tonalElevation = 0.dp,
    ) {
        Text(
            text = spec.text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

/** 一组标签的通用容器：空间不足或大字号时自动换行，不裁切。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpressiveBadgeRow(
    specs: List<BadgeSpec>,
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(4.dp),
) {
    if (specs.isEmpty()) return
    FlowRow(
        modifier = modifier,
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        specs.forEach { spec -> ExpressiveBadge(spec) }
    }
}

@Composable
private fun badgeColors(tone: BadgeTone): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (tone) {
        BadgeTone.Neutral -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
        BadgeTone.Accent -> scheme.secondaryContainer to scheme.onSecondaryContainer
        BadgeTone.Source -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        BadgeTone.Status -> scheme.primaryContainer to scheme.onPrimaryContainer
    }
}
