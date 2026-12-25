package com.kyant.backdrop.catalog

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * 酷狗设备标识 dfid 的注册 / 持久化 / 缓存与 Authorization 头拼装。
 */
class KugouNodeSessionTest {
    private fun registerJson(dfid: String): JSONObject = JSONObject("""{"status":1,"error_code":0,"data":{"dfid":"$dfid"}}""")

    // ---- KugouNodeAuth ----

    @Test
    fun composeCookieJoinsLoginAndDfidWithoutSpaces() {
        assertEquals(
            "token=abc;userid=123;dfid=dfid24",
            KugouNodeAuth.composeCookie("token=abc;userid=123", "dfid24"),
        )
        // 登录凭据可能带 Cookie: 前缀和空格；上游 Authorization 解析不 trim key，必须去掉空格
        assertEquals(
            "token=abc;userid=123;dfid=dfid24",
            KugouNodeAuth.composeCookie("Cookie: token=abc; userid=123", " dfid24 "),
        )
    }

    @Test
    fun composeCookieDfidOverridesExistingAndSkipsMalformedSegments() {
        assertEquals(
            "token=abc;dfid=new;userid=123",
            KugouNodeAuth.composeCookie("token=abc; dfid=old; userid=123", "new"),
        )
        assertEquals(
            "userid=9;dfid=d",
            KugouNodeAuth.composeCookie("broken;=no-key;token=;userid=9", "d"),
        )
        assertEquals("", KugouNodeAuth.composeCookie(null, null))
        assertEquals("", KugouNodeAuth.composeCookie("  ", "  "))
    }

    @Test
    fun parseDfidReadsRegisterResponse() {
        assertEquals("24charid", KugouNodeAuth.parseDfid(registerJson("24charid")))
        assertEquals("24charid", KugouNodeAuth.parseDfid(JSONObject("""{"data":{"dfid":"24charid"}}""")))
        assertNull(KugouNodeAuth.parseDfid(null))
        assertNull(KugouNodeAuth.parseDfid(JSONObject("""{"status":0,"error_code":1,"data":{"dfid":"x"}}""")))
        assertNull(KugouNodeAuth.parseDfid(JSONObject("""{"status":1,"data":{"dfid":"  "}}""")))
        assertNull(KugouNodeAuth.parseDfid(JSONObject("""{"status":1,"data":{}}""")))
    }

    // ---- KugouNodeSession ----

    @Test
    fun ensureDfidReusesPersistedValueWithoutRegistering() =
        runBlocking {
            var persisted: String? = "stored-dfid-24chars-0001"
            var registerCalls = 0
            val session =
                KugouNodeSession(
                    readDfid = { persisted },
                    writeDfid = { persisted = it },
                    register = {
                        registerCalls++
                        registerJson("should-not-be-used")
                    },
                )

            assertEquals("stored-dfid-24chars-0001", session.ensureDfid())
            assertEquals("stored-dfid-24chars-0001", session.ensureDfid())
            assertEquals(0, registerCalls)
            assertEquals("stored-dfid-24chars-0001", persisted)
        }

    @Test
    fun ensureDfidRegistersPersistsAndCachesOnce() =
        runBlocking {
            var persisted: String? = null
            var registerCalls = 0
            val session =
                KugouNodeSession(
                    readDfid = { persisted },
                    writeDfid = { persisted = it },
                    register = {
                        registerCalls++
                        registerJson("fresh-dfid-24chars-0001")
                    },
                )

            assertEquals("fresh-dfid-24chars-0001", session.ensureDfid())
            assertEquals("fresh-dfid-24chars-0001", persisted)
            assertEquals("fresh-dfid-24chars-0001", session.ensureDfid())
            assertEquals(1, registerCalls)
        }

    @Test
    fun ensureDfidConcurrentCallersRegisterOnlyOnce() =
        runBlocking {
            var persisted: String? = null
            val registerCalls = AtomicInteger(0)
            val session =
                KugouNodeSession(
                    readDfid = { persisted },
                    writeDfid = { persisted = it },
                    register = {
                        val call = registerCalls.incrementAndGet()
                        delay(30)
                        registerJson(if (call == 1) "concurrent-dfid-000001" else "unexpected-second-call")
                    },
                )

            val results =
                coroutineScope {
                    (1..4)
                        .map {
                            async(Dispatchers.Default) { session.ensureDfid() }
                        }.awaitAll()
                }
            assertEquals(List(4) { "concurrent-dfid-000001" }, results)
            assertEquals(1, registerCalls.get())
            assertEquals("concurrent-dfid-000001", persisted)
        }

    @Test
    fun ensureDfidFailureIsNotPersistedAndRetriesNextTime() =
        runBlocking {
            var persisted: String? = null
            var registerCalls = 0
            val session =
                KugouNodeSession(
                    readDfid = { persisted },
                    writeDfid = { persisted = it },
                    register = {
                        registerCalls++
                        if (registerCalls == 1) throw IOException("offline")
                        registerJson("retry-dfid-000000001")
                    },
                )

            assertNull(session.ensureDfid())
            assertNull(persisted)
            assertEquals("retry-dfid-000000001", session.ensureDfid())
            assertEquals("retry-dfid-000000001", persisted)
            assertEquals(2, registerCalls)
        }

    @Test
    fun ensureDfidIgnoresBlankStoredValueAndRejectsErrorStatus() =
        runBlocking {
            var persisted: String? = "   "
            var registerCalls = 0
            val session =
                KugouNodeSession(
                    readDfid = { persisted },
                    writeDfid = { persisted = it },
                    register = {
                        registerCalls++
                        JSONObject("""{"status":0,"error_code":123,"data":{"dfid":"bad"}}""")
                    },
                )

            assertNull(session.ensureDfid())
            assertEquals("   ", persisted)
            assertEquals(1, registerCalls)
        }

    @Test
    fun cookieParamCombinesLoginCookieAndDfid() =
        runBlocking {
            val session =
                KugouNodeSession(
                    readDfid = { "dfid-24chars-000000001" },
                    writeDfid = {},
                    register = { null },
                )

            assertEquals(
                "token=t1;userid=42;dfid=dfid-24chars-000000001",
                session.cookieParam("token=t1;userid=42"),
            )
            assertEquals("dfid=dfid-24chars-000000001", session.cookieParam(null))
        }

    @Test
    fun cookieParamFallsBackToLoginCookieWhenRegistrationFails() =
        runBlocking {
            val session =
                KugouNodeSession(
                    readDfid = { null },
                    writeDfid = {},
                    register = { throw IOException("offline") },
                )

            assertEquals("token=t1;userid=42", session.cookieParam("token=t1;userid=42"))
            assertNull(session.cookieParam(null))
        }
}
