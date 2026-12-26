package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.R
import com.asmusic.expressive.ui.components.DetailTopBar
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset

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

@Composable
fun AboutScreen(controller: AppController) {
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
