package com.asmusic.expressive.ui.design

import androidx.compose.runtime.staticCompositionLocalOf
import com.asmusic.expressive.ui.port.ArtworkPort

val LocalArtwork =
    staticCompositionLocalOf<ArtworkPort> {
        error("ArtworkPort was not provided to the Expressive UI tree")
    }
