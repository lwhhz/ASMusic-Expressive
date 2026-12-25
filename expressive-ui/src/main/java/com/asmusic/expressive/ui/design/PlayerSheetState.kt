package com.asmusic.expressive.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Single continuous progress driving the phone player container transform:
 * 0 = the mini bar slot at the bottom of the app, 1 = the full-screen player.
 *
 * The mini bar drag-up, the player drag-down, the collapse button, system back and programmatic
 * open/close all write this same value so the transition is one container animating rather than
 * two independent enter/exit transitions. The progress is read inside draw/layer lambdas to keep
 * per-frame work out of recomposition.
 */
@Stable
class PlayerSheetState(
    private val scope: CoroutineScope,
) {
    var progress by mutableFloatStateOf(0f)
        private set

    /** True while the overlay should stay in the composition (dragging, open or settling). */
    var overlayActive by mutableStateOf(false)
        private set

    private var job: Job? = null

    fun beginDrag() {
        job?.cancel()
        overlayActive = true
    }

    fun dragTo(value: Float) {
        progress = value.coerceIn(0f, 1f)
    }

    fun settle(
        target: Float,
        reduceMotion: Boolean,
    ) {
        job?.cancel()
        val clamped = target.coerceIn(0f, 1f)
        if (clamped > 0f) overlayActive = true
        if (reduceMotion || abs(progress - clamped) < 0.001f) {
            progress = clamped
            if (clamped == 0f) overlayActive = false
            return
        }
        job =
            scope.launch {
                Animatable(progress, visibilityThreshold = 0.0005f).animateTo(
                    targetValue = clamped,
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
                ) { progress = value }
                if (clamped == 0f) overlayActive = false
            }
    }

    fun snap(value: Float) {
        job?.cancel()
        val clamped = value.coerceIn(0f, 1f)
        progress = clamped
        overlayActive = clamped > 0f
    }
}
