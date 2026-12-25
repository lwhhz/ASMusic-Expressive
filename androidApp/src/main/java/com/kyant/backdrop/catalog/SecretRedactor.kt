package com.kyant.backdrop.catalog

/** Strips cookies/tokens before third-party process output reaches logcat. */
object SecretRedactor {
    private val cookieHeader = Regex("(?i)\\b(cookie\\s*:\\s*)([^\\r\\n]*)")
    private val authHeader = Regex("(?i)\\b(authorization\\s*[:=]\\s*(?:bearer\\s+)?)(?!\\*\\*\\*)([^\\s,;\"']+)")
    private val jsonSecret =
        Regex(
            "(?i)(\"(?:cookie|cookie_tx|cookie_kg|token|proxy_?token|MUSIC_U|qqmusic_key|qm_keyst|authorization|password)\"\\s*:\\s*\")([^\"]*)\"",
        )
    private val keyValue =
        Regex(
            "(?i)\\b(MUSIC_U|qqmusic_key|qm_keyst|p_skey|p_uin|skey|__csrf|proxy_?token|access_token|refresh_token|token|cookie_tx|cookie_kg|cookie|userid|password|passwd|secret)\\s*([=:])\\s*(?!\\*\\*\\*)([^;&\\s\"',<>]+)",
        )

    fun redact(text: String): String {
        if (text.isEmpty()) return text
        var out = cookieHeader.replace(text) { m -> m.groupValues[1] + "***" }
        out = authHeader.replace(out) { m -> m.groupValues[1] + "***" }
        out = jsonSecret.replace(out) { m -> m.groupValues[1] + "***\"" }
        out = keyValue.replace(out) { m -> m.groupValues[1] + m.groupValues[2] + "***" }
        return out
    }
}
