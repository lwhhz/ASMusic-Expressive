package com.kyant.backdrop.catalog

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/** Latest analysed window of decoded playback audio (normalised 0..1 per band). */
data class LegacyAudioFrame(
    val level: Float = 0f,
    val bass: Float = 0f,
    val mid: Float = 0f,
    val treble: Float = 0f,
    val timestampNanos: Long = 0L,
)

/**
 * Zero-copy pass-through Media3 [AudioProcessor] that taps decoded PCM before it reaches the
 * speaker. It never mutates samples and needs no RECORD_AUDIO permission: the player already has
 * the exact stream that is audible, including network streams and local files.
 *
 * Bass/mid/treble split uses two one-pole low-pass filters (about 180 Hz and 1.8 kHz), which is
 * cheap enough to run on the audio thread and good enough to drive onset-reactive visuals.
 */
@OptIn(UnstableApi::class)
class LegacyAudioAnalyzer : BasePassthroughTap() {
    private var sampleRate = 0
    private var channels = 0
    private var encoding = C.ENCODING_INVALID
    private var bytesPerSample = 0

    private var lowCut = 0.05f
    private var midCut = 0.25f
    private var lpBass = 0f
    private var lpMid = 0f
    private var sumBass = 0f
    private var sumMid = 0f
    private var sumTreble = 0f
    private var sumLevel = 0f
    private var blockFrames = 0
    private var blockTarget = 1024

    @Volatile private var snapshot = LegacyAudioFrame()

    fun frame(): LegacyAudioFrame = snapshot

    override fun onConfigure(format: AudioProcessor.AudioFormat): Boolean {
        sampleRate = format.sampleRate
        channels = format.channelCount
        encoding = format.encoding
        bytesPerSample =
            when (encoding) {
                C.ENCODING_PCM_8BIT -> 1
                C.ENCODING_PCM_16BIT -> 2
                C.ENCODING_PCM_24BIT -> 3
                C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
                else -> 0
            }
        if (sampleRate <= 0 || channels <= 0 || bytesPerSample == 0) return false
        // One-pole low-pass coefficients: 1 - exp(-2*pi*fc/sr).
        lowCut = 1f - exp(-2f * Math.PI.toFloat() * 180f / sampleRate)
        midCut = 1f - exp(-2f * Math.PI.toFloat() * 1_800f / sampleRate)
        blockTarget = (sampleRate / 32).coerceAtLeast(128)
        resetDsp()
        return true
    }

    override fun onFlush() {
        resetDsp()
        snapshot = LegacyAudioFrame()
    }

    override fun onReset() {
        sampleRate = 0
        channels = 0
        encoding = C.ENCODING_INVALID
        bytesPerSample = 0
        resetDsp()
        snapshot = LegacyAudioFrame()
    }

    private fun resetDsp() {
        lpBass = 0f
        lpMid = 0f
        sumBass = 0f
        sumMid = 0f
        sumTreble = 0f
        sumLevel = 0f
        blockFrames = 0
    }

    override fun analyze(buffer: ByteBuffer) {
        val sr = sampleRate
        val ch = channels
        val bps = bytesPerSample
        if (sr <= 0 || ch <= 0 || bps <= 0) return
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        while (buffer.remaining() >= ch * bps) {
            var mono = 0f
            for (c in 0 until ch) {
                mono += readSample(buffer, encoding, bps)
            }
            mono /= ch
            // Filtered band split; the two low-pass outputs bound three perceptual bands.
            lpBass += lowCut * (mono - lpBass)
            lpMid += midCut * (mono - lpMid)
            val bass = lpBass
            val mid = lpMid - lpBass
            val treble = mono - lpMid
            sumBass += bass * bass
            sumMid += mid * mid
            sumTreble += treble * treble
            sumLevel += mono * mono
            blockFrames++
            if (blockFrames >= blockTarget) publish()
        }
    }

    private fun publish() {
        val count = blockFrames.coerceAtLeast(1)
        val inv = 1f / count
        val rmsLevel = sqrt(sumLevel * inv)
        val rmsBass = sqrt(sumBass * inv)
        val rmsMid = sqrt(sumMid * inv)
        val rmsTreble = sqrt(sumTreble * inv)
        snapshot =
            LegacyAudioFrame(
                level = normalise(rmsLevel, 1.0f),
                bass = normalise(rmsBass, 1.6f),
                mid = normalise(rmsMid, 1.3f),
                treble = normalise(rmsTreble, 2.0f),
                timestampNanos = System.nanoTime(),
            )
        sumBass = 0f
        sumMid = 0f
        sumTreble = 0f
        sumLevel = 0f
        blockFrames = 0
    }

    private fun readSample(
        buffer: ByteBuffer,
        encoding: Int,
        bps: Int,
    ): Float =
        when (encoding) {
            C.ENCODING_PCM_8BIT -> {
                ((buffer.get().toInt() and 0xFF) - 128) / 128f
            }

            C.ENCODING_PCM_16BIT -> {
                buffer.short.toFloat() / 32768f
            }

            C.ENCODING_PCM_24BIT -> {
                val b0 = buffer.get().toInt() and 0xFF
                val b1 = buffer.get().toInt() and 0xFF
                val b2 = buffer.get()
                val value = b0 or (b1 shl 8) or (b2.toInt() shl 16)
                (if (value and 0x800000 != 0) value or 0xFF000000.toInt() else value) / 8388608f
            }

            C.ENCODING_PCM_32BIT -> {
                buffer.int.toFloat() / 2147483648f
            }

            C.ENCODING_PCM_FLOAT -> {
                val value = buffer.float
                if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f
            }

            else -> {
                buffer.position(buffer.position() + bps)
                0f
            }
        }

    private fun normalise(
        rms: Float,
        gain: Float,
    ): Float {
        // Keep 6 dB of headroom above the old -10 dB ceiling: mastered music was saturating
        // bass/level near 1.0, flattening the energy rises that drive onset-locked ripples.
        val db = 20f * log10(max(rms * gain, 1e-5f))
        return ((db + 46f) / 42f).coerceIn(0f, 1f)
    }
}

/**
 * Minimal pass-through [AudioProcessor]: analyses a duplicate view and forwards the original
 * decoded bytes unchanged into a reusable direct buffer.
 */
@OptIn(UnstableApi::class)
abstract class BasePassthroughTap : AudioProcessor {
    private var configuredFormat = AudioProcessor.AudioFormat.NOT_SET
    private var active = false
    private var pendingOutput: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var copyBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false

    protected abstract fun onConfigure(format: AudioProcessor.AudioFormat): Boolean

    protected open fun onFlush() = Unit

    protected open fun onReset() = Unit

    protected abstract fun analyze(buffer: ByteBuffer)

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        configuredFormat = inputAudioFormat
        active = onConfigure(inputAudioFormat)
        return inputAudioFormat
    }

    override fun isActive(): Boolean = active

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (active) runCatching { analyze(inputBuffer.duplicate()) }
        val remaining = inputBuffer.remaining()
        if (remaining > 0) {
            if (copyBuffer.capacity() < remaining) {
                copyBuffer = ByteBuffer.allocateDirect(remaining).order(ByteOrder.nativeOrder())
            }
            copyBuffer.clear()
            copyBuffer.put(inputBuffer)
            copyBuffer.flip()
            pendingOutput = copyBuffer
        }
        inputBuffer.position(inputBuffer.limit())
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer {
        val out = pendingOutput
        pendingOutput = AudioProcessor.EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean = inputEnded && !pendingOutput.hasRemaining()

    override fun flush() {
        pendingOutput = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        onFlush()
    }

    override fun reset() {
        pendingOutput = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        configuredFormat = AudioProcessor.AudioFormat.NOT_SET
        active = false
        onReset()
    }
}
