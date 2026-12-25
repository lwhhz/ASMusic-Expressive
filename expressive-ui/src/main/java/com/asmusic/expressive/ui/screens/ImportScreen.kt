@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.ImportProgressScreenState
import com.asmusic.expressive.ui.components.DetailTopBar
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.port.ImportFlowPhaseUi
import com.asmusic.expressive.ui.port.ImportFlowSpec
import com.asmusic.expressive.ui.port.ImportInputRecognitionUi
import com.asmusic.expressive.ui.port.ImportInputSpecUi
import com.asmusic.expressive.ui.port.ImportResultItemUi
import com.asmusic.expressive.ui.port.ImportResultUi
import com.asmusic.expressive.ui.port.ImportStageUi
import com.asmusic.expressive.ui.port.ImportStepStateUi
import com.asmusic.expressive.ui.port.ImportStepUi

/**
 * 通用导入页：由 [ImportFlowSpec] 与流程更新驱动输入识别、匹配进度和结果确认，
 * 页面不判断具体平台或导入来源；新增导入方式只需提供规格与流程端口。
 */
@Composable
fun ImportScreen(
    route: AppRoute.ImportProgress,
    controller: AppController,
    state: AppUiState,
) {
    val progress = state.importProgress?.takeIf { it.flowId == route.flowId }
    val spec = progress?.spec
    val topTitle =
        when {
            progress == null -> "导入歌单"
            spec != null -> spec.title
            progress.title.isNotBlank() -> progress.title
            else -> "导入歌单"
        }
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
            when (progress.stage) {
                ImportStageUi.Input -> {
                    val inputSpec = spec?.input
                    if (inputSpec != null) {
                        ImportInputStage(progress = progress, inputSpec = inputSpec, controller = controller)
                    } else {
                        ImportProgressBody(progress = progress, controller = controller)
                    }
                }

                ImportStageUi.Progress -> {
                    ImportProgressBody(progress = progress, controller = controller)
                }

                ImportStageUi.Result -> {
                    val result = progress.result
                    if (result != null) {
                        ImportResultStage(
                            progress = progress,
                            result = result,
                            spec = spec ?: ImportFlowSpec(),
                            controller = controller,
                        )
                    } else {
                        ImportProgressBody(progress = progress, controller = controller)
                    }
                }
            }
        }
    }
}

/** 输入阶段下方提示：优先显示需要定位到输入框的错误，其次是实时识别结果。 */
internal fun importInputSupportingText(
    progress: ImportProgressScreenState,
    inputSpec: ImportInputSpecUi,
): String? {
    progress.inputError?.takeIf { it.isNotBlank() }?.let { return it }
    if (progress.inputText.isBlank()) return null
    if (progress.inspectingInput) return "正在识别链接…"
    return (progress.recognition ?: ImportInputRecognitionUi()).displayText
}

@Composable
private fun ImportInputStage(
    progress: ImportProgressScreenState,
    inputSpec: ImportInputSpecUi,
    controller: AppController,
) {
    val focusRequester = remember(progress.flowId) { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val inputError = progress.inputError?.takeIf { it.isNotBlank() }
    LaunchedEffect(inputError) {
        if (inputError != null) focusRequester.requestFocus()
    }
    // 应用壳层已经通过 expressiveSafeDrawingPadding 统一消费了状态栏与 IME 边衬；
    // 这里不能再叠加 imePadding，否则键盘弹出时会被扣两次高度、把输入框顶出可视区。
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = AppSpacing.xs, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        if (inputSpec.description.isNotBlank()) {
            item(key = "import-input-intro") {
                ShapedPanel(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                    shape = ExpressiveShapes.container("import-input-intro"),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Text(
                        text = inputSpec.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        item(key = "import-input-field") {
            OutlinedTextField(
                value = progress.inputText,
                onValueChange = controller::onImportInputChanged,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.md)
                        .focusRequester(focusRequester)
                        .semantics {
                            if (inputError != null) error(inputError)
                        },
                label = { Text(inputSpec.label) },
                placeholder = { Text(inputSpec.placeholder) },
                isError = inputError != null,
                supportingText = {
                    val text = importInputSupportingText(progress, inputSpec)
                    if (text != null) Text(text)
                },
                minLines = 3,
                maxLines = 6,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions =
                    KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            controller.submitImportInput()
                        },
                    ),
            )
        }
        if (progress.inputNotice.isNotBlank()) {
            item(key = "import-input-notice") {
                Text(
                    text = progress.inputNotice,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                )
            }
        }
        item(key = "import-input-submit") {
            Button(
                onClick = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    controller.submitImportInput()
                },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.md)
                        .heightIn(min = 48.dp),
            ) {
                Text(inputSpec.submitLabel)
            }
        }
    }
}

@Composable
private fun ImportResultStage(
    progress: ImportProgressScreenState,
    result: ImportResultUi,
    spec: ImportFlowSpec,
    controller: AppController,
) {
    val resultSpec = spec.result
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val titleError = progress.titleError?.takeIf { it.isNotBlank() }
    val matchedTint = MaterialTheme.colorScheme.primary
    val lowConfidenceTint = MaterialTheme.colorScheme.tertiary
    val unmatchedTint = MaterialTheme.colorScheme.onSurfaceVariant
    // 同输入阶段：IME 边衬由应用壳层统一处理，结果页改名输入框也不能重复叠加。
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = AppSpacing.xs, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
    ) {
        item(key = "import-result-summary") {
            ImportResultSummaryCard(progress = progress, result = result, spec = spec)
        }
        if (progress.saved) {
            item(key = "import-result-done") {
                Button(
                    onClick = controller::performImportAction,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AppSpacing.md)
                            .heightIn(min = 48.dp),
                ) {
                    Text(progress.actionLabel ?: resultSpec.doneLabel)
                }
            }
        } else {
            item(key = "import-result-title") {
                OutlinedTextField(
                    value = progress.playlistTitle,
                    onValueChange = controller::onImportTitleChanged,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AppSpacing.md)
                            .semantics {
                                if (titleError != null) error(titleError)
                            },
                    label = { Text(resultSpec.titleLabel) },
                    singleLine = true,
                    enabled = !progress.saving,
                    isError = titleError != null,
                    supportingText = {
                        if (titleError != null) Text(titleError)
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions =
                        KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                controller.saveImportResult()
                            },
                        ),
                )
            }
            if (!progress.saveError.isNullOrBlank()) {
                item(key = "import-result-save-error") {
                    Text(
                        text = progress.saveError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                    )
                }
            }
            item(key = "import-result-actions") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                ) {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            controller.saveImportResult()
                        },
                        enabled = result.matched.isNotEmpty() && !progress.saving,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        if (progress.saving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (progress.saving) resultSpec.savingLabel else resultSpec.saveLabel)
                    }
                    TextButton(
                        onClick = controller::editImportInput,
                        enabled = !progress.saving,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(resultSpec.editInputLabel)
                    }
                }
            }
        }
        importResultSection(
            keyPrefix = "matched",
            title = resultSpec.matchedTitle,
            items = result.matched,
            icon = Icons.Rounded.CheckCircle,
            tint = matchedTint,
            statusDescription = resultSpec.matchedTitle,
        )
        importResultSection(
            keyPrefix = "low-confidence",
            title = resultSpec.lowConfidenceTitle,
            items = result.lowConfidence,
            icon = Icons.Rounded.RemoveCircleOutline,
            tint = lowConfidenceTint,
            statusDescription = resultSpec.lowConfidenceTitle,
        )
        importResultSection(
            keyPrefix = "unmatched",
            title = resultSpec.unmatchedTitle,
            items = result.unmatched,
            icon = Icons.Rounded.RadioButtonUnchecked,
            tint = unmatchedTint,
            statusDescription = resultSpec.unmatchedTitle,
        )
    }
}

private fun LazyListScope.importResultSection(
    keyPrefix: String,
    title: String,
    items: List<ImportResultItemUi>,
    icon: ImageVector,
    tint: Color,
    statusDescription: String,
) {
    item(key = "import-result-$keyPrefix-header") {
        ImportResultGroupHeader(title = title, count = items.size, tint = tint)
    }
    if (items.isEmpty()) {
        item(key = "import-result-$keyPrefix-empty") {
            Text(
                text = "暂无",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
            )
        }
    } else {
        itemsIndexed(
            items = items,
            key = { index, _ -> "import-result-$keyPrefix-$index" },
        ) { _, item ->
            ImportResultItemRow(
                item = item,
                icon = icon,
                tint = tint,
                statusDescription = statusDescription,
            )
        }
    }
}

@Composable
private fun ImportResultSummaryCard(
    progress: ImportProgressScreenState,
    result: ImportResultUi,
    spec: ImportFlowSpec,
) {
    val resultSpec = spec.result
    ShapedPanel(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
        shape = ExpressiveShapes.container("import-result-summary"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = if (progress.saved) resultSpec.savedTitle else "匹配结果",
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            Text(
                text =
                    "已匹配 ${result.matched.size} 首，低信度跳过 ${result.lowConfidence.size} 首，" +
                        "未匹配 ${result.unmatched.size} 首",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (progress.saved) {
                if (progress.message.isNotBlank()) {
                    Text(
                        text = progress.message,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                if (result.note.isNotBlank()) {
                    Text(
                        text = result.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (result.matched.isEmpty()) {
                    Text(
                        text = progress.message.ifBlank { resultSpec.emptyMatchedMessage },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportResultGroupHeader(
    title: String,
    count: Int,
    tint: Color,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.md, vertical = AppSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(11.dp)
                    .background(tint, MaterialTheme.shapes.small),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Text(
            text = "$count 首",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ImportResultItemRow(
    item: ImportResultItemUi,
    icon: ImageVector,
    tint: Color,
    statusDescription: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md, vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = statusDescription,
            tint = tint,
            modifier = Modifier.size(22.dp).padding(top = 2.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.title.ifBlank { "未命名歌曲" },
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (item.artist.isNotBlank()) {
                Text(
                    text = item.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.detail.isNotBlank()) {
                Text(
                    text = item.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
                Text(
                    text = "导入步骤",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AppSpacing.md, vertical = AppSpacing.xs)
                            .semantics { heading() },
                )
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
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AppSpacing.md)
                            .heightIn(min = 48.dp),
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
                    Button(
                        onClick = controller::performImportAction,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(actionLabel)
                    }
                }
                if (progress.phase != ImportFlowPhaseUi.Completed) {
                    TextButton(
                        onClick = controller::dismissImportFlow,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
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
        ImportFlowPhaseUi.Empty -> "没有可导入的内容"
        ImportFlowPhaseUi.PermissionRequired -> "需要重新授权"
        ImportFlowPhaseUi.Failed -> "操作未完成"
        ImportFlowPhaseUi.Cancelled -> "已取消"
        ImportFlowPhaseUi.Running -> "正在处理"
    }
