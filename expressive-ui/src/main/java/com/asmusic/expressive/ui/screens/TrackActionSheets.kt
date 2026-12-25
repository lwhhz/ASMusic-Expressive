@file:OptIn(ExperimentalMaterial3Api::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.TrackActionSheetState
import com.asmusic.expressive.ui.TrackPlaylistPickerState
import com.asmusic.expressive.ui.registry.TrackActionRegistry

/**
 * 歌曲「更多」动作弹层：动作列表完全由 [TrackActionRegistry] 提供，
 * 界面不感知具体动作，新增歌曲操作只需注册贡献者与处理器。
 */
@Composable
internal fun TrackActionSheet(
    sheet: TrackActionSheetState,
    registry: TrackActionRegistry,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val actions = remember(registry, sheet.context) { registry.actionsFor(sheet.context) }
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
                    .padding(top = 4.dp, bottom = 20.dp),
        ) {
            Text("歌曲操作", style = MaterialTheme.typography.titleLargeEmphasized)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${sheet.context.track.title} · ${sheet.context.track.artist.ifBlank { "未知歌手" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            if (actions.isEmpty()) {
                Text(
                    text = "这首歌曲当前没有可用操作",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(actions, key = { it.id }) { action ->
                        val contentColor =
                            if (action.destructive) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(MaterialTheme.shapes.large)
                                    .clickable(
                                        enabled = action.enabled,
                                        role = Role.Button,
                                        onClick = {
                                            onDismiss()
                                            registry.perform(action.id, sheet.context)
                                        },
                                    ).padding(horizontal = 12.dp, vertical = 10.dp)
                                    .alpha(if (action.enabled) 1f else 0.45f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (action.icon != null) {
                                Icon(
                                    imageVector = action.icon,
                                    contentDescription = null,
                                    tint = contentColor,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                            }
                            Text(
                                text = action.label,
                                style = MaterialTheme.typography.titleMedium,
                                color = contentColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 「添加到歌单」选择弹层：数据来自本地歌单列表，顶部固定提供新建入口，
 * 选中歌单后由 [AppController] 完成添加并刷新当前页面。
 */
@Composable
internal fun TrackPlaylistPickerSheet(
    picker: TrackPlaylistPickerState,
    controller: AppController,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                    .padding(top = 4.dp, bottom = 20.dp),
        ) {
            Text("添加到歌单", style = MaterialTheme.typography.titleLargeEmphasized)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "《${picker.track.title}》· ${picker.track.artist.ifBlank { "未知歌手" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item(key = "create") {
                    PlaylistPickerRow(
                        icon = Icons.Rounded.Add,
                        title = "新建歌单并添加",
                        subtitle = "创建后把这首歌加入新歌单",
                        onClick = { controller.requestCreatePlaylistForTrack(picker.track) },
                    )
                }
                if (picker.localPlaylists.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = "还没有本地歌单，可以先新建一个；本地歌单只保存在本机。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                } else {
                    items(picker.localPlaylists, key = { "local:${it.sourceId}" }) { playlist ->
                        PlaylistPickerRow(
                            icon = Icons.AutoMirrored.Rounded.QueueMusic,
                            title = playlist.title,
                            subtitle = "${playlist.songCount} 首歌曲·仅保存在本机",
                            onClick = {
                                controller.addTrackToLocalPlaylist(
                                    playlistId = playlist.sourceId,
                                    playlistTitle = playlist.title,
                                    track = picker.track,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistPickerRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(MaterialTheme.shapes.large)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
