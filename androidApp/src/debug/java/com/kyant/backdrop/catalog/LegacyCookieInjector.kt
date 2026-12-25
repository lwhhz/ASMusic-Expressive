package com.kyant.backdrop.catalog

import android.content.Context
import java.io.File

/**
 * Debug-only local recovery channel: pushing cookie.txt into the app's external files
 * directory injects an already-authorized QR cookie once and removes the file.
 * The release variant provides a no-op implementation.
 */
internal fun injectLegacyCookie(
    app: Context,
    config: AppConfig,
) {
    runCatching {
        val cookieFile = File(app.getExternalFilesDir(null), "cookie.txt")
        if (cookieFile.exists()) {
            val raw = cookieFile.readText().trim()
            if (raw.isNotBlank()) config.cookie = cleanCookie(raw)
            cookieFile.delete()
        }
    }
}
