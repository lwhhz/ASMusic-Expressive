@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.asmusic.expressive.ui.design.AdaptiveRoundedRectShape
import com.asmusic.expressive.ui.design.PlayerCoverShapeOption
import com.asmusic.expressive.ui.design.PlaylistCoverShapeOption

internal data class CoverShapeItem(
    val id: String,
    val label: String,
    val polygon: RoundedPolygon?,
)

/**
 * Shared MaterialShape picker sheet used by the player artwork silhouette and per-playlist cover
 * shape. [autoPolygon] previews what the "auto" option currently resolves to for this target.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CoverShapePickerSheet(
    title: String,
    description: String,
    options: List<CoverShapeItem>,
    currentId: String,
    autoPolygon: RoundedPolygon,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cardShape = remember { AdaptiveRoundedRectShape(fraction = 0.18f, minRadius = 16.dp, maxRadius = 22.dp) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 4.dp, bottom = 24.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            Spacer(Modifier.height(4.dp))
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            options.chunked(3).forEach { rowOptions ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowOptions.forEach { option ->
                        val selected = option.id == currentId
                        val previewPolygon = remember(option, autoPolygon) { option.polygon ?: autoPolygon }
                        val previewShape = previewPolygon.toShape()
                        val container =
                            if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                        val content =
                            if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        val previewColor =
                            if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.secondary
                            }
                        Column(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .height(100.dp)
                                    .clip(cardShape)
                                    .background(container)
                                    .border(
                                        width = if (selected) 1.5.dp else 0.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = cardShape,
                                    ).selectable(
                                        selected = selected,
                                        role = Role.RadioButton,
                                        onClick = { onSelect(option.id) },
                                    ),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Box(Modifier.size(44.dp).clip(previewShape).background(previewColor))
                                if (selected) {
                                    Box(
                                        modifier =
                                            Modifier
                                                .align(Alignment.TopEnd)
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = "已选",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = content,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Picker for the player artwork silhouette. "跟随歌曲" keeps the historical per-track shape;
 * the rest pin the cover and its rhythm ripple to one MaterialShape until changed again.
 */
@Composable
internal fun PlayerCoverShapeSheet(
    currentId: String,
    autoPolygon: RoundedPolygon,
    onSelect: (PlayerCoverShapeOption) -> Unit,
    onDismiss: () -> Unit,
) {
    CoverShapePickerSheet(
        title = "封面形状",
        description = "选择播放页封面的轮廓，节奏波纹会跟着同一形状扩散。",
        options =
            remember {
                PlayerCoverShapeOption.entries.map { CoverShapeItem(it.id, it.label, it.polygon) }
            },
        currentId = currentId,
        autoPolygon = autoPolygon,
        onSelect = { id -> onSelect(PlayerCoverShapeOption.fromId(id)) },
        onDismiss = onDismiss,
    )
}

/** Picker for one user playlist's cover silhouette; changes apply to cards, detail and hero modules. */
@Composable
internal fun PlaylistCoverShapeSheet(
    targetTitle: String,
    currentId: String,
    autoPolygon: RoundedPolygon,
    onSelect: (PlaylistCoverShapeOption) -> Unit,
    onDismiss: () -> Unit,
) {
    CoverShapePickerSheet(
        title = "歌单封面形状",
        description =
            if (targetTitle.isBlank()) {
                "选择这张歌单的封面轮廓，歌单卡片、详情页与心动页模块会同步更新。"
            } else {
                "选择「$targetTitle」的封面轮廓，歌单卡片、详情页与心动页模块会同步更新。"
            },
        options =
            remember {
                PlaylistCoverShapeOption.entries.map { CoverShapeItem(it.id, it.label, it.polygon) }
            },
        currentId = currentId,
        autoPolygon = autoPolygon,
        onSelect = { id -> onSelect(PlaylistCoverShapeOption.fromId(id)) },
        onDismiss = onDismiss,
    )
}
