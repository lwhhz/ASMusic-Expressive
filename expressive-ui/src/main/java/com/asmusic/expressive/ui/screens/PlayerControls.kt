package com.asmusic.expressive.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FormatShapes
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.ExpressiveIconButton
import com.asmusic.expressive.ui.components.SeekCapsule
import com.asmusic.expressive.ui.components.ShapedIconButton
import com.asmusic.expressive.ui.components.expressivePressScale
import com.asmusic.expressive.ui.components.playModeIcon
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.design.MusicPulseState
import com.asmusic.expressive.ui.design.PlayerCoverShapeOption
import com.asmusic.expressive.ui.design.rememberMorphingSkipPair
import com.asmusic.expressive.ui.port.LyricsUi
import com.asmusic.expressive.ui.port.TrackUi
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlayerTopBar(
    isLiked: Boolean,
    shapeOption: PlayerCoverShapeOption,
    onOpenShapePicker: () -> Unit,
    onToggleLike: () -> Unit,
    onCollapse: () -> Unit,
    dragHandleModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier = modifier.fillMaxWidth().then(dragHandleModifier).height(48.dp)) {
        ExpressiveIconButton(onClick = onCollapse, modifier = Modifier.align(Alignment.CenterStart).size(48.dp)) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "收起播放页", modifier = Modifier.size(30.dp))
        }
        Column(
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 104.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("正在播放", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text(
                "ASMusic Expressive",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ShapedIconButton(
                icon = Icons.Rounded.FormatShapes,
                contentDescription = "选择封面形状",
                onClick = onOpenShapePicker,
                modifier = Modifier.size(48.dp),
                shape = (shapeOption.polygon ?: MaterialShapes.Cookie6Sided).toShape(),
                containerColor = scheme.tertiaryContainer,
                contentColor = scheme.onTertiaryContainer,
                iconSize = 23.dp,
            )
            val heartContainer by
                animateColorAsState(
                    targetValue = if (isLiked) scheme.primary else scheme.primaryContainer,
                    animationSpec = tween(durationMillis = 220),
                    label = "heart-container",
                )
            val heartContent by
                animateColorAsState(
                    targetValue = if (isLiked) scheme.onPrimary else scheme.onPrimaryContainer,
                    animationSpec = tween(durationMillis = 220),
                    label = "heart-content",
                )
            ShapedIconButton(
                icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (isLiked) "取消喜欢" else "喜欢",
                onClick = onToggleLike,
                modifier = Modifier.size(48.dp),
                shape = MaterialShapes.Cookie4Sided.toShape(),
                containerColor = heartContainer,
                contentColor = heartContent,
                iconSize = 24.dp,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlayerStage(
    track: TrackUi,
    breathScale: Float,
    pulse: MusicPulseState?,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenArtist: (() -> Unit)? = null,
    onOpenAlbum: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalReduceMotion.current
    val (previousShape, nextShape) = rememberMorphingSkipPair(track.key, reduceMotion)
    // No clip on the stage/lane: the giant buttons scale up with playback energy and morph
    // between MaterialShapes, so clipping to the lane cuts their top/bottom edges. The window
    // itself keeps the intended two-thirds reveal at the left/right screen edges.
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val shapeSize = (maxWidth * 0.42f).coerceIn(124.dp, 196.dp)
        val visibleWidth = shapeSize * 2f / 3f
        val hiddenOffset = shapeSize / 3f
        val iconShift = shapeSize / 6f
        val iconSize = (shapeSize * 0.24f).coerceIn(32.dp, 42.dp)
        val lanePadding = visibleWidth + 16.dp
        Box(Modifier.fillMaxWidth().height(shapeSize)) {
            GiantSkipButton(
                icon = Icons.Rounded.SkipPrevious,
                contentDescription = "上一首",
                onClick = onPrevious,
                shape = previousShape,
                breathScale = breathScale,
                pulse = pulse,
                modifier =
                    Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = -hiddenOffset)
                        .size(shapeSize),
                iconSize = iconSize,
                iconOffset = iconShift,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
            GiantSkipButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = "下一首",
                onClick = onNext,
                shape = nextShape,
                breathScale = breathScale,
                pulse = pulse,
                modifier =
                    Modifier
                        .align(Alignment.CenterEnd)
                        .offset(x = hiddenOffset)
                        .size(shapeSize),
                iconSize = iconSize,
                iconOffset = -iconShift,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = lanePadding, vertical = 4.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.headlineSmallEmphasized.copy(letterSpacing = (-0.3).sp),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (track.artist.isNotBlank()) {
                    Spacer(Modifier.height(5.dp))
                    PlayerCreditChip(
                        text = track.artist,
                        icon = Icons.Rounded.Person,
                        contentDescription = "查看歌手：${track.artist}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                        onClick = onOpenArtist,
                    )
                }
                if (track.album.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    PlayerCreditChip(
                        text = track.album,
                        icon = Icons.Rounded.Album,
                        contentDescription = "查看专辑：${track.album}",
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        onClick = onOpenAlbum,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerCreditChip(
    text: String,
    icon: ImageVector,
    contentDescription: String,
    containerColor: Color,
    contentColor: Color,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier =
            modifier
                .height(32.dp)
                .expressivePressScale(interactionSource, enabled = onClick != null)
                .clip(RoundedCornerShape(percent = 50))
                .background(containerColor)
                .then(
                    if (onClick != null) {
                        Modifier
                            .clickable(
                                interactionSource = interactionSource,
                                indication = LocalIndication.current,
                                role = Role.Button,
                                onClick = onClick,
                            ).semantics(mergeDescendants = true) { this.contentDescription = contentDescription }
                    } else {
                        Modifier
                    },
                ).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = contentColor,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

@Composable
private fun GiantSkipButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    shape: Shape,
    breathScale: Float,
    pulse: MusicPulseState?,
    modifier: Modifier = Modifier,
    iconSize: Dp = 38.dp,
    iconOffset: Dp = 0.dp,
    containerColor: Color,
    contentColor: Color,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .expressivePressScale(interactionSource)
                .graphicsLayer {
                    val energy = pulse?.energy ?: 0f
                    val onset = pulse?.onset ?: 0f
                    val scale = breathScale * (1f + 0.012f * energy + 0.022f * onset)
                    scaleX = scale
                    scaleY = scale
                }.semantics(mergeDescendants = true) { role = Role.Button },
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        interactionSource = interactionSource,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize).offset(x = iconOffset),
            )
        }
    }
}

@Composable
internal fun PlaybackCapsule(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onTogglePlay: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    SeekCapsule(
        isPlaying = isPlaying,
        positionMs = positionMs,
        durationMs = durationMs,
        onTogglePlay = onTogglePlay,
        onSeekFraction = onSeekFraction,
        modifier = modifier,
        // The time bubble floats above the capsule without reserving layout height, so showing
        // it never shifts the player stage, title or bottom controls.
        reserveBubbleSpace = false,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlayerBottomDock(
    controller: AppController,
    state: AppUiState,
    track: TrackUi,
    lyricsLoad: LoadState<LyricsUi>,
    onOpenComments: () -> Unit,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val player = state.player
    val lyricsValue = (lyricsLoad as? LoadState.Success)?.value
    val hasLyrics = lyricsValue?.lines?.isNotEmpty() == true
    val lyricsMessage = lyricsValue?.message
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val toolbarContainer =
        if (dark) {
            lerp(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.primaryContainer, 0.35f)
        } else {
            lerp(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.primary, 0.2f)
        }
    val toolbarContent = MaterialTheme.colorScheme.onSecondaryContainer
    val sideContainer = MaterialTheme.colorScheme.primaryContainer
    val sideContent = MaterialTheme.colorScheme.onPrimaryContainer
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ShapedIconButton(
                icon = playModeIcon(player.playMode),
                contentDescription = "播放模式：${player.playMode.label}",
                onClick = controller::cyclePlayMode,
                modifier = Modifier.size(56.dp),
                shape = MaterialShapes.Cookie7Sided.toShape(),
                containerColor = sideContainer,
                contentColor = sideContent,
                iconSize = 24.dp,
            )
            Surface(
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(percent = 50),
                color = toolbarContainer,
                contentColor = toolbarContent,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExpressiveIconButton(onClick = onOpenComments, modifier = Modifier.weight(1f).fillMaxHeight()) {
                        // Filled ChatBubble matches the filled Subtitles/Download/Share set. Its
                        // tail makes the bubble's visual mass sit ~1.7dp above the 24dp grid
                        // center, so nudge it down optically to share the row's horizontal axis.
                        Icon(
                            Icons.Rounded.ChatBubble,
                            contentDescription = "查看评论",
                            tint = toolbarContent,
                            modifier = Modifier.offset(y = 1.5.dp),
                        )
                    }
                    ExpressiveIconButton(onClick = onOpenLyrics, modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Icon(
                            Icons.Rounded.Subtitles,
                            contentDescription = if (hasLyrics) "查看完整歌词" else lyricsMessage ?: "歌词",
                            tint = if (hasLyrics) toolbarContent else toolbarContent.copy(alpha = 0.58f),
                        )
                    }
                    ExpressiveIconButton(
                        onClick = {
                            if (player.downloadedKeys.contains(track.key) || track.downloaded) {
                                controller.showMessage("已下载，可在音乐库的下载页管理")
                            } else {
                                controller.requestDownload(listOf(track))
                            }
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) {
                        Icon(
                            imageVector =
                                if (player.downloadedKeys.contains(track.key) || track.downloaded) {
                                    Icons.Rounded.DownloadDone
                                } else {
                                    Icons.Rounded.Download
                                },
                            contentDescription = "下载歌曲",
                            tint = toolbarContent,
                        )
                    }
                    ExpressiveIconButton(
                        onClick = {
                            val line = currentLyricLine(lyricsLoad, playerPositionForShare(state))
                            controller.ports.lyrics.sharePoster(track, line?.text, line?.translation)
                            controller.showMessage("正在准备歌词分享图")
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) {
                        Icon(
                            Icons.Rounded.Share,
                            contentDescription = "分享歌词海报",
                            tint = toolbarContent,
                        )
                    }
                }
            }
            ShapedIconButton(
                icon = Icons.Rounded.QueueMusic,
                contentDescription = "播放队列",
                onClick = { controller.setQueueExpanded(true) },
                modifier = Modifier.size(56.dp),
                shape = MaterialShapes.Cookie9Sided.toShape(),
                containerColor = sideContainer,
                contentColor = sideContent,
                iconSize = 24.dp,
            )
        }
        if (!hasLyrics && !lyricsMessage.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = lyricsMessage,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun playerPositionForShare(state: AppUiState): Long = state.progress.positionMs.coerceAtLeast(0L)
