package com.kyant.backdrop.catalog

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretRedactorTest {
    @Test
    fun redactsCookieHeaderEntirely() {
        val redacted = SecretRedactor.redact("request Cookie: MUSIC_U=music-u-secret; __csrf=csrf-secret")
        assertFalse(redacted.contains("music-u-secret"))
        assertFalse(redacted.contains("csrf-secret"))
        assertTrue(redacted.contains("Cookie: ***"))
    }

    @Test
    fun redactsQueryAndJsonSecrets() {
        val line =
            "GET /x?cookie=MUSIC_U%3Dabc&token=proxy-secret&x=1 " +
                "{\"cookie\":\"MUSIC_U=json-secret\",\"token\":\"json-token\"}"
        val redacted = SecretRedactor.redact(line)
        assertFalse(redacted.contains("MUSIC_U%3Dabc"))
        assertFalse(redacted.contains("proxy-secret"))
        assertFalse(redacted.contains("json-secret"))
        assertFalse(redacted.contains("json-token"))
        assertTrue(redacted.contains("x=1"))
    }

    @Test
    fun redactsKugouAndQqCredentials() {
        val line = "token=kugou-secret;userid=123456 qqmusic_key=qq-secret Authorization: Bearer bearer-secret"
        val redacted = SecretRedactor.redact(line)
        assertFalse(redacted.contains("kugou-secret"))
        assertFalse(redacted.contains("123456"))
        assertFalse(redacted.contains("qq-secret"))
        assertFalse(redacted.contains("bearer-secret"))
        assertTrue(redacted.contains("userid=***"))
    }

    @Test
    fun leavesOrdinaryLogLinesUntouched() {
        val line = "resolved url in 123 ms status=200"
        assertTrue(SecretRedactor.redact(line) == line)
    }
}
