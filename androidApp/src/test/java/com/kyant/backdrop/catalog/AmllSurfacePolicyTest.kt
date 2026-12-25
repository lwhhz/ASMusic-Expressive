package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.AmllSurfacePolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class AmllSurfacePolicyTest {
    @Test fun defaultOffKeepsSurfaceClosedWhilePlayingOutsideImmersive() {
        assertEquals(
            false,
            AmllSurfacePolicy.shouldShowSurface(immersiveOpen = false, keepWarm = false, playing = true),
        )
        assertEquals(
            false,
            AmllSurfacePolicy.shouldShowSurface(immersiveOpen = false, keepWarm = false, playing = false),
        )
    }

    @Test fun immersivePageAlwaysShowsSurface() {
        assertEquals(
            true,
            AmllSurfacePolicy.shouldShowSurface(immersiveOpen = true, keepWarm = false, playing = false),
        )
        assertEquals(
            true,
            AmllSurfacePolicy.shouldShowSurface(immersiveOpen = true, keepWarm = true, playing = true),
        )
    }

    @Test fun warmOptionKeepsHiddenSurfaceOnlyWhilePlaying() {
        assertEquals(
            true,
            AmllSurfacePolicy.shouldShowSurface(immersiveOpen = false, keepWarm = true, playing = true),
        )
        assertEquals(
            false,
            AmllSurfacePolicy.shouldShowSurface(immersiveOpen = false, keepWarm = true, playing = false),
        )
        assertEquals(60_000L, AmllSurfacePolicy.WARM_IDLE_RELEASE_MS)
    }
}
