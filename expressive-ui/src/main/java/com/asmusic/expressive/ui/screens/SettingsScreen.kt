package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.DetailTopBar
import com.asmusic.expressive.ui.components.ExpressiveSegmentedControl
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.port.CacheScopeUi
import com.asmusic.expressive.ui.port.CacheUi
import com.asmusic.expressive.ui.port.CoverColorModeUi
import com.asmusic.expressive.ui.port.MotionModeUi
import com.asmusic.expressive.ui.port.ThemeModeUi
import kotlinx.coroutines.launch
import java.util.Locale

private val QUALITY_OPTIONS =
    listOf(
        "standard" to "标准",
        "higher" to "较高",
        "exhigh" to "高品质",
        "lossless" to "无损",
    )

private val LYRIC_SIZES = listOf(19f to "小", 23f to "标准", 28f to "大", 33f to "特大")

private val GOAL_OPTIONS = listOf(300 to "5 小时", 720 to "12 小时", 1020 to "17 小时", 1500 to "25 小时")

private val CACHE_LIMIT_OPTIONS = listOf(512 to "512 MB", 1024 to "1 GB", 2048 to "2 GB", 4096 to "4 GB")

@Composable
fun SettingsScreen(
    controller: AppController,
    state: AppUiState,
) {
    val settings = controller.ports.settings
    val prefs = state.preferences
    val scope = rememberCoroutineScope()
    var cache by remember { mutableStateOf<CacheUi?>(null) }
    var pendingClear by remember { mutableStateOf<CacheScopeUi?>(null) }

    fun reloadCache() {
        scope.launch { cache = runCatching { settings.cacheInfo() }.getOrNull() }
    }

    LaunchedEffect(Unit) { reloadCache() }

    pendingClear?.let { clearScope ->
        AlertDialog(
            onDismissRequest = { pendingClear = null },
            title = { Text("清除缓存？") },
            text = {
                Text(
                    when (clearScope) {
                        CacheScopeUi.All -> "会清除歌曲缓存、封面图片和临时数据，不会影响账号、歌单与本地文件。"
                        CacheScopeUi.Data -> "会清除临时数据，不影响已下载的歌曲与账号。"
                        CacheScopeUi.Images -> "会清除已缓存的封面与图片，下次浏览时重新下载。"
                        CacheScopeUi.Audio -> "会清除已缓存的音频，已下载到本地的歌曲不受影响。"
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingClear = null
                        scope.launch {
                            val result = runCatching { settings.clearCache(clearScope) }
                            if (result.isSuccess) {
                                controller.showMessage("缓存已清除")
                                reloadCache()
                            } else {
                                controller.showMessage("清除失败：${result.exceptionOrNull()?.message ?: "未知错误"}")
                            }
                        }
                    },
                ) { Text("清除") }
            },
            dismissButton = { TextButton(onClick = { pendingClear = null }) { Text("取消") } },
        )
    }

    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title = "设置", onBack = controller::back)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 112.dp + LocalBottomOverlayInset.current, top = AppSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
        ) {
            item(key = "appearance") {
                SettingSection("外观") {
                    SegmentedSetting(
                        title = "主题模式",
                        description = "深色模式会跟随系统或在下方手动指定。",
                        options = ThemeModeUi.entries.map { it to it.label },
                        selected = prefs.themeMode,
                        onSelect = settings::setThemeMode,
                    )
                    SettingDivider()
                    SwitchSetting(
                        title = "动态取色",
                        description = "Android 12 及以上使用系统壁纸色彩；关闭后使用 ASMusic 品牌蓝。",
                        checked = prefs.dynamicColor,
                        onCheckedChange = settings::setDynamicColor,
                    )
                    SettingDivider()
                    SegmentedSetting(
                        title = "封面配色",
                        description = "让配色跟随当前播放歌曲的封面：全局会替换整个应用的强调色，仅播放页只在播放界面同步。",
                        options = CoverColorModeUi.entries.map { it to it.label },
                        selected = prefs.coverColorMode,
                        onSelect = settings::setCoverColorMode,
                    )
                }
            }
            item(key = "motion") {
                SettingSection("动效") {
                    SegmentedSetting(
                        title = "动态效果",
                        description = "减少动态会关闭强调动画与装饰性呼吸效果，保留必要的状态反馈。",
                        options = MotionModeUi.entries.map { it to it.label },
                        selected = prefs.motionMode,
                        onSelect = settings::setMotionMode,
                    )
                }
            }
            item(key = "playback") {
                SettingSection("播放") {
                    SegmentedSetting(
                        title = "Wi‑Fi 音质",
                        description = "在 Wi‑Fi 下优先请求的音质，实际以曲库可用音质为准。",
                        options = QUALITY_OPTIONS,
                        selected = prefs.wifiQuality,
                        onSelect = settings::setWifiQuality,
                    )
                    SettingDivider()
                    SegmentedSetting(
                        title = "移动网络音质",
                        description = "使用流量时优先请求的音质，避免不必要的高码率消耗。",
                        options = QUALITY_OPTIONS,
                        selected = prefs.mobileQuality,
                        onSelect = settings::setMobileQuality,
                    )
                    SettingDivider()
                    SwitchSetting(
                        title = "预取下一首",
                        description = "提前缓存下一首歌曲，切歌更顺畅。",
                        checked = prefs.prefetchNext,
                        onCheckedChange = settings::setPrefetchNext,
                    )
                    SettingDivider()
                    SwitchSetting(
                        title = "等待缓存就绪",
                        description = "缓存尚未写完时稍等片刻再播放，减少卡顿。",
                        checked = prefs.waitForCache,
                        onCheckedChange = settings::setWaitForCache,
                    )
                    SettingDivider()
                    SegmentedSetting(
                        title = "音频缓存上限",
                        description = "超过上限后自动淘汰较早的缓存歌曲。",
                        options = CACHE_LIMIT_OPTIONS,
                        selected = prefs.audioCacheLimitMb,
                        onSelect = settings::setAudioCacheLimit,
                    )
                }
            }
            item(key = "lyrics") {
                SettingSection("歌词") {
                    SegmentedSetting(
                        title = "歌词字号",
                        description = "调整原生歌词页面的字号与行距，沉浸歌词会按比例跟随。",
                        options = LYRIC_SIZES,
                        selected = prefs.lyricFont,
                        onSelect = settings::setLyricFont,
                    )
                    SettingDivider()
                    SwitchSetting(
                        title = "底部播放栏歌词",
                        description = "在底部迷你播放栏滚动显示当前歌词，长句自动横向滚动。",
                        checked = prefs.showMiniLyrics,
                        onCheckedChange = settings::setShowMiniLyrics,
                    )
                    SettingDivider()
                    SwitchSetting(
                        title = "显示翻译",
                        description = "有翻译歌词时在原文下方显示译文；播放页与底部播放栏歌词同步生效。",
                        checked = prefs.showTranslation,
                        onCheckedChange = settings::setShowTranslation,
                    )
                    SettingDivider()
                    SwitchSetting(
                        title = "逐字高亮",
                        description = "歌词源提供逐字时间轴时，当前行按字词进度点亮；没有逐字数据的歌曲保持整行高亮。",
                        checked = prefs.wordByWord,
                        onCheckedChange = settings::setWordByWord,
                    )
                    SettingDivider()
                    Text(
                        text = "在原生歌词页右上角点“沉浸”可进入 AMLL 沉浸歌词；开启“减少动态”时自动使用静态封面背景。",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item(key = "goal") {
                SettingSection("收听目标") {
                    SegmentedSetting(
                        title = "每周目标",
                        description = "在“我的”和“收听统计”中显示完成进度。",
                        options = GOAL_OPTIONS,
                        selected = prefs.weekGoalMinutes,
                        onSelect = settings::setWeekGoal,
                    )
                }
            }
            item(key = "cache") {
                SettingSection("存储与缓存") {
                    cache?.let { info ->
                        CacheLine("音频缓存", "${formatBytes(info.audioBytes)} · ${info.songCount} 首")
                        CacheLine("封面与图片", formatBytes(info.imageBytes))
                        CacheLine("其他数据", formatBytes(info.dataBytes))
                        CacheLine("合计", formatBytes(info.totalBytes), emphasize = true)
                    } ?: CacheLine("缓存占用", "正在统计…")
                    Spacer(Modifier.height(10.dp))
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { pendingClear = CacheScopeUi.Data },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            ) { Text("清数据", maxLines = 1) }
                            FilledTonalButton(
                                onClick = { pendingClear = CacheScopeUi.Images },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            ) { Text("清图片", maxLines = 1) }
                            FilledTonalButton(
                                onClick = { pendingClear = CacheScopeUi.Audio },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            ) { Text("清音频", maxLines = 1) }
                        }
                        FilledTonalButton(
                            onClick = { pendingClear = CacheScopeUi.All },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("清除全部缓存")
                        }
                    }
                }
            }
            item(key = "diagnostics") {
                SettingSection("脚本与诊断") {
                    ActionSetting(
                        title = "音源脚本",
                        description = "从文件、HTTPS 链接或内置目录导入，启用、更新或删除音源脚本。",
                        onClick = { controller.push(AppRoute.Scripts) },
                    )
                    SettingDivider()
                    ActionSetting(
                        title = "自检与修复",
                        description = "检查播放内核、音源脚本、Node 运行环境、网络、存储与权限状态。",
                        onClick = { controller.push(AppRoute.SelfCheck) },
                    )
                }
            }
            item(key = "about") {
                SettingSection("关于") {
                    Column(Modifier.padding(16.dp)) {
                        Text("ASMusic Expressive", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "版本 ${settings.appVersion()} · 与经典界面独立安装的数据空间",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = AppSpacing.lg, vertical = 6.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun SettingDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

@Composable
private fun <T> SegmentedSetting(
    title: String,
    description: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(2.dp))
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        ExpressiveSegmentedControl(options = options, selected = selected, onSelect = onSelect)
    }
}

@Composable
private fun SwitchSetting(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

@Composable
private fun ActionSetting(
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CacheLine(
    label: String,
    value: String,
    emphasize: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = if (emphasize) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (emphasize) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = if (emphasize) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
