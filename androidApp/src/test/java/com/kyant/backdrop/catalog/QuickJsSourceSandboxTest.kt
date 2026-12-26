package com.kyant.backdrop.catalog

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * QuickJS 用户音源沙箱：LX 协议兼容、安全边界（无 process / fs / 动态 import / 文件读取）、
 * 死循环中断、内存上限与定时器清理不会拖住 evaluate。
 */
class QuickJsSourceSandboxTest {
    private val songJson =
        """{"id":"123","source":"wy","sourceId":"sid-123","name":"测试歌曲","artist":"测试歌手","duration":200000,"cover":"https://img.example.com/c.jpg"}"""

    private class FakeFetcher(
        private val handler: suspend (SourceHttpRequest) -> SourceHttpResponse,
    ) : SourceHttpFetcher {
        val requests = CopyOnWriteArrayList<SourceHttpRequest>()

        override suspend fun fetch(
            request: SourceHttpRequest,
            handle: SourceFetchHandle,
            timeoutMs: Long,
        ): SourceHttpResponse {
            requests += request
            return handler(request)
        }
    }

    private fun resolveSingle(
        script: String,
        fetcher: SourceHttpFetcher = FakeFetcher { error("unexpected network call") },
        config: QuickJsSandboxConfig = QuickJsSandboxConfig(),
    ): NodeScriptResult =
        runBlocking {
            val results =
                QuickJsSourceResolver.resolve(
                    sources = listOf("test-source" to script.trimIndent()),
                    songJson = songJson,
                    quality = "standard",
                    fetcher = fetcher,
                    config = config,
                )
            assertNotNull(results)
            assertEquals(1, results!!.size)
            results.single()
        }

    @Test
    fun simpleSourceResolveReturnsUrl() {
        val result =
            resolveSingle(
                """
                function sourceInfo() { return { name: 'Simple' }; }
                function resolve(song) {
                  var parsed = JSON.parse(song);
                  return 'https://cdn.example.com/' + parsed.id + '.mp3';
                }
                """,
            )
        assertEquals("https://cdn.example.com/123.mp3", result.url)
        assertNull(result.error)
    }

    @Test
    fun lxHandlerCanUseRequestSendAndWebApis() {
        val fetcher =
            FakeFetcher {
                SourceHttpResponse(
                    status = 200,
                    statusText = "OK",
                    url = "https://api.example.com/song",
                    headers = listOf("content-type" to "application/json"),
                    body = """{"data":{"url":"https://cdn.example.com/ok.mp3"}}""".toByteArray(),
                )
            }
        val script =
            """
            const { EVENT_NAMES, request, on, send } = globalThis.lx;
            const crypto = require('crypto');
            on(EVENT_NAMES.request, async (req) => {
              const hash = crypto.createHash('sha256').update('abc').digest('hex');
              const token = btoa(unescape(encodeURIComponent(JSON.stringify({
                id: req.info.musicInfo.songmid,
                hash: hash
              }))));
              const resp = await new Promise((resolve, reject) => {
                request(
                  'https://api.example.com/song',
                  {
                    method: 'POST',
                    headers: { 'content-type': 'application/json' },
                    body: JSON.stringify({ token: token })
                  },
                  (err, res) => err ? reject(err) : resolve(res)
                );
              });
              if (resp.statusCode !== 200 || resp.url !== 'https://api.example.com/song') {
                throw new Error('unexpected response');
              }
              if (resp.headers['content-type'] !== 'application/json') {
                throw new Error('missing response header');
              }
              const parsed = JSON.parse(resp.body);
              const u = new URL(parsed.data.url, 'https://base.example.com/');
              const bytes = new TextEncoder().encode(u.href);
              const decoded = new TextDecoder().decode(bytes);
              const buf = Buffer.from('hello', 'utf8');
              if (buf.toString('base64') !== 'aGVsbG8=' || decoded !== u.href) {
                throw new Error('web api mismatch');
              }
              send(EVENT_NAMES.request, {
                source: req.source,
                action: 'musicUrl',
                data: { url: decoded }
              });
            });
            """.trimIndent()

        val result = resolveSingle(script, fetcher)
        assertEquals("error=${result.error}", "https://cdn.example.com/ok.mp3", result.url)
        assertNull(result.error)
        val request = fetcher.requests.single()
        assertEquals("https://api.example.com/song", request.url)
        assertEquals("POST", request.method)
        assertEquals("application/json", request.headers.toMap()["content-type"])
        val body = String(request.body ?: ByteArray(0), Charsets.UTF_8)
        val token = org.json.JSONObject(body).getString("token")
        val tokenJson =
            String(
                java.util.Base64
                    .getDecoder()
                    .decode(token),
                Charsets.UTF_8,
            )
        assertTrue(tokenJson.contains("\"id\":\"sid-123\""))
        assertTrue(tokenJson.contains("\"hash\":\"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad\""))
    }

    @Test
    fun lxProtocolCompatSupportsMobileEnvScriptInfoUtilsAndRequestOptions() {
        val fetcher =
            FakeFetcher {
                SourceHttpResponse(
                    status = 200,
                    statusText = "OK",
                    url = "https://api.example.com/form",
                    headers = listOf("content-type" to "application/json"),
                    body = """{"ok":true}""".toByteArray(),
                )
            }
        val script =
            """
            /**
             * @name 测试音源
             * @description 测试描述
             * @version 2.0.0
             * @author tester
             * @homepage https://example.com/source
             */
            const { EVENT_NAMES, request, on, utils, env, currentScriptInfo } = globalThis.lx;
            on(EVENT_NAMES.request, async () => {
              if (env !== 'mobile') throw new Error('env mismatch: ' + env);
              if (
                currentScriptInfo.name !== '测试音源' ||
                currentScriptInfo.description !== '测试描述' ||
                currentScriptInfo.version !== '2.0.0' ||
                currentScriptInfo.author !== 'tester' ||
                currentScriptInfo.homepage !== 'https://example.com/source'
              ) {
                throw new Error('script info mismatch');
              }
              if (!currentScriptInfo.rawScript || currentScriptInfo.rawScript.indexOf('@name 测试音源') < 0) {
                throw new Error('rawScript missing');
              }
              if (utils.crypto.md5('abc') !== '900150983cd24fb0d6963f7d28e17f72') {
                throw new Error('md5 mismatch');
              }
              const ecb = utils.crypto.aesEncrypt(Buffer.from('hello world'), 'aes-128-ecb', 'e82ckenh8dichen8', '');
              if (Buffer.from(ecb).toString('hex') !== '5aa3f15581585a4011834699fd2472e7') {
                throw new Error('aes ecb mismatch: ' + Buffer.from(ecb).toString('hex'));
              }
              const cbc = utils.crypto.aesEncrypt('hello world', 'aes-128-cbc', Buffer.from('0123456789abcdef'), Buffer.from('abcdef0123456789'));
              if (Buffer.from(cbc).toString('hex') !== '6242beb704a47ff7ef24eefa7f75c0f4') {
                throw new Error('aes cbc mismatch: ' + Buffer.from(cbc).toString('hex'));
              }
              if (utils.buffer.bufToString(utils.buffer.from('hello'), 'hex') !== '68656c6c6f') {
                throw new Error('buffer mismatch');
              }
              const zipped = await utils.zlib.deflate(Buffer.from('hello zlib'));
              const unzipped = await utils.zlib.inflate(zipped);
              if (Buffer.from(unzipped).toString('utf8') !== 'hello zlib') {
                throw new Error('zlib mismatch');
              }
              let cancelFn = null;
              const resp = await new Promise((resolve, reject) => {
                cancelFn = request(
                  'https://api.example.com/form',
                  { method: 'POST', form: { a: '1', b: '2' }, timeout: 2000 },
                  (err, res, body) => {
                    if (err) return reject(err);
                    if (body !== res.body) return reject(new Error('body arg mismatch'));
                    resolve(res);
                  }
                );
              });
              if (typeof cancelFn !== 'function') throw new Error('cancel not returned');
              if (resp.body !== '{"ok":true}') throw new Error('unexpected body: ' + resp.body);
              return 'https://cdn.example.com/compat.mp3';
            });
            """.trimIndent()

        val result = resolveSingle(script, fetcher)
        assertEquals("error=${result.error}", "https://cdn.example.com/compat.mp3", result.url)
        assertNull(result.error)
        val request = fetcher.requests.single()
        assertEquals("POST", request.method)
        assertEquals("a=1&b=2", String(request.body ?: ByteArray(0), Charsets.UTF_8))
        val contentType = request.headers.toMap()["content-type"].orEmpty()
        assertTrue(contentType.startsWith("application/x-www-form-urlencoded"))
    }

    @Test
    fun scriptCannotAccessNodeProcessOrFilesystemAndFetchIsRestricted() {
        val script =
            """
            const { EVENT_NAMES, on } = globalThis.lx;
            on(EVENT_NAMES.request, async () => {
              if (typeof process !== 'undefined') throw new Error('process visible');
              if (typeof globalThis.process !== 'undefined') throw new Error('global process visible');

              let fsBlocked = false;
              try { require('fs'); } catch (e) {
                fsBlocked = String(e.message || e).indexOf('module not allowed') >= 0;
              }
              if (!fsBlocked) throw new Error('require fs not blocked');

              let childBlocked = false;
              try { require('node:child_process'); } catch (e) { childBlocked = true; }
              if (!childBlocked) throw new Error('child_process allowed');

              let importBlocked = false;
              try { await import('node:fs'); } catch (e) { importBlocked = true; }
              if (!importBlocked) throw new Error('dynamic import allowed');

              let fileError = '';
              try { await fetch('file:///data/data/com.asmusic.app/shared_prefs/config.xml'); }
              catch (e) { fileError = String(e && e.message ? e.message : e); }
              if (fileError.indexOf('only https URLs') < 0) throw new Error('file fetch not blocked: ' + fileError);

              let httpError = '';
              try { await fetch('http://127.0.0.1:32123/health'); }
              catch (e) { httpError = String(e && e.message ? e.message : e); }
              if (httpError.indexOf('only https URLs') < 0) throw new Error('http fetch not blocked: ' + httpError);

              let loopbackError = '';
              try { await fetch('https://127.0.0.1/'); }
              catch (e) { loopbackError = String(e && e.message ? e.message : e); }
              if (loopbackError.indexOf('blocked private address') < 0) throw new Error('loopback not blocked: ' + loopbackError);

              let localHostError = '';
              try { await fetch('https://localhost/'); }
              catch (e) { localHostError = String(e && e.message ? e.message : e); }
              if (localHostError.indexOf('blocked private host') < 0) throw new Error('localhost not blocked: ' + localHostError);

              return 'https://cdn.example.com/safe.mp3';
            });
            """.trimIndent()

        val result = resolveSingle(script, fetcher = SecureSourceFetch.shared)
        assertEquals("error=${result.error}", "https://cdn.example.com/safe.mp3", result.url)
        assertNull(result.error)
    }

    @Test
    fun clearedAndResidualTimersDoNotBlockOrFireAfterEvaluation() {
        val started = System.currentTimeMillis()
        val script =
            """
            const { EVENT_NAMES, on } = globalThis.lx;
            on(EVENT_NAMES.request, async () => {
              let clearedFired = false;
              setTimeout(() => { clearedFired = true; }, 5000);
              const id = setTimeout(() => { clearedFired = true; }, 5000);
              clearTimeout(id);
              await new Promise(resolve => setTimeout(resolve, 30));
              if (clearedFired) throw new Error('cleared timer fired');
              return 'https://cdn.example.com/timer.mp3';
            });
            """.trimIndent()

        val result = resolveSingle(script)
        val elapsed = System.currentTimeMillis() - started
        assertEquals("https://cdn.example.com/timer.mp3", result.url)
        assertNull(result.error)
        assertTrue("evaluation took ${elapsed}ms", elapsed < 1500L)
    }

    @Test
    fun infiniteLoopIsInterruptedByTimeout() {
        val started = System.currentTimeMillis()
        val script =
            """
            const { EVENT_NAMES, on } = globalThis.lx;
            on(EVENT_NAMES.request, async () => {
              while (true) {}
            });
            """.trimIndent()

        val result =
            resolveSingle(
                script,
                config = QuickJsSandboxConfig(timeoutMs = 900L, evalTimeoutMs = 700L, fetchTimeoutMs = 500L),
            )
        val elapsed = System.currentTimeMillis() - started
        assertNull(result.url)
        assertNotNull(result.error)
        assertEquals("script timeout", result.error)
        assertTrue("timeout took ${elapsed}ms", elapsed < 3000L)
    }

    @Test
    fun memoryBombIsRejectedAndNextEvaluationStillWorks() {
        val script =
            """
            const { EVENT_NAMES, on } = globalThis.lx;
            on(EVENT_NAMES.request, async () => {
              const chunks = [];
              for (let i = 0; i < 64; i++) chunks.push(new Uint8Array(1024 * 1024).fill(1));
              return 'https://cdn.example.com/oom.mp3';
            });
            """.trimIndent()

        val result =
            resolveSingle(
                script,
                config = QuickJsSandboxConfig(timeoutMs = 2000L, evalTimeoutMs = 1800L, memoryLimitBytes = 8L * 1024 * 1024),
            )
        assertNull(result.url)
        assertNotNull(result.error)
        assertTrue(
            "unexpected error: ${result.error}",
            result.error!!.contains("memory") || result.error!!.contains("timeout"),
        )

        val healthy =
            resolveSingle(
                """
                const { EVENT_NAMES, on } = globalThis.lx;
                on(EVENT_NAMES.request, async () => 'https://cdn.example.com/after-oom.mp3');
                """,
            )
        assertEquals("https://cdn.example.com/after-oom.mp3", healthy.url)
        assertNull(healthy.error)
    }

    @Test
    fun lxHandlerReceivesPlatformExtraIdsForQqAndKugou() =
        runBlocking {
            val script =
                """
                const { EVENT_NAMES, on } = globalThis.lx;
                on(EVENT_NAMES.request, async (req) => {
                  const m = req.info.musicInfo;
                  return 'https://cdn.example.com/' + m.songmid + '-' + m.strMediaMid + '-' +
                    m.mediaId + '-' + m.platformExtra + '-' + m.albumAudioId;
                });
                """.trimIndent()
            val qq =
                """{"id":"42","source":"tx","sourceId":"003abc","platformExtra":"003media","name":"q","artist":"a"}"""
            val kg =
                """{"id":"43","source":"kg","sourceId":"HASH123","platformExtra":"107","name":"k","artist":"a"}"""

            suspend fun resolve(songJson: String): String? {
                val results =
                    QuickJsSourceResolver.resolve(
                        sources = listOf("test-source" to script),
                        songJson = songJson,
                        quality = "standard",
                    )
                assertEquals(1, results!!.size)
                return results.single().url
            }
            assertEquals("https://cdn.example.com/003abc-003media-003media-003media-", resolve(qq))
            assertEquals("https://cdn.example.com/HASH123---107-107", resolve(kg))
        }

    @Test
    fun scriptSyntaxErrorReturnsErrorInsteadOfCrash() {
        val result = resolveSingle("on('request', () => { this is not valid js")
        assertNull(result.url)
        assertNotNull(result.error)
    }
}
