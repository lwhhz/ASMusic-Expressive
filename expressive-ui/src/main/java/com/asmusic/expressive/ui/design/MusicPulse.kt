package com.asmusic.expressive.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.asmusic.expressive.ui.port.AudioEnergyFrame
import com.asmusic.expressive.ui.port.AudioReactivePort
import kotlinx.coroutines.isActive
import kotlin.math.exp
import kotlin.math.max

/** One ripple emitted by a detected musical onset. [bornAt] is in [MusicPulseState.clockSeconds]. */
@Immutable
data class RippleBurst(
    val id: Int,
    val bornAt: Float,
    val strength: Float,
    val band: Int,
    val lifetime: Float,
)

/**
 * Audio-reactive visual state driven by real decoded playback energy rather than a fixed clock.
 *
 * The platform audio tap publishes ~30 Hz band energies. This state smooths them for display and
 * runs an adaptive-baseline onset detector (rising edge + loudness above recent baseline + small
 * refractory gap) so ripples follow the actual phrasing of the song: they fire on drum hits,
 * vocal entries and section lifts, stay quiet in ambient passages, and never align to a timer.
 */
@Stable
class MusicPulseState {
    var clockSeconds by mutableFloatStateOf(0f)
        private set
    var energy by mutableFloatStateOf(0f)
        private set
    var bass by mutableFloatStateOf(0f)
        private set
    var mid by mutableFloatStateOf(0f)
        private set
    var treble by mutableFloatStateOf(0f)
        private set
    var onset by mutableFloatStateOf(0f)
        private set
    var ripples by mutableStateOf<List<RippleBurst>>(emptyList())
        private set
    var active by mutableStateOf(false)
        private set

    private var baseline = 0f
    private var previousDrive = 0f
    private var lastOnsetAt = -10f
    private var nextRippleId = 0

    fun activate() {
        active = true
    }

    fun deactivate() {
        active = false
        energy = 0f
        bass = 0f
        mid = 0f
        treble = 0f
        onset = 0f
        ripples = emptyList()
        baseline = 0f
        previousDrive = 0f
        lastOnsetAt = -10f
    }

    fun reset() {
        clockSeconds = 0f
        nextRippleId = 0
        deactivate()
    }

    fun advance(
        dtSeconds: Float,
        frame: AudioEnergyFrame = AudioEnergyFrame(),
    ) {
        val dt = dtSeconds.coerceIn(0f, 0.05f)
        if (!active) return
        clockSeconds += dt

        val targetLevel = frame.level.coerceIn(0f, 1f)
        val targetBass = frame.bass.coerceIn(0f, 1f)
        val targetMid = frame.mid.coerceIn(0f, 1f)
        val targetTreble = frame.treble.coerceIn(0f, 1f)
        val smooth = 1f - exp(-dt * 16f)
        energy += (targetLevel - energy) * smooth
        bass += (targetBass - bass) * smooth
        mid += (targetMid - mid) * smooth
        treble += (targetTreble - treble) * smooth

        if (targetLevel <= 0.01f && targetBass <= 0.01f && targetMid <= 0.01f) {
            previousDrive = 0f
            baseline += (0f - baseline) * (1f - exp(-dt * 0.8f))
            onset *= exp(-dt * 5.2f)
            pruneRipples()
            return
        }

        // Low frequencies carry kicks/bass lines; a touch of mid catches snares and vocal lifts.
        val drive = max(targetLevel, max(targetBass, targetMid * 0.92f))
        val rise = drive - previousDrive
        val baselineAlpha = 1f - exp(-dt * if (drive > baseline) 1.1f else 0.4f)
        baseline += (drive - baseline) * baselineAlpha
        // Tuned to fire on ordinary musical accents, not only very loud hits: quiet steady
        // passages still sit below the drive gate, while moderate drum/vocal lifts add a ripple.
        val threshold = baseline + 0.052f
        val gap = clockSeconds - lastOnsetAt
        if (rise > 0.025f && drive > threshold && drive > 0.22f && gap > 0.11f) {
            val strength =
                (
                    ((rise / 0.16f).coerceIn(0f, 1f) * 0.58f) +
                        (((drive - baseline) / 0.22f).coerceIn(0f, 1f) * 0.42f)
                ).coerceIn(0.28f, 1f)
            val band =
                when {
                    targetBass >= targetMid && targetBass >= targetTreble -> 0
                    targetMid >= targetTreble -> 1
                    else -> 2
                }
            val lifetime = 1.05f + 0.62f * strength + if (band == 0) 0.08f else 0f
            val burst =
                RippleBurst(
                    id = nextRippleId++,
                    bornAt = clockSeconds,
                    strength = strength,
                    band = band,
                    lifetime = lifetime,
                )
            ripples = (ripples + burst).takeLast(MAX_RIPPLES)
            onset = max(onset, strength)
            lastOnsetAt = clockSeconds
        }
        previousDrive = drive
        onset *= exp(-dt * 5.2f)
        pruneRipples()
    }

    private fun pruneRipples() {
        if (ripples.isEmpty()) return
        val alive = ripples.filter { clockSeconds - it.bornAt < it.lifetime }
        if (alive.size != ripples.size) ripples = alive
    }

    private companion object {
        const val MAX_RIPPLES = 7
    }
}

@Composable
fun rememberMusicPulse(
    isPlaying: Boolean,
    reduceMotion: Boolean,
    trackKey: String,
    audio: AudioReactivePort = AudioReactivePort.Silent,
): MusicPulseState? {
    val state = remember(trackKey) { MusicPulseState() }
    LaunchedEffect(isPlaying, reduceMotion, trackKey, audio) {
        if (!isPlaying || reduceMotion) {
            state.deactivate()
            return@LaunchedEffect
        }
        state.activate()
        var last = withFrameNanos { it }
        while (isActive) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
            last = now
            state.advance(dt, audio.sample())
        }
    }
    return if (isPlaying && !reduceMotion) state else null
}
