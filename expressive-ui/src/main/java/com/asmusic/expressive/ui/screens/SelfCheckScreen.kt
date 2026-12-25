package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.DetailTopBar
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.port.SelfCheckRowUi
import kotlinx.coroutines.launch

@Composable
fun SelfCheckScreen(
    controller: AppController,
    state: AppUiState,
) {
    val settings = controller.ports.settings
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<List<SelfCheckRowUi>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var repairing by remember { mutableStateOf(false) }

    LaunchedEffect(attempt, state.refreshToken) {
        rows = null
        error = null
        runCatching { settings.fullSelfCheck() }
            .onSuccess { rows = it }
            .onFailure { error = it.message ?: "自检失败" }
    }

    Column(Modifier.fillMaxSize()) {
        DetailTopBar(
            title = "诊断与修复",
            onBack = controller::back,
            actions = {
                IconButton(onClick = { attempt++ }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "重新自检")
                }
            },
        )
        val currentRows = rows
        when {
            error != null -> {
                ErrorBlock(message = error ?: "", onRetry = { attempt++ })
            }

            currentRows == null -> {
                LoadingBlock("正在检查播放、网络与存储")
            }

            else -> {
                val okCount = currentRows.count { it.level <= 0 }
                val warnCount = currentRows.count { it.level == 1 }
                val errorCount = currentRows.count { it.level >= 2 }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding =
                        PaddingValues(
                            start = AppSpacing.md,
                            end = AppSpacing.md,
                            top = AppSpacing.xs,
                            bottom = AppSpacing.xs + LocalBottomOverlayInset.current,
                        ),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                ) {
                    item(key = "summary") {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color =
                                if (errorCount > 0) {
                                    MaterialTheme.colorScheme.errorContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                },
                        ) {
                            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                                Text(
                                    when {
                                        errorCount > 0 -> "发现 $errorCount 项需要处理"
                                        warnCount > 0 -> "基本正常，有 $warnCount 项提醒"
                                        else -> "一切正常"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    color =
                                        if (errorCount > 0) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        },
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "$okCount 项正常 · $warnCount 项提醒 · $errorCount 项异常",
                                    style = MaterialTheme.typography.bodySmall,
                                    color =
                                        if (errorCount > 0) {
                                            MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.78f)
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                                        },
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FilledTonalButton(onClick = { attempt++ }, enabled = !repairing) { Text("重新自检") }
                                    Button(
                                        onClick = {
                                            if (!repairing) {
                                                repairing = true
                                                scope.launch {
                                                    val result = runCatching { settings.selfRepair() }
                                                    repairing = false
                                                    result
                                                        .onSuccess {
                                                            rows = it
                                                            controller.showMessage("修复流程已执行，请查看结果")
                                                        }.onFailure { controller.showMessage("修复失败：${it.message ?: "未知错误"}") }
                                                }
                                            }
                                        },
                                        enabled = !repairing,
                                    ) { Text(if (repairing) "修复中…" else "尝试修复") }
                                }
                            }
                        }
                    }
                    if (repairing) {
                        item(key = "repair-progress") {
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp))
                        }
                    }
                    item(key = "disclaimer") {
                        Text(
                            "诊断仅检查本应用的播放内核、网络、存储与权限状态，不会上传个人数据。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = AppSpacing.xs, vertical = 2.dp),
                        )
                    }
                    items(currentRows, key = { "${it.group}-${it.label}" }) { row ->
                        SelfCheckCard(row)
                    }
                    item(key = "bottom-space") { Spacer(Modifier.height(96.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SelfCheckCard(row: SelfCheckRowUi) {
    val indicator =
        when {
            row.level <= 0 -> Color(0xFF2E7D32)
            row.level == 1 -> Color(0xFFB26A00)
            else -> MaterialTheme.colorScheme.error
        }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier.padding(top = 6.dp).size(10.dp).background(indicator, CircleShape),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (row.group.isNotBlank()) {
                    Text(
                        row.group,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(row.label, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(row.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
