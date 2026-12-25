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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.components.DetailTopBar
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.port.ScriptSourceUi
import com.asmusic.expressive.ui.port.ScriptUi
import kotlinx.coroutines.launch

/**
 * Script import and management for the Expressive front end: local file import, HTTPS import,
 * pinned built-in catalog, and enable/disable/delete for installed scripts.
 */
@Composable
fun ScriptsScreen(controller: AppController) {
    val port = controller.ports.scripts
    val scripts by port.scripts.collectAsState()
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var importingUrl by remember { mutableStateOf(false) }
    var busySourceId by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<ScriptUi?>(null) }

    fun submitUrl() {
        val trimmed = url.trim()
        when {
            trimmed.isBlank() -> {
                controller.showMessage("请先输入脚本链接")
            }

            !trimmed.startsWith("https://") -> {
                controller.showMessage("只支持 https:// 音源链接")
            }

            importingUrl -> {
                return
            }

            else -> {
                importingUrl = true
                scope.launch {
                    val result = runCatching { port.importFromUrl(trimmed) }
                    importingUrl = false
                    result.fold(
                        onSuccess = { info ->
                            if (info != null) {
                                url = ""
                                val stateLabel = if (info.enabled) "已启用" else "请在列表中手动启用"
                                controller.showMessage("已导入 ${info.name} · $stateLabel")
                            } else {
                                controller.showMessage("导入失败，请检查链接、网络或内容校验")
                            }
                        },
                        onFailure = { controller.showMessage("导入失败：${it.message ?: "未知错误"}") },
                    )
                }
            }
        }
    }

    fun importCatalog(source: ScriptSourceUi) {
        if (busySourceId != null) return
        busySourceId = source.id
        scope.launch {
            val result = runCatching { port.importFromUrl(source.url, source.id, source.sha256) }
            busySourceId = null
            result.fold(
                onSuccess = { info ->
                    if (info != null) {
                        val stateLabel = if (info.enabled) "已启用" else "请在列表中手动启用"
                        controller.showMessage("已导入/更新 ${info.name} · $stateLabel")
                    } else {
                        controller.showMessage("导入失败，请检查网络或内容校验")
                    }
                },
                onFailure = { controller.showMessage("导入失败：${it.message ?: "未知错误"}") },
            )
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除音源脚本？") },
            text = { Text("将移除「${target.name}」。正在使用该音源的平台可能暂时无法解析播放地址。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        port.remove(target.id)
                        controller.showMessage("已删除 ${target.name}")
                    },
                ) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }

    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title = "音源脚本", onBack = controller::back)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = AppSpacing.md,
                    end = AppSpacing.md,
                    top = AppSpacing.xs,
                    bottom = 112.dp + LocalBottomOverlayInset.current,
                ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            item(key = "notice") { ScriptNoticeCard() }
            item(key = "installed-title") { SectionLabel("已导入的脚本", "${scripts.size} 个") }
            if (scripts.isEmpty()) {
                item(key = "installed-empty") { EmptyScriptsCard() }
            } else {
                items(scripts, key = { it.id }) { script ->
                    InstalledScriptCard(
                        script = script,
                        onToggle = {
                            val next = !script.enabled
                            port.setEnabled(script.id, next)
                            controller.showMessage(if (next) "已启用 ${script.name}" else "已停用 ${script.name}")
                        },
                        onDelete = { pendingDelete = script },
                    )
                }
            }
            item(key = "file-import") {
                FileImportCard(onPick = port::openFilePicker)
            }
            item(key = "url-import") {
                UrlImportCard(
                    url = url,
                    onUrlChange = { url = it },
                    importing = importingUrl,
                    onImport = ::submitUrl,
                )
            }
            item(key = "catalog-title") {
                SectionLabel("内置音源", "pdone/lx-music-source @ ${port.catalogCommit}")
            }
            items(port.catalogSources, key = { "catalog-${it.id}" }) { source ->
                val installed = scripts.firstOrNull { it.catalogId == source.id || it.sourceUrl == source.url }
                CatalogSourceCard(
                    source = source,
                    installed = installed,
                    busy = busySourceId == source.id,
                    enabled = busySourceId == null,
                    onImport = { importCatalog(source) },
                    onRemove = {
                        if (installed != null) {
                            port.remove(installed.id)
                            controller.showMessage("已卸载 ${source.name}")
                        }
                    },
                )
            }
            item(key = "protocol-note") {
                Text(
                    "支持 LX Music 自定义音源（lx.on / lx.send / lx.request）以及 sourceInfo() + resolve(songJson) 简单协议。" +
                        "内置音源固定到指定提交并校验 SHA-256；导入后默认不启用，请仅导入可信来源。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = AppSpacing.xs, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ScriptNoticeCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(Modifier.padding(18.dp)) {
            Text("本地运行的音源脚本", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.height(4.dp))
            Text(
                "脚本在设备本地的 QuickJS 隔离沙箱中执行，用于解析其他平台的播放地址。用户导入默认停用，启用后才会参与解析。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
            )
        }
    }
}

@Composable
private fun SectionLabel(
    title: String,
    trailing: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.xs, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.weight(1f))
        Text(trailing, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyScriptsCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Text(
            "还没有音源脚本。可以从文件、HTTPS 链接或下方内置音源导入。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun InstalledScriptCard(
    script: ScriptUi,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        script.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${script.version.ifBlank { "未知版本" }} · ${if (script.enabled) "已启用" else "已停用"}",
                        style = MaterialTheme.typography.bodySmall,
                        color =
                            if (script.enabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onToggle,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) { Text(if (script.enabled) "停用" else "启用") }
            }
            if (script.description.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    script.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) { Text("删除") }
            }
        }
    }
}

@Composable
private fun FileImportCard(onPick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("从文件导入", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(
                "选择本地的 .js 音源脚本。导入后默认停用，可在上方列表中手动启用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = onPick, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.FileOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("选择 .js 文件")
            }
        }
    }
}

@Composable
private fun UrlImportCard(
    url: String,
    onUrlChange: (String) -> Unit,
    importing: Boolean,
    onImport: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("在线链接导入", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = url,
                onValueChange = onUrlChange,
                modifier = Modifier.fillMaxWidth().testTag("script-url-input"),
                label = { Text("HTTPS 脚本链接") },
                placeholder = { Text("https://example.com/source.js") },
                singleLine = true,
                enabled = !importing,
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onImport,
                modifier = Modifier.fillMaxWidth(),
                enabled = !importing,
            ) { Text(if (importing) "导入中…" else "导入链接") }
            Spacer(Modifier.height(8.dp))
            Text(
                "仅支持 HTTPS 的 .js 直链；GitHub raw 失败时会自动尝试 gh-proxy.org。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CatalogSourceCard(
    source: ScriptSourceUi,
    installed: ScriptUi?,
    busy: Boolean,
    enabled: Boolean,
    onImport: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        val actionLabel =
            when {
                busy -> {
                    "导入中…"
                }

                installed != null -> {
                    "更新"
                }

                else -> {
                    "导入"
                }
            }
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    source.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = catalogStatusText(installed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(
                onClick = onImport,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) { Text(actionLabel) }
            if (installed != null) {
                Spacer(Modifier.width(4.dp))
                TextButton(
                    onClick = onRemove,
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) { Text("卸载") }
            }
        }
    }
}

private fun catalogStatusText(installed: ScriptUi?): String {
    if (installed == null) return "未安装"
    val suffix = if (installed.enabled) "" else " · 已停用"
    return "已安装 v${installed.version.ifBlank { "?" }}$suffix"
}
