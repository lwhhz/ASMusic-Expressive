package com.kyant.backdrop.catalog

import android.content.Context

/** Release builds never auto-import login cookies from external files. */
@Suppress("UNUSED_PARAMETER")
internal fun injectLegacyCookie(
    app: Context,
    config: AppConfig,
) {
    // Intentionally empty.
}
