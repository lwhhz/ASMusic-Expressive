package com.kyant.backdrop.catalog

/**
 * Reads source metadata without executing the script.
 *
 * Playback execution lives in the isolated QuickJS sandbox
 * ([QuickJsSourceResolver]). Import-time metadata is taken from the header
 * comment when present; scripts without one are recognized by protocol markers
 * and get a filename-based fallback name instead of being executed during import.
 */
object ScriptEngine {
    data class Info(
        val name: String,
        val version: String,
        val description: String,
    )

    private const val HEADER_SCAN_LIMIT = 8 * 1024

    private val nameRe = Regex("@name\\s+([^\\r\\n*]+)")
    private val versionRe = Regex("@version\\s+([^\\r\\n*]+)")
    private val descriptionRe = Regex("@description\\s+([^\\r\\n*]+)")
    private val scriptMarkerRe = Regex("\\blx\\.(?:on|send|request)\\b|\\bsourceInfo\\s*\\(|\\bresolve\\s*\\(")

    fun info(
        source: String,
        fallbackName: String? = null,
    ): Info? {
        if (source.isBlank()) return null
        val header = source.substring(0, minOf(source.length, HEADER_SCAN_LIMIT))
        val headerName =
            nameRe
                .find(header)
                ?.groupValues
                ?.getOrNull(1)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        if (headerName == null && !scriptMarkerRe.containsMatchIn(source)) return null
        return Info(
            name = headerName ?: fallbackName?.trim()?.takeIf { it.isNotBlank() } ?: "未命名音源",
            version =
                versionRe
                    .find(header)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.trim() ?: "1.0",
            description =
                descriptionRe
                    .find(header)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.trim() ?: "LX Music 音源",
        )
    }
}
