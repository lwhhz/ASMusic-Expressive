package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.BADGE_ATTR_ORIGIN_ID
import com.asmusic.expressive.ui.ConfirmDialogState
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.registry.BadgeSubject
import com.asmusic.expressive.ui.registry.PlaylistActionRegistry
import com.asmusic.expressive.ui.registry.PlaylistActionSpec
import com.asmusic.expressive.ui.registry.PlaylistActionTarget

/** 把歌单描述转换成标签查询对象；通用 badge 组件据此渲染来源 / 本地标签。 */
internal fun PlaylistUi.toBadgeSubject(): BadgeSubject =
    BadgeSubject(
        key = stableKey,
        platformId = platformId,
        platformLabel = platformLabel,
        sourceLabels = sourceLabels,
        isLocal = kind == PlaylistKindUi.Local,
        attributes = if (originId.isBlank()) emptyMap() else mapOf(BADGE_ATTR_ORIGIN_ID to originId),
    )

/** 把歌单描述转换成歌单管理动作的目标；本地歌单的持久化 id 存在 [PlaylistUi.sourceId]。 */
internal fun PlaylistUi.toPlaylistActionTarget(subscribed: Boolean = this.subscribed): PlaylistActionTarget =
    PlaylistActionTarget(
        playlistId = sourceId,
        title = title,
        stableKey = stableKey,
        originId = originId,
        capabilities = capabilities,
        isLocal = kind == PlaylistKindUi.Local,
        subscribed = subscribed,
    )

/** 歌单详情的「更多管理动作」菜单：只渲染注册表返回的 [actions]。 */
@Composable
internal fun PlaylistActionsMenu(
    actions: List<PlaylistActionSpec>,
    target: PlaylistActionTarget,
    registry: PlaylistActionRegistry,
    controller: AppController,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "歌单管理")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            actions.forEach { spec ->
                DropdownMenuItem(
                    text = { Text(spec.label) },
                    onClick = {
                        expanded = false
                        triggerPlaylistAction(registry, spec, target, controller)
                    },
                    enabled = spec.enabled,
                    leadingIcon =
                        spec.icon?.let { icon ->
                            {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = spec.contentDescription,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                    colors =
                        if (spec.destructive) {
                            MenuDefaults.itemColors(
                                textColor = MaterialTheme.colorScheme.error,
                                leadingIconColor = MaterialTheme.colorScheme.error,
                            )
                        } else {
                            MenuDefaults.itemColors()
                        },
                )
            }
        }
    }
}

/** 触发歌单动作：带确认文案的动作先弹通用二次确认，确认后再调用注册表处理器。 */
internal fun triggerPlaylistAction(
    registry: PlaylistActionRegistry,
    spec: PlaylistActionSpec,
    target: PlaylistActionTarget,
    controller: AppController,
) {
    val message = spec.confirmationMessage
    if (message == null) {
        registry.perform(spec.id, target)
        return
    }
    controller.confirmAction(
        ConfirmDialogState(
            title = spec.label,
            message = message,
            confirmLabel = spec.confirmationConfirmLabel.ifBlank { spec.label },
            destructive = spec.destructive,
            onConfirm = { registry.perform(spec.id, target) },
        ),
    )
}
