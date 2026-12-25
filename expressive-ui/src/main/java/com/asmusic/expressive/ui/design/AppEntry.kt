package com.asmusic.expressive.ui.design

import androidx.compose.runtime.compositionLocalOf

/**
 * Monotonic counter bumped by the host every time the app enters the foreground (cold launch
 * and returning from background). Header actions use it as the trigger to reroll their
 * MaterialShape silhouettes with the official morph animation on each app entry.
 */
val LocalAppEntryEpoch = compositionLocalOf { 0 }
