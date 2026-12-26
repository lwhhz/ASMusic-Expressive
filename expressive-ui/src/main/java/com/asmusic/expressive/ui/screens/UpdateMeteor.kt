package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Small shooting-star shower radiating from the update button while a newer release is available.
 *
 * The cover meter shower is scaled around the artwork radius; this variant samples the rounded
 * rectangle outline instead and keeps particle widths/tails noticeably smaller so they stay a
 * secondary accent around the button rather than covering its labels.
 */
internal class UpdateMeteorState {
    var active by mutableStateOf(false)
        private set

    var simulationRunning by mutableStateOf(false)
        private set

    var frameVersion by mutableLongStateOf(0L)
        private set

    private var buttonRect: Rect = Rect.Zero
    private var cornerRadiusPx: Float = 0f
    private var emitAccumulator = 0f
    private var colorCursor = 0

    internal val particles = mutableListOf<UpdateMeteorParticle>()

    fun updateGeometry(
        rect: Rect,
        cornerRadius: Float,
    ) {
        buttonRect = rect
        cornerRadiusPx = cornerRadius.coerceAtLeast(0f)
    }

    fun setEmitting(value: Boolean) {
        if (active == value) return
        active = value
        if (value) simulationRunning = true
        frameVersion++
    }

    suspend fun reset() {
        active = false
        simulationRunning = false
        particles.clear()
        emitAccumulator = 0f
        frameVersion++
    }

    fun step(dt: Float) {
        val safeDt = dt.coerceIn(0f, 0.05f)
        if (active && buttonRect.width > 0f && buttonRect.height > 0f) {
            emitAccumulator = (emitAccumulator + EMIT_RATE * safeDt).coerceAtMost(4f)
            while (emitAccumulator >= 1f && particles.size < MAX_PARTICLES) {
                emitAccumulator -= 1f
                spawnParticle()
            }
            if (particles.size >= MAX_PARTICLES) emitAccumulator = 0f
        }
        val iterator = particles.iterator()
        while (iterator.hasNext()) {
            val particle = iterator.next()
            particle.age += safeDt
            if (particle.age >= particle.life) {
                iterator.remove()
            } else {
                particle.x += particle.vx * safeDt
                particle.y += particle.vy * safeDt
                particle.rotation += particle.angularVelocity * safeDt
            }
        }
        val stillRunning = active || particles.isNotEmpty()
        if (simulationRunning != stillRunning) simulationRunning = stillRunning
        frameVersion++
    }

    private fun spawnParticle() {
        if (buttonRect.width <= 0f || buttonRect.height <= 0f) return
        if (particles.size >= MAX_PARTICLES) return
        val sample = sampleRoundedRectPerimeter(buttonRect, cornerRadiusPx, Random)
        val height = min(buttonRect.width, buttonRect.height)
        val speed = height * (0.38f + Random.nextFloat() * 0.42f)
        val life = 0.46f + Random.nextFloat() * 0.42f
        val sideBias = (Random.nextFloat() - 0.5f) * 0.34f
        val tangent = Offset(-sample.normal.y, sample.normal.x)
        val directionX = sample.normal.x + tangent.x * sideBias
        val directionY = sample.normal.y + tangent.y * sideBias
        val directionLength = kotlin.math.sqrt(directionX * directionX + directionY * directionY).coerceAtLeast(0.001f)
        val startOffset = height * 0.014f
        val tail = speed * life * (0.24f + Random.nextFloat() * 0.12f)
        val width = height * (0.006f + Random.nextFloat() * 0.0065f)
        particles +=
            UpdateMeteorParticle(
                x = sample.point.x + sample.normal.x * startOffset,
                y = sample.point.y + sample.normal.y * startOffset,
                vx = directionX / directionLength * speed,
                vy = directionY / directionLength * speed,
                life = life,
                tailLength = tail,
                width = width,
                colorSlot = colorCursor++,
                rotation = Random.nextFloat() * TAU,
                angularVelocity = (Random.nextFloat() - 0.5f) * 1.2f,
            )
    }

    private companion object {
        const val TAU = (PI * 2.0).toFloat()
        const val EMIT_RATE = 66f
        const val MAX_PARTICLES = 192
    }
}

internal class UpdateMeteorParticle(
    var x: Float,
    var y: Float,
    val vx: Float,
    val vy: Float,
    val life: Float,
    val tailLength: Float,
    val width: Float,
    val colorSlot: Int,
    var rotation: Float,
    val angularVelocity: Float,
) {
    var age: Float = 0f
}

private data class PerimeterSample(
    val point: Offset,
    val normal: Offset,
)

private fun sampleRoundedRectPerimeter(
    rect: Rect,
    radius: Float,
    random: Random,
): PerimeterSample {
    val r = radius.coerceIn(0f, min(rect.width, rect.height) / 2f)
    val straightH = (rect.width - 2f * r).coerceAtLeast(0f)
    val straightV = (rect.height - 2f * r).coerceAtLeast(0f)
    val arc = (PI.toFloat() / 2f) * r
    val total = 2f * (straightH + straightV) + 4f * arc
    var cursor = random.nextFloat() * total

    fun take(length: Float): Float {
        val value = cursor
        cursor -= length
        return value
    }
    if (straightH > 0f) {
        if (cursor <= straightH) {
            val t = take(straightH)
            return PerimeterSample(Offset(rect.left + r + t, rect.top), Offset(0f, -1f))
        }
        cursor -= straightH
    }
    if (arc > 0f) {
        if (cursor <= arc) {
            val angle = -PI.toFloat() / 2f + take(arc) / r
            val center = Offset(rect.right - r, rect.top + r)
            return PerimeterSample(
                Offset(center.x + cos(angle) * r, center.y + sin(angle) * r),
                Offset(cos(angle), sin(angle)),
            )
        }
        cursor -= arc
    }
    if (straightV > 0f) {
        if (cursor <= straightV) {
            val t = take(straightV)
            return PerimeterSample(Offset(rect.right, rect.top + r + t), Offset(1f, 0f))
        }
        cursor -= straightV
    }
    if (arc > 0f) {
        if (cursor <= arc) {
            val angle = take(arc) / r
            val center = Offset(rect.right - r, rect.bottom - r)
            return PerimeterSample(
                Offset(center.x + cos(angle) * r, center.y + sin(angle) * r),
                Offset(cos(angle), sin(angle)),
            )
        }
        cursor -= arc
    }
    if (straightH > 0f) {
        if (cursor <= straightH) {
            val t = take(straightH)
            return PerimeterSample(Offset(rect.right - r - t, rect.bottom), Offset(0f, 1f))
        }
        cursor -= straightH
    }
    if (arc > 0f) {
        if (cursor <= arc) {
            val angle = PI.toFloat() / 2f + take(arc) / r
            val center = Offset(rect.left + r, rect.bottom - r)
            return PerimeterSample(
                Offset(center.x + cos(angle) * r, center.y + sin(angle) * r),
                Offset(cos(angle), sin(angle)),
            )
        }
        cursor -= arc
    }
    if (straightV > 0f) {
        if (cursor <= straightV) {
            val t = take(straightV)
            return PerimeterSample(Offset(rect.left, rect.bottom - r - t), Offset(-1f, 0f))
        }
        cursor -= straightV
    }
    if (arc > 0f) {
        val angle = PI.toFloat() + take(arc) / r
        val center = Offset(rect.left + r, rect.top + r)
        return PerimeterSample(
            Offset(center.x + cos(angle) * r, center.y + sin(angle) * r),
            Offset(cos(angle), sin(angle)),
        )
    }
    return PerimeterSample(Offset(rect.left, rect.top), Offset(-1f, -1f))
}

@Composable
internal fun UpdateMeteorOverlay(
    active: Boolean,
    buttonRect: Rect,
    cornerRadiusPx: Float,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val colors =
        remember(scheme.primary, scheme.secondary, scheme.tertiary) {
            meteorColors(
                primary = scheme.primary,
                secondary = scheme.secondary,
                tertiary = scheme.tertiary,
            )
        }
    val state = remember { UpdateMeteorState() }
    LaunchedEffect(buttonRect, cornerRadiusPx) {
        state.updateGeometry(buttonRect, cornerRadiusPx)
    }
    LaunchedEffect(active) {
        state.setEmitting(active)
        if (!active) state.step(0f)
    }
    val running = state.simulationRunning
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (state.simulationRunning && isActive) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
            last = now
            state.step(dt)
        }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        state.frameVersion
        state.particles.forEach { particle ->
            val t = (particle.age / particle.life).coerceIn(0f, 1f)
            val speed = kotlin.math.sqrt(particle.vx * particle.vx + particle.vy * particle.vy).coerceAtLeast(0.001f)
            val tailScale = 1f - t * 0.3f
            val tailX = particle.x - (particle.vx / speed) * particle.tailLength * tailScale
            val tailY = particle.y - (particle.vy / speed) * particle.tailLength * tailScale
            val fade = if (t < 0.16f) t / 0.16f else (1f - t) / 0.84f
            val alpha = fade.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
            val color = colors[((particle.colorSlot % colors.size) + colors.size) % colors.size]
            val head = Offset(particle.x, particle.y)
            val tail = Offset(tailX, tailY)
            drawLine(
                color = color.copy(alpha = 0.2f * alpha),
                start = tail,
                end = head,
                strokeWidth = particle.width * 2.35f,
                cap = StrokeCap.Round,
            )
            drawLine(
                brush =
                    Brush.linearGradient(
                        colors =
                            listOf(
                                color.copy(alpha = 0f),
                                color.copy(alpha = 0.68f * alpha),
                                Color.White.copy(alpha = 0.92f * alpha),
                            ),
                        start = tail,
                        end = head,
                    ),
                start = tail,
                end = head,
                strokeWidth = particle.width,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = color.copy(alpha = 0.38f * alpha),
                radius = particle.width * 1.45f,
                center = head,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.95f * alpha),
                radius = particle.width * 0.62f,
                center = head,
            )
        }
    }
}
