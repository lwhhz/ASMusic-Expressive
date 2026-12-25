package com.asmusic.expressive.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.design.LocalReduceMotion
import com.asmusic.expressive.ui.port.LyricLineUi

/**
 * Single-line lyric ticker for the bottom mini player: the current lyric with an optional
 * translation. Lines roll vertically as playback advances and long lines scroll horizontally;
 * reduced-motion keeps a static, ellipsized single line.
 */
@Composable
fun MiniLyricTicker(
    line: LyricLineUi?,
    fallback: String,
    showTranslation: Boolean,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false,
) {
    val reduceMotion = LocalReduceMotion.current
    val active = line?.takeIf { it.text.isNotBlank() }
    val contentModifier = modifier.fillMaxWidth().heightIn(min = 38.dp)
    if (active == null || reduceMotion) {
        LyricLineContent(
            line = active,
            fallback = fallback,
            showTranslation = showTranslation,
            reduceMotion = true,
            alignEnd = alignEnd,
            modifier = contentModifier,
        )
    } else {
        AnimatedContent(
            targetState = active,
            contentKey = { it.timeMs to it.text },
            transitionSpec = {
                (slideInVertically(tween(220)) { height -> height / 2 } + fadeIn(tween(180)))
                    .togetherWith(slideOutVertically(tween(160)) { height -> -height / 2 } + fadeOut(tween(120)))
            },
            label = "mini-lyric-line",
            modifier = contentModifier,
        ) { target ->
            LyricLineContent(
                line = target,
                fallback = fallback,
                showTranslation = showTranslation,
                reduceMotion = false,
                alignEnd = alignEnd,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun LyricLineContent(
    line: LyricLineUi?,
    fallback: String,
    showTranslation: Boolean,
    reduceMotion: Boolean,
    alignEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    val contentColor = LocalContentColor.current
    val textAlign = if (alignEnd) TextAlign.End else TextAlign.Start
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        if (line == null) {
            Text(
                text = fallback,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            val marqueeModifier =
                if (reduceMotion) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier.basicMarquee(
                        iterations = 2,
                        initialDelayMillis = 1_200,
                        velocity = 24.dp,
                    )
                }
            Text(
                text = line.text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = if (reduceMotion) TextOverflow.Ellipsis else TextOverflow.Clip,
                textAlign = textAlign,
                modifier = marqueeModifier,
            )
            if (showTranslation && !line.translation.isNullOrBlank()) {
                Text(
                    text = line.translation,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = textAlign,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
