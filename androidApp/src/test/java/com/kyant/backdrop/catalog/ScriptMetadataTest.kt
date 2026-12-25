package com.kyant.backdrop.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class ScriptMetadataTest {
    @Test
    fun metadataHeaderIsParsedWithoutExecutingBody() {
        val started = System.nanoTime()
        val info =
            ScriptEngine.info(
                """
                /**
                 * @name 头部歌单
                 * @version 2.0
                 * @description 测试描述
                 */
                while (true) {}
                """.trimIndent(),
            )
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertEquals("头部歌单", info?.name)
        assertEquals("2.0", info?.version)
        assertEquals("测试描述", info?.description)
        assertTrue("metadata lookup executed the script: ${elapsedMs}ms", elapsedMs < 500L)
    }

    @Test
    fun scriptMarkersWithoutHeaderUseFallbackName() {
        val info =
            ScriptEngine.info(
                "function sourceInfo() { return { name: 'ignored' }; }\nfunction resolve(song) { return ''; }",
                fallbackName = "sample-source",
            )
        assertEquals("sample-source", info?.name)
        assertEquals("1.0", info?.version)
        assertEquals("LX Music 音源", info?.description)
    }

    @Test
    fun lxMarkerWithoutHeaderIsAccepted() {
        val info = ScriptEngine.info("lx.on('request', async () => { lx.send('request', {}); })")
        assertNotNull(info)
        assertEquals("未命名音源", info?.name)
    }

    @Test
    fun arbitraryNonScriptTextIsRejected() {
        assertNull(ScriptEngine.info("<html><body>404 Not Found</body></html>"))
        assertNull(ScriptEngine.info("   "))
    }
}
