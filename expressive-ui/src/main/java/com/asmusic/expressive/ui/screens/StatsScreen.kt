@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.DetailTopBar
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.port.StatRowUi
import com.asmusic.expressive.ui.port.StatsUi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val HOURLY_BAR_STAGGER_MS = 12L
private const val HOURLY_BAR_MIN_RATIO = 0.06f

internal fun hourlyBarTargetRatio(
    value: Int,
    maxValue: Int,
): Float {
    if (value <= 0 || maxValue <= 0) return 0f
    return (value.toFloat() / maxValue).coerceIn(HOURLY_BAR_MIN_RATIO, 1f)
}

@Composable
fun StatsScreen(
    controller: AppController,
    state: AppUiState,
) {
    val load = rememberLoad("stats", state.refreshToken) { controller.ports.accounts.stats() }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title = "收听统计", onBack = controller::back)
        when (val current = load) {
            LoadState.Loading -> {
                LoadingBlock("正在整理收听记录")
            }

            is LoadState.Failure -> {
                ErrorBlock(message = current.message, onRetry = controller::refresh)
            }

            is LoadState.Success -> {
                StatsContent(current.value, state)
            }
        }
    }
}

@Composable
private fun StatsContent(
    stats: StatsUi,
    state: AppUiState,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = AppSpacing.md,
                end = AppSpacing.md,
                top = AppSpacing.sm,
                bottom = AppSpacing.sm + LocalBottomOverlayInset.current,
            ),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
    ) {
        item(key = "metrics") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatMetric("累计播放", stats.totalPlays.toString(), "次", Modifier.weight(1f))
                    StatMetric("今日收听", stats.todayMinutes.toString(), "分钟", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatMetric("本周收听", stats.weekMinutes.toString(), "分钟", Modifier.weight(1f))
                    StatMetric("连续收听", stats.streakDays.toString(), "天", Modifier.weight(1f))
                }
            }
        }
        item(key = "goal") {
            val goal = state.preferences.weekGoalMinutes
            val fraction = if (goal <= 0) 0f else (stats.weekMinutes.toFloat() / goal).coerceIn(0f, 1f)
            ShapedPanel(
                shape = ExpressiveShapes.container("stats-goal"),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("本周目标", style = MaterialTheme.typography.titleMediumEmphasized)
                        Text(
                            "${stats.weekMinutes} / $goal 分钟",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (stats.weekMinutes >= goal) {
                            "已完成本周目标，共超出 ${stats.weekMinutes - goal} 分钟。"
                        } else {
                            "还差 ${(goal - stats.weekMinutes).coerceAtLeast(0)} 分钟完成目标。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item(key = "hourly") {
            val maxValue = stats.hourly.maxOrNull() ?: 0
            ShapedPanel(
                shape = ExpressiveShapes.container("stats-hourly"),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Text("收听时段", style = MaterialTheme.typography.titleMediumEmphasized)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "按一天 24 小时统计播放分布",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    if (maxValue <= 0) {
                        Text(
                            "暂时没有足够的时段数据。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        HourlyBarChart(hourly = stats.hourly, maxValue = maxValue)
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            listOf("0 点", "6 点", "12 点", "18 点", "24 点").forEach { label ->
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (stats.topSongs.isNotEmpty()) {
            item(key = "top-songs") {
                RankCard(title = "最常听的歌曲", rows = stats.topSongs)
            }
        }
        if (stats.topArtists.isNotEmpty()) {
            item(key = "top-artists") {
                RankCard(title = "最常听的歌手", rows = stats.topArtists)
            }
        }
        if (stats.note.isNotBlank()) {
            item(key = "note") {
                Text(
                    stats.note,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = AppSpacing.xs),
                )
            }
        }
        item(key = "bottom-space") { Spacer(Modifier.height(96.dp)) }
    }
}

@Composable
private fun HourlyBarChart(
    hourly: List<Int>,
    maxValue: Int,
) {
    val reduceMotion = LocalReduceMotion.current
    val growth = remember(hourly) { List(hourly.size) { Animatable(if (reduceMotion) 1f else 0f) } }
    LaunchedEffect(hourly, reduceMotion) {
        if (reduceMotion) {
            growth.forEach { it.snapTo(1f) }
            return@LaunchedEffect
        }
        growth.forEach { it.snapTo(0f) }
        coroutineScope {
            growth.forEachIndexed { index, animatable ->
                launch {
                    delay(index * HOURLY_BAR_STAGGER_MS)
                    animatable.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
                    )
                }
            }
        }
    }
    val summary =
        "收听时段柱状图，峰值出现在 " +
            "${hourly.indexOf(maxValue).toString().padStart(2, '0')}:00"
    val barShape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
    val primary = MaterialTheme.colorScheme.primary
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .semantics { contentDescription = summary },
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        hourly.forEachIndexed { index, value ->
            val ratio = if (maxValue <= 0) 0f else value.toFloat() / maxValue
            val targetHeight = hourlyBarTargetRatio(value, maxValue)
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(targetHeight)
                        .graphicsLayer {
                            scaleY = growth.getOrNull(index)?.value ?: 1f
                            transformOrigin = TransformOrigin(0f, 1f)
                        }.clip(barShape)
                        .background(primary.copy(alpha = if (ratio >= 0.66f) 1f else 0.55f)),
            )
        }
    }
}

@Composable
private fun StatMetric(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
) {
    ShapedPanel(
        modifier = modifier,
        shape = ExpressiveShapes.container("stat-$label"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, style = MaterialTheme.typography.headlineMediumEmphasized, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(4.dp))
                Text(
                    unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun RankCard(
    title: String,
    rows: List<StatRowUi>,
) {
    ShapedPanel(
        shape = ExpressiveShapes.container("stats-$title"),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            Spacer(Modifier.height(8.dp))
            rows.forEachIndexed { index, row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${index + 1}",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = if (index == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(28.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(row.name, style = MaterialTheme.typography.bodyLarge)
                        if (row.subtitle.isNotBlank()) {
                            Text(
                                row.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        "${row.value} 次",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
