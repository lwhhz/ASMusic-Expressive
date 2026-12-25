package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Node 就绪探测：轮询 /health、down/missing 立即失败、就绪后的平台钩子
 * （QQ 同步资料 / 酷狗注册 dfid）不阻塞就绪。
 */
class NodeReadinessCheckerTest {
    private class Harness(
        private val health: List<JSONObject?>,
        private val nodeReady: Boolean = true,
        private val syncFailure: Boolean = false,
        private val prepareFailure: Boolean = false,
        maxAttempts: Int = 40,
    ) {
        val delays = ArrayList<Long>()
        var healthCalls = 0
        var ensureCalls = 0
        var syncCalls = 0
        var prepareCalls = 0

        val checker =
            NodeReadinessChecker(
                ensureNode = {
                    ensureCalls++
                    nodeReady
                },
                nodeLastError = { "boom" },
                fetchHealth = {
                    val index = healthCalls.coerceAtMost(health.lastIndex)
                    healthCalls++
                    health[index]
                },
                syncQqProfile = {
                    syncCalls++
                    if (syncFailure) error("sync failed")
                },
                prepareKugou = {
                    prepareCalls++
                    if (prepareFailure) error("register failed")
                },
                delay = { ms -> delays += ms },
                maxAttempts = maxAttempts,
                pollIntervalMs = 500L,
            )
    }

    @Test
    fun qqReadyPollsUntilReadyThenSyncsProfileOnly() =
        runBlocking {
            val h =
                Harness(
                    health =
                        listOf(
                            JSONObject("""{"ok":true,"tx":"starting","kg":"starting"}"""),
                            JSONObject("""{"ok":true,"tx":"ready","kg":"ready"}"""),
                        ),
                )

            assertTrue(h.checker.awaitReady(MusicPlatform.QQMusic))
            assertEquals(2, h.healthCalls)
            assertEquals(1, h.syncCalls)
            assertEquals(0, h.prepareCalls)
            assertEquals(listOf(500L), h.delays)
        }

    @Test
    fun kugouReadyPreparesDfidWithoutSyncingQq() =
        runBlocking {
            val h = Harness(health = listOf(JSONObject("""{"tx":"starting","kg":"ready"}""")))

            assertTrue(h.checker.awaitReady(MusicPlatform.Kugou))
            assertEquals(0, h.syncCalls)
            assertEquals(1, h.prepareCalls)
            assertEquals(emptyList<Long>(), h.delays)
        }

    @Test
    fun qqSyncFailureStillReportsReady() =
        runBlocking {
            val h = Harness(health = listOf(JSONObject("""{"tx":"ready"}""")), syncFailure = true)

            assertTrue(h.checker.awaitReady(MusicPlatform.QQMusic))
            assertEquals(1, h.syncCalls)
        }

    @Test
    fun kugouPrepareFailureStillReportsReady() =
        runBlocking {
            val h = Harness(health = listOf(JSONObject("""{"kg":"ready"}""")), prepareFailure = true)

            assertTrue(h.checker.awaitReady(MusicPlatform.Kugou))
            assertEquals(1, h.prepareCalls)
        }

    @Test
    fun downOrMissingFailsImmediatelyWithoutWaiting() =
        runBlocking {
            val down = Harness(health = listOf(JSONObject("""{"tx":"down"}""")))
            assertFalse(down.checker.awaitReady(MusicPlatform.QQMusic))
            assertEquals(0, down.syncCalls)
            assertEquals(emptyList<Long>(), down.delays)

            val missing = Harness(health = listOf(JSONObject("""{"kg":"missing"}""")))
            assertFalse(missing.checker.awaitReady(MusicPlatform.Kugou))
            assertEquals(0, missing.prepareCalls)
            assertEquals(emptyList<Long>(), missing.delays)
        }

    @Test
    fun nodeRuntimeUnavailableFailsBeforeHealthPoll() =
        runBlocking {
            val h = Harness(health = listOf(JSONObject("""{"tx":"ready"}""")), nodeReady = false)

            assertFalse(h.checker.awaitReady(MusicPlatform.QQMusic))
            assertEquals(1, h.ensureCalls)
            assertEquals(0, h.healthCalls)
            assertEquals(0, h.syncCalls)
        }

    @Test
    fun neteaseReadyWithoutPlatformFieldsAndRunsNoPlatformHooks() =
        runBlocking {
            val h = Harness(health = listOf(JSONObject("""{"ok":true}""")))

            assertTrue(h.checker.awaitReady(MusicPlatform.Netease))
            assertEquals(0, h.syncCalls)
            assertEquals(0, h.prepareCalls)
            assertTrue(h.checker.awaitReady(MusicPlatform.Local))
            assertEquals(0, h.syncCalls)
            assertEquals(0, h.prepareCalls)
        }

    @Test
    fun exhaustsAttemptsWhenNeverReady() =
        runBlocking {
            val h =
                Harness(
                    health = listOf(JSONObject("""{"tx":"starting"}""")),
                    maxAttempts = 2,
                )

            assertFalse(h.checker.awaitReady(MusicPlatform.QQMusic))
            assertEquals(2, h.healthCalls)
            assertEquals(listOf(500L, 500L), h.delays)
            assertEquals(0, h.syncCalls)
        }
}
