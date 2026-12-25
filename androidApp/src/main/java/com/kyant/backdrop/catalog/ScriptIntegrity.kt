package com.kyant.backdrop.catalog

import java.security.MessageDigest

/** SHA-256 helpers for pinned remote audio-source scripts. */
internal object ScriptIntegrity {
    private val SHA256_HEX = Regex("^[0-9a-f]{64}$")
    private const val HEX = "0123456789abcdef"

    fun isValidSha256(value: String): Boolean = SHA256_HEX.matches(value)

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xff
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0f]
        }
        return String(out)
    }

    fun matchesSha256(
        bytes: ByteArray,
        expectedHex: String,
    ): Boolean {
        val expected = expectedHex.trim().lowercase()
        if (!isValidSha256(expected)) return false
        return MessageDigest.isEqual(
            sha256Hex(bytes).toByteArray(Charsets.US_ASCII),
            expected.toByteArray(Charsets.US_ASCII),
        )
    }
}
