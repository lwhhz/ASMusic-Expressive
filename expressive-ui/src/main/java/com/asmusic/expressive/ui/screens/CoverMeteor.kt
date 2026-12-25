package com.asmusic.expressive.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Shared animation state for the hidden "hold the cover to like" easter egg.
 *
 * The player screen owns one instance so the meteor canvas can sit behind the artwork while the
 * artwork reports its root bounds and drives the hold-to-charge progress.
 */
internal class CoverMeteorState {
    val charge = Animatable(0f)
    val punch = Animatable(0f)

    var active by mutableStateOf(false)
        private set

    var simulationRunning by mutableStateOf(false)
        private set

    var frameVersion by mutableLongStateOf(0L)
        private set

    var coverCenterInRoot by mutableStateOf(Offset.Zero)
        private set

    var coverRadiusPx by mutableFloatStateOf(0f)
        private set

    var overlayOrigin by mutableStateOf(Offset.Zero)
        private set

    internal val particles = mutableListOf<MeteorParticle>()
    internal val shockwaves = mutableListOf<MeteorShockwave>()
    private var emitAccumulator = 0f
    private var colorCursor = 0

    fun updateCoverBounds(
        centerInRoot: Offset,
        radiusPx: Float,
    ) {
        coverCenterInRoot = centerInRoot
        coverRadiusPx = radiusPx.coerceAtLeast(0f)
    }

    fun updateOverlayOrigin(origin: Offset) {
        overlayOrigin = origin
    }

    suspend fun reset() {
        active = false
        simulationRunning = false
        particles.clear()
        shockwaves.clear()
        emitAccumulator = 0f
        charge.stop()
        punch.stop()
        charge.snapTo(0f)
        punch.snapTo(0f)
        frameVersion++
    }

    suspend fun beginCharge() {
        charge.stop()
        punch.stop()
        charge.snapTo(0f)
        emitAccumulator = 0f
        active = true
        simulationRunning = true
        frameVersion++
    }

    suspend fun setCharge(value: Float) {
        charge.snapTo(value.coerceIn(0f, 1f))
    }

    fun stopEmission() {
        active = false
        simulationRunning = true
    }

    fun triggerBurst() {
        val center = coverCenterInRoot - overlayOrigin
        val visualRadius = coverRadiusPx * (1f + 0.12f * charge.value + 0.06f * punch.value)
        active = false
        simulationRunning = true
        if (visualRadius > 0f) {
            shockwaves +=
                MeteorShockwave(
                    startRadius = visualRadius * 0.86f,
                    endRadius = visualRadius * 2.72f,
                    life = 0.7f,
                    width = visualRadius * 0.048f,
                )
            shockwaves +=
                MeteorShockwave(
                    startRadius = visualRadius * 0.72f,
                    endRadius = visualRadius * 2.05f,
                    life = 0.52f,
                    width = visualRadius * 0.03f,
                )
            repeat(BURST_PARTICLES) {
                spawnParticle(center = center, visualRadius = visualRadius, charge = 1f, burst = true)
            }
        }
        frameVersion++
    }

    fun step(dt: Float) {
        val center = coverCenterInRoot - overlayOrigin
        val visualRadius = coverRadiusPx * (1f + 0.12f * charge.value + 0.06f * punch.value)
        if (active && coverRadiusPx > 0f) {
            val c = charge.value.coerceIn(0f, 1f)
            val rate = 4f + 84f * c * c
            emitAccumulator = (emitAccumulator + rate * dt).coerceAtMost(6f)
            while (emitAccumulator >= 1f && particles.size < MAX_PARTICLES) {
                emitAccumulator -= 1f
                spawnParticle(center = center, visualRadius = visualRadius, charge = c, burst = false)
            }
            if (particles.size >= MAX_PARTICLES) emitAccumulator = 0f
        }
        val particleIterator = particles.iterator()
        while (particleIterator.hasNext()) {
            val particle = particleIterator.next()
            particle.age += dt
            if (particle.age >= particle.life) {
                particleIterator.remove()
            } else {
                particle.x += particle.vx * dt
                particle.y += particle.vy * dt
            }
        }
        val shockIterator = shockwaves.iterator()
        while (shockIterator.hasNext()) {
            val shock = shockIterator.next()
            shock.age += dt
            if (shock.age >= shock.life) shockIterator.remove()
        }
        val stillRunning = active || particles.isNotEmpty() || shockwaves.isNotEmpty()
        if (simulationRunning != stillRunning) simulationRunning = stillRunning
        frameVersion++
    }

    private fun spawnParticle(
        center: Offset,
        visualRadius: Float,
        charge: Float,
        burst: Boolean,
    ) {
        if (coverRadiusPx <= 0f || particles.size >= MAX_PARTICLES + BURST_PARTICLES) return
        val angle = Random.nextFloat() * TAU
        val dirX = cos(angle)
        val dirY = sin(angle)
        val startRadius =
            visualRadius *
                if (burst) {
                    0.9f + Random.nextFloat() * 0.14f
                } else {
                    0.94f + Random.nextFloat() * 0.1f
                }
        val speed =
            if (burst) {
                visualRadius * (2.2f + Random.nextFloat() * 2.2f)
            } else {
                visualRadius * (0.85f + Random.nextFloat() * 1.15f) * (0.72f + charge * 0.75f)
            }
        val life =
            if (burst) {
                0.72f + Random.nextFloat() * 0.62f
            } else {
                0.6f + Random.nextFloat() * 0.52f
            }
        val tail =
            speed * life *
                if (burst) {
                    0.32f + Random.nextFloat() * 0.14f
                } else {
                    0.4f + Random.nextFloat() * 0.18f
                }
        val width =
            visualRadius *
                if (burst) {
                    0.016f + Random.nextFloat() * 0.018f
                } else {
                    0.012f + Random.nextFloat() * 0.014f
                }
        particles +=
            MeteorParticle(
                x = center.x + dirX * startRadius,
                y = center.y + dirY * startRadius,
                vx = dirX * speed,
                vy = dirY * speed,
                life = life,
                tailLength = tail,
                width = width,
                colorSlot = colorCursor++,
                isBurst = burst,
            )
    }

    private companion object {
        const val TAU = (PI * 2.0).toFloat()
        const val MAX_PARTICLES = 220
        const val BURST_PARTICLES = 88
    }
}

internal class MeteorParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val life: Float,
    val tailLength: Float,
    val width: Float,
    val colorSlot: Int,
    val isBurst: Boolean,
) {
    var age: Float = 0f
}

internal class MeteorShockwave(
    val startRadius: Float,
    val endRadius: Float,
    val life: Float,
    val width: Float,
) {
    var age: Float = 0f
}

@Composable
internal fun CoverMeteorOverlay(
    state: CoverMeteorState,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val colors =
        remember(scheme.primary, scheme.secondary, scheme.tertiary, scheme.surface) {
            meteorColors(
                primary = scheme.primary,
                secondary = scheme.secondary,
                tertiary = scheme.tertiary,
            )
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
    Canvas(
        modifier =
            modifier.fillMaxSize().onGloballyPositioned { coordinates ->
                state.updateOverlayOrigin(coordinates.positionInRoot())
            },
    ) {
        // Reading the frame counter keeps the canvas invalidating while particles are alive.
        state.frameVersion
        val center = state.coverCenterInRoot - state.overlayOrigin
        val radius = state.coverRadiusPx
        if (radius <= 0f) return@Canvas
        val chargeValue = state.charge.value.coerceIn(0f, 1f)
        val punchValue = state.punch.value.coerceIn(0f, 1f)
        val visualRadius = radius * (1f + 0.12f * chargeValue + 0.06f * punchValue)
        val energy = (chargeValue * 0.85f + punchValue).coerceIn(0f, 1f)
        if (energy > 0.01f) {
            val primaryMeteor = colors.first()
            val secondaryMeteor = colors.getOrElse(1) { primaryMeteor }
            val glowRadius = visualRadius * (1.28f + 0.28f * chargeValue)
            drawCircle(
                brush =
                    Brush.radialGradient(
                        colors =
                            listOf(
                                primaryMeteor.copy(alpha = 0.3f * energy),
                                secondaryMeteor.copy(alpha = 0.14f * energy),
                                Color.Transparent,
                            ),
                        center = center,
                        radius = glowRadius,
                    ),
                radius = glowRadius,
                center = center,
            )
        }
        state.shockwaves.forEach { shock ->
            val t = (shock.age / shock.life).coerceIn(0f, 1f)
            val eased = 1f - (1f - t) * (1f - t)
            val shockRadius = shock.startRadius + (shock.endRadius - shock.startRadius) * eased
            val alpha = ((1f - t) * (1f - t) * 0.62f).coerceIn(0f, 1f)
            drawCircle(
                color = colors.first().copy(alpha = alpha),
                radius = shockRadius,
                center = center,
                style = Stroke(width = shock.width * (1f - t * 0.45f)),
            )
        }
        state.particles.forEach { particle ->
            val t = (particle.age / particle.life).coerceIn(0f, 1f)
            val speed = sqrt(particle.vx * particle.vx + particle.vy * particle.vy).coerceAtLeast(0.001f)
            val tailScale = 1f - t * 0.35f
            val tailX = particle.x - (particle.vx / speed) * particle.tailLength * tailScale
            val tailY = particle.y - (particle.vy / speed) * particle.tailLength * tailScale
            val linearFade = if (t < 0.15f) t / 0.15f else (1f - t) / 0.85f
            val alpha = linearFade.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
            val color = colors[((particle.colorSlot % colors.size) + colors.size) % colors.size]
            val head = Offset(particle.x, particle.y)
            val tail = Offset(tailX, tailY)
            drawLine(
                color = color.copy(alpha = 0.26f * alpha),
                start = tail,
                end = head,
                strokeWidth = particle.width * 2.5f,
                cap = StrokeCap.Round,
            )
            drawLine(
                brush =
                    Brush.linearGradient(
                        colors =
                            listOf(
                                color.copy(alpha = 0f),
                                color.copy(alpha = 0.72f * alpha),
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
            if (particle.isBurst) {
                drawCircle(
                    color = color.copy(alpha = 0.42f * alpha),
                    radius = particle.width * 1.6f,
                    center = head,
                )
            }
            drawCircle(
                color = Color.White.copy(alpha = 0.95f * alpha),
                radius = particle.width * 0.66f,
                center = head,
            )
        }
    }
}

private data class MeteorHsl(
    val hue: Float,
    val saturation: Float,
    val lightness: Float,
)

private fun Color.toMeteorHsl(): MeteorHsl {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val delta = max - min
    val lightness = (max + min) / 2f
    val saturation =
        if (delta == 0f) {
            0f
        } else {
            delta / (1f - kotlin.math.abs(2f * lightness - 1f)).coerceAtLeast(0.0001f)
        }
    val hue =
        when {
            delta == 0f -> 0f
            max == red -> 60f * (((green - blue) / delta) % 6f)
            max == green -> 60f * (((blue - red) / delta) + 2f)
            else -> 60f * (((red - green) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }
    return MeteorHsl(hue, saturation.coerceIn(0f, 1f), lightness.coerceIn(0f, 1f))
}

internal fun meteorColors(
    primary: Color,
    secondary: Color,
    tertiary: Color,
): List<Color> {
    // Keep every meteor on a theme hue (primary/secondary/tertiary) and build explicit
    // dark / mid / bright tones so the shower has depth without drifting into cover colors.
    val roles = listOf(primary, secondary, tertiary)
    val tones = listOf(0.50f, 0.32f, 0.70f, 0.82f)
    return roles
        .flatMap { role ->
            val hsl = role.toMeteorHsl()
            val saturation = hsl.saturation.coerceIn(0.46f, 0.9f)
            tones.map { lightness -> Color.hsl(hsl.hue, saturation, lightness) }
        }.distinct()
}
