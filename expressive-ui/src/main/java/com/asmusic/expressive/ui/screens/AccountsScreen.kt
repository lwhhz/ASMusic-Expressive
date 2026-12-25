@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.CoverArt
import com.asmusic.expressive.ui.components.DetailTopBar
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.AccountUi
import com.asmusic.expressive.ui.port.AccountsPort
import com.asmusic.expressive.ui.port.QrPollUi
import com.asmusic.expressive.ui.port.QrStartUi
import com.asmusic.expressive.ui.port.QrStateUi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun AccountsScreen(
    controller: AppController,
    state: AppUiState,
) {
    var qrAccount by remember { mutableStateOf<AccountUi?>(null) }
    val accounts = state.player.accounts

    qrAccount?.let { account ->
        QrLoginDialog(
            account = account,
            accountsPort = controller.ports.accounts,
            onDismiss = { qrAccount = null },
            onLoggedIn = {
                controller.showMessage("${account.label} 登录成功")
                controller.refresh()
                qrAccount = null
            },
            onFailure = { message -> controller.showMessage(message) },
        )
    }

    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title = "账号与登录", onBack = controller::back)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = AppSpacing.md,
                    end = AppSpacing.md,
                    top = AppSpacing.xs,
                    bottom = AppSpacing.xs + LocalBottomOverlayInset.current,
                ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
        ) {
            item(key = "intro") {
                Text(
                    "登录后同步歌单、收藏与收听记录。Expressive 版本使用独立的数据空间，不会读取经典界面的登录状态。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = AppSpacing.xs),
                )
            }
            if (accounts.isEmpty()) {
                item(key = "empty") {
                    ShapedPanel(
                        shape = ExpressiveShapes.container("accounts-empty"),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "当前没有可登录的音乐平台。",
                            modifier = Modifier.padding(20.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            items(accounts, key = { it.platformId }) { account ->
                AccountCard(
                    account = account,
                    onLogin = { qrAccount = account },
                    onLogout = {
                        controller.ports.accounts.logout(account.platformId)
                        controller.showMessage("已退出 ${account.label}")
                        controller.refresh()
                    },
                )
            }
            item(key = "bottom-space") { Spacer(Modifier.height(96.dp)) }
        }
    }
}

@Composable
private fun AccountCard(
    account: AccountUi,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
) {
    ShapedPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = ExpressiveShapes.container("account-${account.platformId}"),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(
                url = account.avatarUrl,
                contentDescription = "${account.label} 头像",
                modifier = Modifier.size(52.dp),
                shape = ExpressiveShapes.avatar(account.platformId).toExpressiveShape(),
                edgeDp = 256,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(account.label, style = MaterialTheme.typography.titleMediumEmphasized)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (account.loggedIn) (account.nickname ?: "已登录") else "未登录 · 扫码登录",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (account.loggedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (account.loggedIn) {
                OutlinedButton(onClick = onLogout) { Text("退出") }
            } else {
                Button(onClick = onLogin) { Text("扫码登录") }
            }
        }
    }
}

@Composable
private fun QrLoginDialog(
    account: AccountUi,
    accountsPort: AccountsPort,
    onDismiss: () -> Unit,
    onLoggedIn: () -> Unit,
    onFailure: (String) -> Unit,
) {
    var attempt by remember(account.platformId) { mutableIntStateOf(0) }
    var start by remember(account.platformId, attempt) { mutableStateOf<QrStartUi?>(null) }
    var poll by remember(account.platformId, attempt) { mutableStateOf<QrPollUi?>(null) }
    var creating by remember(account.platformId, attempt) { mutableStateOf(true) }
    var finished by remember(account.platformId, attempt) { mutableStateOf(false) }

    LaunchedEffect(account.platformId, attempt) {
        creating = true
        poll = null
        finished = false
        val created = runCatching { accountsPort.createQr(account.platformId) }.getOrNull()
        start = created
        creating = false
        if (created == null || !created.error.isNullOrBlank() || created.key.isBlank()) {
            finished = true
            return@LaunchedEffect
        }
        while (currentCoroutineContext().isActive) {
            delay(2_000)
            val result = runCatching { accountsPort.pollQr(account.platformId, created.key) }.getOrNull()
            if (result == null) {
                poll = QrPollUi(QrStateUi.Failed, "网络请求失败，请刷新二维码重试")
                finished = true
                break
            }
            poll = result
            when (result.state) {
                QrStateUi.Confirmed -> {
                    finished = true
                    onLoggedIn()
                    break
                }

                QrStateUi.Expired,
                QrStateUi.Failed,
                -> {
                    finished = true
                    break
                }

                else -> {
                    Unit
                }
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        ShapedPanel(
            shape = ExpressiveShapes.container("qr-dialog"),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 4.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("${account.label} 扫码登录", style = MaterialTheme.typography.titleLargeEmphasized)
                Spacer(Modifier.height(14.dp))
                when {
                    creating -> {
                        LoadingBlock("正在生成二维码")
                    }

                    start?.error?.isNotBlank() == true -> {
                        ErrorBlock(
                            message = start?.error ?: "",
                            onRetry = { attempt++ },
                            title = "暂时无法获取二维码",
                        )
                    }

                    start?.bitmap != null -> {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = androidx.compose.ui.graphics.Color.White,
                            modifier = Modifier.padding(4.dp),
                        ) {
                            Image(
                                bitmap = start!!.bitmap!!,
                                contentDescription = "${account.label} 登录二维码",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.padding(10.dp).size(216.dp),
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        val message =
                            poll?.message ?: when (poll?.state) {
                                QrStateUi.Scanned -> "已扫描，请在手机上确认登录"
                                QrStateUi.Confirmed -> "登录成功"
                                QrStateUi.Expired -> "二维码已过期，请刷新"
                                QrStateUi.Failed -> "登录失败，请刷新重试"
                                else -> "请使用 ${account.label} 手机客户端扫码"
                            }
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color =
                                when (poll?.state) {
                                    QrStateUi.Expired, QrStateUi.Failed -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            textAlign = TextAlign.Center,
                        )
                    }

                    start?.bitmap == null && start != null -> {
                        Text(
                            "平台未返回二维码图片，请刷新重试。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = { attempt++ }) { Text("刷新二维码") }
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "二维码由原音乐平台提供，仅在本次登录会话中使用。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
