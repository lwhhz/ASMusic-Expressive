package com.asmusic.expressive.ui.design

/** Pure motion decisions so the reduced-motion policy can be unit-tested off-device. */
object MotionPolicy {
    /** Wavy progress is a playing-state cue, never decoration on a paused or reduced-motion screen. */
    fun useWavyProgress(
        isPlaying: Boolean,
        reduceMotion: Boolean,
    ): Boolean = isPlaying && !reduceMotion

    /** Cover breathing only while audio is actually playing and motion is allowed. */
    fun useBreathingArtwork(
        isPlaying: Boolean,
        reduceMotion: Boolean,
    ): Boolean = isPlaying && !reduceMotion

    /** Pixi fluid background is replaced by a static blurred cover when motion is reduced. */
    fun useAmllFluidBackground(reduceMotion: Boolean): Boolean = !reduceMotion
}
