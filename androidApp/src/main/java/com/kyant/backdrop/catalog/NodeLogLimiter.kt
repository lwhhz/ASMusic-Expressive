package com.kyant.backdrop.catalog

/** Bounds logcat output from the Node child process: line truncation + per-second line quota. */
internal class NodeLogLimiter(
    private val maxLinesPerWindow: Int = 30,
    private val windowMs: Long = 1000L,
    private val maxLineChars: Int = 1024,
) {
    private var windowStartMs = -1L
    private var emitted = 0
    private var dropped = 0

    fun accept(
        rawLine: String,
        nowMs: Long,
    ): List<String> {
        val out = ArrayList<String>(2)
        if (windowStartMs < 0 || nowMs - windowStartMs >= windowMs) {
            if (dropped > 0) out.add("[node-log] dropped $dropped lines")
            windowStartMs = nowMs
            emitted = 0
            dropped = 0
        }
        val sanitized = rawLine.replace("\u0000", "")
        val suffix = "…[truncated]"
        val line =
            if (sanitized.length > maxLineChars) {
                val keep = (maxLineChars - suffix.length).coerceAtLeast(1)
                sanitized.substring(0, keep) + suffix
            } else {
                sanitized
            }
        if (emitted >= maxLinesPerWindow) {
            dropped++
            return out
        }
        emitted++
        out.add(line)
        return out
    }
}
