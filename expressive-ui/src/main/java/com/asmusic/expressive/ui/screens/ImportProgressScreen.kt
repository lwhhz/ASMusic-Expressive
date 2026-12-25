@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.ImportProgressScreenState
import com.asmusic.expressive.ui.components.DetailTopBar
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.SectionHeader
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportStepStateUi
import com.asmusic.expressive.ui.port.ImportStepUi

/**
 * 通用导入进度页：步骤、数量、结果说明与恢复动作全部由导入流程的状态描述驱动，
 * 页面不判断具体导入来源；新增导入方式时只需注册流程与入口，无需修改本页。
 */
@Composable
fun ImportProgressScreen(
    route: AppRoute.ImportProgress,
    controller: AppController,
    state: AppUiState,
) {
    val progress = state.importProgress?.takeIf { it.flowId == route.flowId }
    val topTitle = progress?.title?.takeIf { it.isNotBlank() } ?: "导入歌单"
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title = topTitle, onBack = controller::dismissImportFlow)
        if (progress == null) {
            EmptyBlock(
                title = "导入已结束",
                body = "当前没有正在进行的导入。",
                actionLabel = "返回",
                onAction = controller::dismissImportFlow,
            )
        } else {
            ImportProgressBody(progress = progress, controller = controller)
        }
    }
}

@Composable
private fun ImportProgressBody(
    progress: ImportProgressScreenState,
    controller: AppController,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = AppSpacing.xs, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        item(key = "import-summary") {
            ImportSummaryCard(progress)
        }
        if (progress.steps.isNotEmpty()) {
            item(key = "import-steps-title") {
                SectionHeader(title = "导入步骤")
            }
            itemsIndexed(
                items = progress.steps,
                key = { _, step -> "import-step-${step.id}" },
            ) { index, step ->
                ImportStepRow(index = index + 1, step = step)
            }
        }
        if (progress.phase == ImportFlowPhaseUi.Running) {
            item(key = "import-cancel") {
                OutlinedButton(
                    onClick = controller::cancelImportFlow,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                ) {
                    Text("取消")
                }
            }
        } else {
            item(key = "import-result") {
                ImportResultCard(progress = progress, controller = controller)
            }
        }
    }
}

@Composable
private fun ImportSummaryCard(progress: ImportProgressScreenState) {
    ShapedPanel(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
        shape = ExpressiveShapes.container("import-summary"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = progress.title,
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            if (progress.detail.isNotBlank()) {
                Text(
                    text = progress.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (progress.total > 0) {
                val fraction = (progress.done.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
                Text(
                    text = "${progress.done} / ${progress.total}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (progress.phase == ImportFlowPhaseUi.Running) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
        }
    }
}

@Composable
private fun ImportStepRow(
    index: Int,
    step: ImportStepUi,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ImportStepIndicator(state = step.state)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "$index · ${step.label}",
                style = MaterialTheme.typography.titleMediumEmphasized,
                color =
                    if (step.state == ImportStepStateUi.Pending) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
            )
            if (step.detail.isNotBlank()) {
                Text(
                    text = step.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ImportStepIndicator(state: ImportStepStateUi) {
    when (state) {
        ImportStepStateUi.Active -> {
            CircularProgressIndicator(
                modifier =
                    Modifier
                        .size(22.dp)
                        .semantics { contentDescription = "进行中" },
                strokeWidth = 2.5.dp,
            )
        }

        ImportStepStateUi.Done -> {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "已完成",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }

        ImportStepStateUi.Failed -> {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = "失败",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(22.dp),
            )
        }

        ImportStepStateUi.Skipped -> {
            Icon(
                imageVector = Icons.Rounded.RemoveCircleOutline,
                contentDescription = "已跳过",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }

        ImportStepStateUi.Pending -> {
            Icon(
                imageVector = Icons.Rounded.RadioButtonUnchecked,
                contentDescription = "等待中",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun ImportResultCard(
    progress: ImportProgressScreenState,
    controller: AppController,
) {
    val isFailure = progress.phase == ImportFlowPhaseUi.Failed
    val container: Color =
        if (isFailure) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        }
    val content: Color =
        if (isFailure) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        }
    ShapedPanel(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
        shape = ExpressiveShapes.container("import-result"),
        color = container,
        contentColor = content,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = importResultTitle(progress.phase),
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            if (progress.message.isNotBlank()) {
                Text(
                    text = progress.message,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val actionLabel = progress.actionLabel
                if (!actionLabel.isNullOrBlank()) {
                    Button(onClick = controller::performImportAction) {
                        Text(actionLabel)
                    }
                }
                if (progress.phase != ImportFlowPhaseUi.Completed) {
                    TextButton(onClick = controller::dismissImportFlow) {
                        Text("返回")
                    }
                }
            }
        }
    }
}

private fun importResultTitle(phase: ImportFlowPhaseUi): String =
    when (phase) {
        ImportFlowPhaseUi.Completed -> "已完成"
        ImportFlowPhaseUi.Empty -> "没有找到音频"
        ImportFlowPhaseUi.PermissionRequired -> "需要重新授权"
        ImportFlowPhaseUi.Failed -> "操作未完成"
        ImportFlowPhaseUi.Cancelled -> "已取消"
        ImportFlowPhaseUi.Running -> "正在处理"
    }
