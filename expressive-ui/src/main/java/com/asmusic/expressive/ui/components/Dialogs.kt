package com.asmusic.expressive.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.PlaylistCreationDialogState
import com.asmusic.expressive.ui.TextInputDialogState
import com.asmusic.expressive.ui.design.expressiveSafeDrawingPadding
import com.asmusic.expressive.ui.registry.PlaylistCreationContext
import com.asmusic.expressive.ui.registry.PlaylistCreationRegistry

/**
 * 「新建 / 添加歌单」弹窗：只按 [PlaylistCreationRegistry.entriesFor] 渲染入口，
 * 新增创建方式只需注册贡献者与处理器，不修改本弹窗或音乐库页面。
 */
@Composable
fun PlaylistCreationDialog(
    dialog: PlaylistCreationDialogState,
    registry: PlaylistCreationRegistry,
    onDismiss: () -> Unit,
) {
    val context = remember(dialog) { PlaylistCreationContext(localPlaylists = dialog.localPlaylists) }
    val entries = registry.entriesFor(context)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建 / 添加歌单") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (entries.isEmpty()) {
                    Text(
                        text = "当前没有可用的创建方式",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                entries.forEach { entry ->
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            registry.perform(entry.id, context)
                        },
                        enabled = entry.enabled,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = entry.icon ?: Icons.Rounded.Add,
                                contentDescription = entry.contentDescription,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(entry.label, style = MaterialTheme.typography.titleSmall)
                                if (entry.description.isNotBlank()) {
                                    Text(
                                        text = entry.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

/**
 * 通用单行文本输入弹窗：新建歌单、重命名等名称输入共用；空白输入时主按钮禁用。
 * 直接绘制在应用窗口内（不另开 Dialog 窗口），返回键、遮罩点击与安全区 / 输入法避让都在同一层处理。
 */
@Composable
fun TextInputDialog(
    dialog: TextInputDialogState,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var value by remember(dialog) { mutableStateOf(dialog.initialValue) }
    BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize()) {
        // 遮罩层只处理指针事件（不新增语义节点），点击遮罩关闭；读屏用户通过「取消」或返回键关闭。
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                    .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
        )
        Box(
            modifier = Modifier.fillMaxSize().expressiveSafeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                modifier =
                    Modifier
                        .padding(horizontal = 24.dp)
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        // 吸收卡片区域的点击，避免冒泡到遮罩导致误关闭。
                        .pointerInput(Unit) { detectTapGestures {} },
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = dialog.title,
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    OutlinedTextField(
                        value = value,
                        onValueChange = { updated -> value = updated.take(dialog.maxLength) },
                        label = { Text(dialog.label) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text("取消")
                        }
                        TextButton(
                            onClick = { onSubmit(value) },
                            enabled = value.isNotBlank(),
                        ) {
                            Text(dialog.confirmLabel)
                        }
                    }
                }
            }
        }
    }
}
