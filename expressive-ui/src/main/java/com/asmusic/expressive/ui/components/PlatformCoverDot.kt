package com.asmusic.expressive.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 歌曲封面左下角的平台圆点样式。
 *
 * 仅 QQ 音乐（绿色）与酷狗音乐（蓝色）展示，其余平台返回 null。纯色圆点不承载点击，
 * 色值沿用平台品牌色相并略压暗，保证浅色 / 深色封面与主题下都能清楚辨认。
 */
internal data class PlatformCoverDotStyle(
    val color: Color,
    val label: String,
)

private val QqGreen = Color(0xFF0E9F5B)
private val KugouBlue = Color(0xFF1479E8)

internal fun platformCoverDotStyle(platformId: String): PlatformCoverDotStyle? =
    when (platformId.trim().lowercase()) {
        "tx", "qq" -> {
            PlatformCoverDotStyle(QqGreen, "QQ 音乐")
        }

        "kg", "kugou" -> {
            PlatformCoverDotStyle(KugouBlue, "酷狗音乐")
        }

        else -> {
            null
        }
    }

/** 覆盖在歌曲封面左下角的纯色平台圆点，不显示图标或文字，只保留读屏用的平台语义。 */
@Composable
internal fun PlatformCoverDot(
    platformId: String,
    modifier: Modifier = Modifier,
    size: Dp = 12.dp,
) {
    val style = platformCoverDotStyle(platformId) ?: return
    Box(
        modifier =
            modifier
                .size(size)
                .clearAndSetSemantics { contentDescription = style.label }
                .background(style.color, CircleShape),
    )
}

/**
 * 列表歌曲行与底部播放器共用的歌曲封面：封面本体保持 [CoverArt]，
 * 在左下角叠加 QQ / 酷狗纯色平台圆点；播放页大封面不使用本包装。
 */
@Composable
internal fun SongCover(
    url: String?,
    platformId: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    edgeDp: Int = 512,
) {
    Box(modifier = modifier) {
        CoverArt(
            url = url,
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            shape = shape,
            edgeDp = edgeDp,
        )
        PlatformCoverDot(
            platformId = platformId,
            modifier = Modifier.align(Alignment.BottomStart).padding(3.dp),
        )
    }
}
