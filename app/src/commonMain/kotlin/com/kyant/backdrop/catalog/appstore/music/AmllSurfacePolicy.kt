package com.kyant.backdrop.catalog.appstore.music

/**
 * Controls when the hidden/visible AMLL WebView surface may stay composed.
 * By default the surface exists only while the immersive lyric page is open, so
 * Pixi/WebGL does not keep rendering in the background after it is closed.
 */
object AmllSurfacePolicy {
    const val WARM_IDLE_RELEASE_MS = 60_000L

    fun shouldShowSurface(
        immersiveOpen: Boolean,
        keepWarm: Boolean,
        playing: Boolean,
    ): Boolean = immersiveOpen || (keepWarm && playing)
}
