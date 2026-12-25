package com.asmusic.expressive.ui.design

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Height of the floating bottom stack (mini player dock + navigation bar) currently drawn on
 * top of the page content in the compact phone layout.
 *
 * Scrollable screens add this value to their bottom content padding so every item can still be
 * scrolled clear of the bars, while the content itself is free to render underneath the floating
 * surfaces instead of being clipped above an opaque backing.
 */
val LocalBottomOverlayInset = compositionLocalOf { 0.dp }
