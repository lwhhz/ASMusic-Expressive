package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Fixtures
import com.kyant.backdrop.catalog.appstore.music.MusicState
import com.kyant.backdrop.catalog.appstore.music.ScriptInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 音源脚本仓库：导入、远端下载、启用/禁用、删除与状态刷新。
 *
 * 从 [MusicBridgeImpl] 抽出的脚本管理职责。脚本本体保存在 [AppConfig.scripts]，
 * 对外只暴露 [ScriptInfo]；任何变更都会调用 [onScriptsChanged] 让桥接层清掉音源
 * 解析缓存，避免继续使用旧脚本解析出的地址。
 *
 * 读改写（查找同源记录、追加/替换、启用、删除）都在同一把锁内完成，
 * 并发导入多个脚本时不会互相覆盖。
 */
internal class ScriptRepository(
    private val read: () -> List<AppConfig.ScriptRecord>,
    private val write: (List<AppConfig.ScriptRecord>) -> Unit,
    private val onScriptsChanged: () -> Unit = {},
    private val http: OkHttpClient = defaultHttp(),
) {
    constructor(config: AppConfig, onScriptsChanged: () -> Unit = {}) : this(
        read = { config.scripts },
        write = { config.scripts = it },
        onScriptsChanged = onScriptsChanged,
    )

    private val lock = Any()

    /** 启动 / 脚本变化后把持久化记录同步到 UI 可观察状态。 */
    fun refresh(state: MusicState) {
        state.scripts =
            read().map {
                ScriptInfo(
                    it.id,
                    it.name,
                    it.version,
                    it.description,
                    it.enabled,
                    it.catalogId,
                    it.sourceUrl,
                )
            }
    }

    /** 导入本地脚本内容（名称只作为缺少 @name 时的兜底）。用户导入默认禁用。 */
    fun importScript(
        state: MusicState,
        name: String,
        content: String,
    ): ScriptInfo? = persist(state, content, catalogId = "", sourceUrl = "", fallbackName = fallbackScriptName(name))

    /** 从 HTTPS 地址下载并导入脚本；[expectedSha256] 非空时必须匹配内容哈希。 */
    suspend fun importFromUrl(
        state: MusicState,
        url: String,
        catalogId: String,
        expectedSha256: String,
    ): ScriptInfo? {
        val trimmed = url.trim()
        val expected = expectedSha256.trim().lowercase()
        if (expected.isNotBlank() && !ScriptIntegrity.isValidSha256(expected)) return null
        val text = withContext(Dispatchers.IO) { fetchText(trimmed, expected) } ?: return null
        return withContext(Dispatchers.Main.immediate) {
            persist(
                state,
                text,
                catalogId = catalogId,
                sourceUrl = trimmed,
                fallbackName = fallbackScriptName(trimmed),
            )
        }
    }

    fun setEnabled(
        state: MusicState,
        id: String,
        enabled: Boolean,
    ) {
        synchronized(lock) {
            write(read().map { if (it.id == id) it.copy(enabled = enabled) else it })
            onScriptsChanged()
            refresh(state)
        }
    }

    fun remove(
        state: MusicState,
        id: String,
    ) {
        synchronized(lock) {
            write(read().filter { it.id != id })
            onScriptsChanged()
            refresh(state)
        }
    }

    /** 导入内置示例音源并启用；内置 fixture 可信，用户导入的脚本仍默认禁用。 */
    fun loadSample(state: MusicState) {
        val info = importScript(state, "sample-source.js", Fixtures.SAMPLE_SCRIPT) ?: return
        setEnabled(state, info.id, true)
    }

    private fun persist(
        state: MusicState,
        content: String,
        catalogId: String,
        sourceUrl: String,
        fallbackName: String? = null,
    ): ScriptInfo? =
        synchronized(lock) {
            val info = ScriptEngine.info(content, fallbackName) ?: return null
            val records = read()
            val existing =
                records.firstOrNull { record ->
                    (catalogId.isNotBlank() && record.catalogId == catalogId) ||
                        (sourceUrl.isNotBlank() && record.sourceUrl == sourceUrl) ||
                        record.name == info.name
                }
            val record =
                existing?.copy(
                    name = info.name,
                    version = info.version,
                    description = info.description,
                    content = content,
                    catalogId = catalogId,
                    sourceUrl = sourceUrl,
                ) ?: AppConfig.ScriptRecord(
                    id = uniqueId(records),
                    name = info.name,
                    version = info.version,
                    description = info.description,
                    enabled = false,
                    content = content,
                    catalogId = catalogId,
                    sourceUrl = sourceUrl,
                )
            write(
                records.filter {
                    it.id != record.id &&
                        it.name != record.name &&
                        (catalogId.isBlank() || it.catalogId != catalogId)
                } + record,
            )
            onScriptsChanged()
            refresh(state)
            ScriptInfo(
                record.id,
                record.name,
                record.version,
                record.description,
                record.enabled,
                record.catalogId,
                record.sourceUrl,
            )
        }

    /** 同一毫秒内连续导入多个脚本时也要保证 id 唯一，否则后写的记录会覆盖前一条。 */
    private fun uniqueId(records: List<AppConfig.ScriptRecord>): String {
        val base = "s_${System.currentTimeMillis()}"
        if (records.none { it.id == base }) return base
        var suffix = 1
        while (records.any { it.id == "$base-$suffix" }) suffix++
        return "$base-$suffix"
    }

    private fun fallbackScriptName(raw: String?): String? {
        val leaf =
            raw
                ?.trim()
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
                ?.substringBefore('?')
                ?.substringBefore('#') ?: return null
        val base = if (leaf.endsWith(".js", ignoreCase = true)) leaf.dropLast(3) else leaf
        return base.takeIf { it.isNotBlank() }
    }

    /**
     * Downloads only HTTPS scripts. Raw GitHub URLs are retried via gh-proxy.org.
     * When [expectedSha256] is non-empty, every candidate must match the pinned
     * content hash before it is accepted.
     */
    private fun fetchText(
        rawUrl: String,
        expectedSha256: String = "",
    ): String? {
        val url = rawUrl.trim()
        val parsed = url.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "https") return null
        val expected = expectedSha256.trim().lowercase()
        if (expected.isNotEmpty() && !ScriptIntegrity.isValidSha256(expected)) return null
        val candidates =
            buildList {
                add(parsed.toString())
                when (parsed.host) {
                    "raw.githubusercontent.com" -> {
                        add("https://gh-proxy.org/" + parsed.toString().removePrefix("https://"))
                    }

                    "gh-proxy.org" -> {
                        val path = parsed.encodedPath
                        if (path.startsWith("/raw.githubusercontent.com/")) {
                            val query = parsed.encodedQuery?.let { "?$it" } ?: ""
                            add("https://" + path.removePrefix("/") + query)
                        }
                    }
                }
            }.distinct()
        for (candidate in candidates) {
            val bytes = fetchOne(candidate) ?: continue
            if (expected.isNotEmpty() && !ScriptIntegrity.matchesSha256(bytes, expected)) continue
            val text = bytes.toString(Charsets.UTF_8)
            if (ScriptEngine.info(text) != null) return text
        }
        return null
    }

    private fun fetchOne(url: String): ByteArray? =
        runCatching {
            val request =
                Request
                    .Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleMusic/1.3.5")
                    .header("Accept", "text/javascript, application/javascript, text/plain, */*")
                    .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val declared = body.contentLength()
                if (declared > MAX_SCRIPT_BYTES) return@use null
                val bytes = response.peekBody(MAX_SCRIPT_BYTES + 1).bytes()
                if (bytes.size.toLong() > MAX_SCRIPT_BYTES) null else bytes
            }
        }.getOrNull()

    companion object {
        const val MAX_SCRIPT_BYTES = 2_000_000L

        private fun defaultHttp(): OkHttpClient =
            OkHttpClient
                .Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .callTimeout(25, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
    }
}
