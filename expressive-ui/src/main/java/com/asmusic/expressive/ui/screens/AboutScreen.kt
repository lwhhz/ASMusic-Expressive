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
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.R
import com.asmusic.expressive.ui.components.DetailTopBar
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.port.AppUpdateCheckResultUi
import com.asmusic.expressive.ui.port.AppUpdateInfoUi
import com.asmusic.expressive.ui.port.AppUpdateStateUi
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val EXPLAYER_NAME = "Explayer"
private const val EXPLAYER_FEATURE_SUMMARY =
    "一款基于 Material 3 Expressive 的 Android 音乐播放器，支持网易云 / QQ 音乐 / 酷狗多平台搜索与播放、" +
        "本地音乐与歌单导入、逐字歌词与沉浸歌词、下载缓存、心动模式 Hero 以及可自定义的 MaterialShapes 界面。"
private const val EXPLAYER_TECH_STACK =
    "Kotlin · Jetpack Compose · Material 3 Expressive · Media3 / ExoPlayer · Kotlin Coroutines & Flow · Node 音源脚本运行时"
private const val EXPLAYER_DESIGN_SPEC =
    "Material 3 Expressive（Material Design 3 表现力设计语言，按 Android-MD3-Knowledge 知识库规范落地）"
private const val EXPLAYER_REFERENCES =
    "Google Jetcaster Expressive、Pocket Casts × Material Design 研究、Offbeat / Brewday / PrismGallery 示例，以及 LX Music 脚本协议"

private val UpdateButtonShape = RoundedCornerShape(30.dp)

@Composable
fun AboutScreen(controller: AppController) {
    val settings = controller.ports.settings
    val updatePort = controller.ports.update
    val updateState by updatePort.state.collectAsState()
    val scope = rememberCoroutineScope()
    val version = remember(settings) { settings.appVersion() }
    var checking by remember { mutableStateOf(false) }
    var checkResult by remember { mutableStateOf<AppUpdateCheckResultUi?>(null) }
    var discovered by remember { mutableStateOf<AppUpdateInfoUi?>(null) }

    val available = updateState.available ?: discovered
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
            checkResult is AppUpdateCheckResultUi.UpToDate -> "已是最新 · 重新检查"
            checkResult is AppUpdateCheckResultUi.Failed -> "检查失败 · 点击重试"
            else -> "点击检查更新"
        }

    fun onUpdateClick() {
        if (checking || downloading) return
        if (available != null) {
            if (installRequested) {
                updatePort.requestInstall()
            } else {
                updatePort.downloadAndInstall(available)
            }
            return
        }
        checking = true
        checkResult = null
        scope.launch {
            val result =
                runCatching { updatePort.checkForUpdate() }
                    .getOrElse { error ->
                        AppUpdateCheckResultUi.Failed(
                            "检查更新失败：${error.message ?: "网络不可用"}",
                        )
                    }
            checkResult = result
            when (result) {
                AppUpdateCheckResultUi.UpToDate -> {
                    discovered = null
                    controller.showMessage("当前已是最新版本")
                }

                is AppUpdateCheckResultUi.Available -> {
                    discovered = result.info
                }

                is AppUpdateCheckResultUi.Failed -> {
                    discovered = null
                    controller.showMessage(result.message)
                }
            }
            checking = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title = "关于", onBack = controller::back)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 112.dp + LocalBottomOverlayInset.current),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            AppIconBadge()
            Spacer(Modifier.height(16.dp))
            Text(
                text = EXPLAYER_NAME,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Material 3 Expressive 音乐播放器",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AboutInfoCard(title = "软件简介", body = EXPLAYER_FEATURE_SUMMARY)
                AboutInfoCard(title = "技术栈", body = EXPLAYER_TECH_STACK)
                AboutInfoCard(title = "设计规范", body = EXPLAYER_DESIGN_SPEC)
                AboutInfoCard(title = "参考项目", body = EXPLAYER_REFERENCES)
            }
            Spacer(Modifier.height(16.dp))
            UpdateButton(
                currentVersion = version,
                hint = rightLabel,
                available = available,
                updateState = updateState,
                glowVisible = available != null || downloading || installRequested,
                meteorActive = updateWaiting,
                onClick = ::onUpdateClick,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun AppIconBadge() {
    // The logo is a transparent PNG with its own irregular cookie silhouette and shadow;
    // show it directly instead of putting it on a rounded-square background tile.
    Image(
        painter = painterResource(R.drawable.ic_about_app_logo),
        contentDescription = "Explayer 应用图标",
        modifier = Modifier.size(184.dp),
        contentScale = ContentScale.Fit,
    )
}

@Composable
private fun AboutInfoCard(
    title: String,
    body: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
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
                .padding(horizontal = 16.dp)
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
                    .padding(horizontal = 8.dp)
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
