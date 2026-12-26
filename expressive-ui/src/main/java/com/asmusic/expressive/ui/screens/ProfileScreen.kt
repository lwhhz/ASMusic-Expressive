@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.CoverArt
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.PageHeaderAction
import com.asmusic.expressive.ui.components.PageTitle
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalAppEntryEpoch
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.design.rememberMorphingRandomChipShape
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.AccountsPort
import com.asmusic.expressive.ui.port.ProfileUi
import com.asmusic.expressive.ui.port.StatsUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private data class ProfilePageData(
    val profile: ProfileUi?,
    val stats: StatsUi?,
)

private suspend fun loadProfilePage(accounts: AccountsPort): ProfilePageData =
    coroutineScope {
        val profile = async { accounts.profile() }
        val stats =
            async {
                try {
                    accounts.stats()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            }
        ProfilePageData(profile.await(), stats.await())
    }

@Composable
fun ProfileScreen(
    controller: AppController,
    state: AppUiState,
) {
    val load = rememberLoad("profile", state.refreshToken) { loadProfilePage(controller.ports.accounts) }
    val player = state.player
    val loggedAccounts = player.accounts.filter { it.loggedIn }
    val reduceMotion = LocalReduceMotion.current
    val entryEpoch = LocalAppEntryEpoch.current
    val refreshShape = rememberMorphingRandomChipShape(entryEpoch, reduceMotion)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = AppSpacing.xs, bottom = 116.dp + LocalBottomOverlayInset.current),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
    ) {
        item(key = "header") {
            PageTitle(
                title = "我的",
                subtitle = "账号、收听记录与偏好",
                actions = {
                    PageHeaderAction(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "刷新",
                        onClick = controller::refresh,
                        shape = refreshShape,
                    )
                },
            )
        }
        item(key = "profile-card") {
            val displayName = loggedAccounts.firstOrNull()?.nickname ?: player.nickname ?: "未登录"
            val avatar = loggedAccounts.firstOrNull()?.avatarUrl ?: player.avatarUrl
            ProfileCard(
                name = displayName,
                subtitle =
                    if (loggedAccounts.isEmpty()) {
                        "登录后同步歌单、喜欢与收听记录"
                    } else {
                        "${loggedAccounts.size} 个音乐账号已连接"
                    },
                avatarUrl = avatar,
                onManageAccounts = { controller.push(AppRoute.Accounts) },
            )
        }
        when (val current = load) {
            LoadState.Loading -> {
                item(key = "loading") { LoadingBlock("正在读取收听统计") }
            }

            is LoadState.Failure -> {
                item(key = "stats-failure") {
                    ErrorBlock(message = current.message, onRetry = controller::refresh, title = "统计暂时不可用")
                }
            }

            is LoadState.Success -> {
                val stats = current.value.stats
                if (stats != null) {
                    item(key = "metrics") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MetricCard("累计播放", stats.totalPlays.toString(), "次", Modifier.weight(1f))
                            MetricCard("今日收听", stats.todayMinutes.toString(), "分钟", Modifier.weight(1f))
                            MetricCard("连续收听", stats.streakDays.toString(), "天", Modifier.weight(1f))
                        }
                    }
                    item(key = "goal") {
                        WeeklyGoalCard(
                            weekMinutes = stats.weekMinutes,
                            goalMinutes = state.preferences.weekGoalMinutes,
                            onOpenStats = { controller.push(AppRoute.Stats) },
                        )
                    }
                } else {
                    item(key = "no-stats") {
                        Text(
                            text = "完整统计需要在“收听统计”页面查看。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = AppSpacing.md),
                        )
                    }
                }
            }
        }
        item(key = "entries") {
            ShapedPanel(
                modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                shape = ExpressiveShapes.container("profile-entries"),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Column {
                    ProfileEntry(
                        icon = Icons.Rounded.AccountCircle,
                        title = "账号与登录",
                        subtitle = if (loggedAccounts.isEmpty()) "3 个平台可扫码登录" else "已连接 ${loggedAccounts.size} 个账号",
                        onClick = { controller.push(AppRoute.Accounts) },
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 18.dp))
                    ProfileEntry(
                        icon = Icons.Rounded.BarChart,
                        title = "收听统计",
                        subtitle = "习惯、目标与年度回顾",
                        onClick = { controller.push(AppRoute.Stats) },
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 18.dp))
                    ProfileEntry(
                        icon = Icons.Rounded.Extension,
                        title = "音源脚本",
                        subtitle = "导入、启用与管理本地或在线脚本",
                        onClick = { controller.push(AppRoute.Scripts) },
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 18.dp))
                    ProfileEntry(
                        icon = Icons.Rounded.FactCheck,
                        title = "诊断与修复",
                        subtitle = "检查播放、音源脚本、网络与存储",
                        onClick = { controller.push(AppRoute.SelfCheck) },
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 18.dp))
                    ProfileEntry(
                        icon = Icons.Rounded.Settings,
                        title = "设置",
                        subtitle = "外观、播放、歌词与缓存",
                        onClick = { controller.push(AppRoute.Settings) },
                    )
                }
            }
        }
        item(key = "update") {
            UpdateControl(
                controller = controller,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(key = "version") {
            Text(
                text = "Explayer · ${controller.ports.settings.appVersion()}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md, vertical = AppSpacing.sm),
            )
        }
    }
}

@Composable
private fun ProfileCard(
    name: String,
    subtitle: String,
    avatarUrl: String?,
    onManageAccounts: () -> Unit,
) {
    ShapedPanel(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
        shape = ExpressiveShapes.container("profile-$name"),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverArt(
                    url = avatarUrl,
                    contentDescription = "头像",
                    modifier = Modifier.size(68.dp),
                    shape = ExpressiveShapes.avatar(name).toExpressiveShape(),
                    edgeDp = 256,
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 1)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.76f),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Button(onClick = onManageAccounts) { Text("管理账号") }
        }
    }
}

@Composable
private fun MetricCard(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
) {
    ShapedPanel(
        modifier = modifier,
        shape = ExpressiveShapes.container("metric-$label"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 16.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(3.dp))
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
private fun WeeklyGoalCard(
    weekMinutes: Int,
    goalMinutes: Int,
    onOpenStats: () -> Unit,
) {
    val fraction = if (goalMinutes <= 0) 0f else (weekMinutes.toFloat() / goalMinutes).coerceIn(0f, 1f)
    ShapedPanel(
        onClick = onOpenStats,
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
        shape = ExpressiveShapes.container("weekly-goal"),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("本周收听目标", style = MaterialTheme.typography.titleMedium)
                Text(
                    "$weekMinutes / $goalMinutes 分钟",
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
                if (weekMinutes >= goalMinutes) "本周目标已达成，继续保持。" else "距离本周目标还差 ${(goalMinutes - weekMinutes).coerceAtLeast(0)} 分钟。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProfileEntry(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = ExpressiveShapes.chip("entry-$title").toExpressiveShape(),
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(10.dp).size(22.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
