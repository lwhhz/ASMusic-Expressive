package com.asmusic.expressive.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.port.AppUpdateCheckResultUi
import com.asmusic.expressive.ui.port.AppUpdateInfoUi
import com.asmusic.expressive.ui.port.AppUpdateStateUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val UpdateButtonShape = RoundedCornerShape(30.dp)

private data class UpdateChangelog(
    val versionName: String,
    val releaseNotes: String,
    val isNewVersion: Boolean,
)

/**
 * 「我的」页独立的更新控件：检查更新后弹出对应版本的更新日志（无更新展示当前版本，
 * 有更新展示新版本）；再次点击发现的新版本按钮时下载并触发安装。
 */
@Composable
internal fun UpdateControl(
    controller: AppController,
    modifier: Modifier = Modifier,
) {
    val settings = controller.ports.settings
    val updatePort = controller.ports.update
    val updateState by updatePort.state.collectAsState()
    val scope = rememberCoroutineScope()
    val version = remember(settings) { settings.appVersion() }
    var checking by remember { mutableStateOf(false) }
    var checkedUpToDate by rememberSaveable { mutableStateOf(false) }
    var checkFailed by rememberSaveable { mutableStateOf(false) }
    var changelog by remember { mutableStateOf<UpdateChangelog?>(null) }

    val available = updateState.available
    val downloading = updateState.downloading
    val installRequested = updateState.installRequested
    val updateWaiting = available != null && !downloading && !installRequested && updateState.error == null

    val rightLabel =
        when {
            downloading -> "正在下载 ${(updateState.progress * 100f).roundToInt()}%"
            installRequested -> "下载完成 · 点击安装"
            updateState.error != null && available != null -> "下载失败 · 点击重试"
            available != null -> "发现 ${available.versionName} · 点击下载"
            checking -> "正在检查更新…"
            checkedUpToDate -> "已是最新 · 重新检查"
            checkFailed -> "检查失败 · 点击重试"
            else -> "点击检查更新"
        }

    fun onUpdateClick() {
        if (checking || downloading) return
        val availableUpdate = updateState.available
        if (availableUpdate != null) {
            if (installRequested) {
                updatePort.requestInstall()
            } else {
                updatePort.downloadAndInstall(availableUpdate)
            }
            return
        }
        checking = true
        checkFailed = false
        checkedUpToDate = false
        scope.launch {
            val result =
                try {
                    updatePort.checkForUpdate()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    AppUpdateCheckResultUi.Failed(
                        "检查更新失败：${error.message ?: "网络不可用"}",
                    )
                }
            checking = false
            when (result) {
                is AppUpdateCheckResultUi.UpToDate -> {
                    checkedUpToDate = true
                    changelog =
                        UpdateChangelog(
                            versionName = result.versionName.ifBlank { version },
                            releaseNotes = result.releaseNotes,
                            isNewVersion = false,
                        )
                }

                is AppUpdateCheckResultUi.Available -> {
                    checkedUpToDate = false
                    changelog =
                        UpdateChangelog(
                            versionName = result.info.versionName,
                            releaseNotes = result.info.releaseNotes,
                            isNewVersion = true,
                        )
                }

                is AppUpdateCheckResultUi.Failed -> {
                    checkFailed = true
                    controller.showMessage(result.message)
                }
            }
        }
    }

    Box(modifier) {
        UpdateButton(
            currentVersion = version,
            hint = rightLabel,
            available = available,
            updateState = updateState,
            glowVisible = available != null || downloading || installRequested,
            meteorActive = updateWaiting,
            onClick = ::onUpdateClick,
        )
        changelog?.let { current ->
            UpdateChangelogDialog(
                changelog = current,
                onDismiss = { changelog = null },
            )
        }
    }
}

@Composable
private fun UpdateChangelogDialog(
    changelog: UpdateChangelog,
    onDismiss: () -> Unit,
) {
    val versionLabel =
        if (changelog.isNewVersion) {
            "新版本 ${changelog.versionName}"
        } else {
            "当前版本 ${changelog.versionName}"
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "更新日志",
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = versionLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Column(
                    modifier =
                        Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text =
                            changelog.releaseNotes.trim().ifBlank {
                                "该版本暂未提供更新日志。"
                            },
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
}

@Composable
private fun UpdateButton(
    currentVersion: String,
    hint: String,
    available: AppUpdateInfoUi?,
    updateState: AppUpdateStateUi,
    glowVisible: Boolean,
    meteorActive: Boolean,
    onClick: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current
    val container = MaterialTheme.colorScheme.primaryContainer
    val content = MaterialTheme.colorScheme.onPrimaryContainer
    val accent = MaterialTheme.colorScheme.primary
    val played =
        lerp(
            container,
            content,
            if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) 0.16f else 0.14f,
        )
    val targetProgress =
        when {
            updateState.installRequested -> 1f
            updateState.downloading -> updateState.progress
            else -> 0f
        }
    val progress by
        animateFloatAsState(
            targetValue = targetProgress,
            animationSpec =
                if (reduceMotion) {
                    tween(0)
                } else {
                    spring(dampingRatio = 1f, stiffness = 110f)
                },
            label = "update-progress",
        )
    val pulse =
        if (glowVisible && !reduceMotion) {
            val transition = rememberInfiniteTransition(label = "update-glow")
            val animated by
                transition.animateFloat(
                    initialValue = 0.72f,
                    targetValue = 1f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(1600, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                    label = "update-glow-pulse",
                )
            animated
        } else {
            0.86f
        }
    var buttonBounds by remember { mutableStateOf(Rect.Zero) }
    val cornerRadiusPx = with(density) { 30.dp.toPx() }
    val showMeteors = meteorActive && !reduceMotion

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.xs)
                .height(176.dp),
        contentAlignment = Alignment.Center,
    ) {
        UpdateMeteorOverlay(
            active = showMeteors,
            buttonRect = buttonBounds,
            cornerRadiusPx = cornerRadiusPx,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppSpacing.xs)
                    .height(112.dp)
                    .onGloballyPositioned { coordinates -> buttonBounds = coordinates.boundsInParent() }
                    .clip(UpdateButtonShape)
                    .background(container)
                    .clickable(onClick = onClick)
                    .semantics(mergeDescendants = true) {
                        if (updateState.downloading || updateState.installRequested) {
                            progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
                        }
                    },
        ) {
            // Embedded progress fill, clipped to the button outline like the mini player dock.
            Box(Modifier.matchParentSize().clip(UpdateButtonShape)) {
                if (progress > 0.001f) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .background(played),
                    )
                }
            }
            if (glowVisible) {
                Canvas(Modifier.matchParentSize()) {
                    val glowColor = lerp(accent, Color.White, 0.18f)
                    val inset1 = 2.dp.toPx()
                    val inset2 = 1.dp.toPx()
                    drawRoundRect(
                        color = accent.copy(alpha = 0.08f * pulse),
                        topLeft = Offset(inset1, inset1),
                        size = Size(size.width - inset1 * 2f, size.height - inset1 * 2f),
                        cornerRadius = CornerRadius(cornerRadiusPx - inset1, cornerRadiusPx - inset1),
                        style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawRoundRect(
                        color = accent.copy(alpha = 0.16f * pulse),
                        topLeft = Offset(inset1, inset1),
                        size = Size(size.width - inset1 * 2f, size.height - inset1 * 2f),
                        cornerRadius = CornerRadius(cornerRadiusPx - inset1, cornerRadiusPx - inset1),
                        style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawRoundRect(
                        color = glowColor.copy(alpha = 0.5f * pulse),
                        topLeft = Offset(inset2, inset2),
                        size = Size(size.width - inset2 * 2f, size.height - inset2 * 2f),
                        cornerRadius = CornerRadius(cornerRadiusPx - inset2, cornerRadiusPx - inset2),
                        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
            Row(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.width(88.dp)) {
                    Text(
                        text = "当前版本",
                        style = MaterialTheme.typography.labelMedium,
                        color = content.copy(alpha = 0.72f),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = currentVersion,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = content,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = hint,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = content,
                    textAlign = TextAlign.End,
                    maxLines = 2,
                    lineHeight = 22.sp,
                )
            }
        }
    }
}
