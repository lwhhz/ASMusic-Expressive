package com.asmusic.expressive.ui.screens

import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateMeteorStateTest {
    @Test
    fun activeButtonEmitsSmallOutwardParticlesAndStopsWhenInactive() =
        runBlocking {
            val state = UpdateMeteorState()
            val rect = Rect(left = 30f, top = 20f, right = 410f, bottom = 132f)
            state.updateGeometry(rect, cornerRadius = 30f)
            state.setEmitting(true)

            repeat(8) { state.step(0.05f) }

            assertTrue("expected particles around the update button", state.particles.isNotEmpty())
            assertTrue("particles should be emitted at triple density", state.particles.size >= 20)
            assertTrue("particles should stay capped", state.particles.size <= 192)
            val centerX = rect.center.x
            val centerY = rect.center.y
            state.particles.forEach { particle ->
                assertTrue("button meteors should stay smaller than cover meteors", particle.width < 1.6f)
                assertTrue("button meteors should be short-tailed", particle.tailLength < 48f)
                val speed = kotlin.math.sqrt(particle.vx * particle.vx + particle.vy * particle.vy)
                assertTrue("button meteors should drift slower", speed <= rect.height * 0.85f)
                val outwardDot =
                    (particle.x - centerX) * particle.vx +
                        (particle.y - centerY) * particle.vy
                assertTrue("particles should radiate outward from the button", outwardDot > 0f)
            }
            assertTrue(
                "at least some particles should travel outside the button outline",
                state.particles.any {
                    !rect.contains(
                        androidx.compose.ui.geometry
                            .Offset(it.x, it.y),
                    )
                },
            )

            state.setEmitting(false)
            repeat(40) { state.step(0.05f) }
            assertTrue("particles should fade after the update state leaves", state.particles.isEmpty())
            assertFalse("simulation should stop once particles expire", state.simulationRunning)

            state.reset()
            assertFalse(state.active)
            assertFalse(state.simulationRunning)
            assertTrue(state.particles.isEmpty())
        }
}
