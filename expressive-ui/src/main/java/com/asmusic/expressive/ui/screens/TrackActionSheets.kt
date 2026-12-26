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
 * 「添加到歌单」选择弹层：网易云歌曲可写入本人创建的在线歌单（并支持新建网易云歌单），
 * 本地歌单对任意歌曲可用；QQ / 酷狗歌曲只展示本地歌单。选中后由 [AppController] 完成写入并刷新。
 */
@Composable
internal fun TrackPlaylistPickerSheet(
    picker: TrackPlaylistPickerState,
    controller: AppController,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isNeteaseTrack = !picker.track.isLocal && (picker.track.platformId.isBlank() || picker.track.platformId == "wy")
    val enabled = !picker.busy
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
            if (picker.busy) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "正在同步到歌单…",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (isNeteaseTrack) {
                    item(key = "online-create") {
                        PlaylistPickerRow(
                            icon = Icons.Rounded.Add,
                            title = "新建网易云歌单并添加",
                            subtitle = "创建到网易云账号，并把这首歌加入新歌单",
                            enabled = enabled,
                            onClick = { controller.requestCreateOnlinePlaylistForTrack(picker.track) },
                        )
                    }
                    if (picker.onlineEditablePlaylists.isEmpty()) {
                        item(key = "online-empty") {
                            Text(
                                text = "还没有本人创建的网易云歌单，可以先新建一个；新建和添加会真实同步到网易云。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    } else {
                        item(key = "online-header") {
                            PlaylistPickerSectionLabel("我的网易云歌单 · 同步网易云")
                        }
                        items(picker.onlineEditablePlaylists, key = { "online:${it.id}" }) { playlist ->
                            PlaylistPickerRow(
                                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                title = playlist.title,
                                subtitle = "${playlist.songCount} 首歌曲 · 同步网易云",
                                enabled = enabled,
                                onClick = {
                                    controller.addTrackToOnlinePlaylist(
                                        playlistId = playlist.id,
                                        playlistTitle = playlist.title,
                                        track = picker.track,
                                    )
                                },
                            )
                        }
                    }
                    item(key = "local-header") {
                        PlaylistPickerSectionLabel("本地歌单 · 仅保存在本机")
                    }
                } else {
                    item(key = "third-party-note") {
                        Text(
                            text = "QQ / 酷狗歌曲仅支持添加到本地歌单。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                item(key = "create") {
                    PlaylistPickerRow(
                        icon = Icons.Rounded.Add,
                        title = "新建歌单并添加",
                        subtitle = "创建到本机，仅保存在这台设备",
                        enabled = enabled,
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
                            subtitle = "${playlist.songCount} 首歌曲 · 仅保存在本机",
                            enabled = enabled,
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
private fun PlaylistPickerSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp),
    )
}

@Composable
private fun PlaylistPickerRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(MaterialTheme.shapes.large)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .alpha(if (enabled) 1f else 0.5f)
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
