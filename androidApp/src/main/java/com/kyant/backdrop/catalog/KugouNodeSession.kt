package com.kyant.backdrop.catalog

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * 酷狗 Node 上游（127.0.0.1:32125）的 cookie 拼装与 dfid 解析（纯逻辑，便于单测）。
 *
 * 上游 `kg/server.js` 会把 `Authorization` 头按 `k=v;k2=v2` 解析并合并进 `query.cookie`，
 * 因此凭据走请求头而不是 URL query，避免 token 被访问日志打进 logcat。
 */
internal object KugouNodeAuth {
    private const val DFID_KEY = "dfid"

    /**
     * 合并登录 cookie（`token=..;userid=..`）与设备标识 dfid。
     *
     * 用分号且不加空格连接：上游 Authorization 解析按 `;` split 后不再 trim key，
     * 空格会让 ` userid` 变成另一个键。同名键以 dfid 参数为准；格式不完整的片段忽略。
     */
    fun composeCookie(
        loginCookie: String?,
        dfid: String?,
    ): String {
        val parts = LinkedHashMap<String, String>()
        appendCookie(parts, loginCookie)
        if (!dfid.isNullOrBlank()) parts[DFID_KEY] = dfid.trim()
        return parts.entries.joinToString(";") { it.key + "=" + it.value }
    }

    /** 解析 `/register/dev` 的响应：`{"data":{"dfid":"..."},"status":1}`。 */
    fun parseDfid(json: JSONObject?): String? {
        if (json == null) return null
        if (json.optInt("status", 1) != 1) return null
        val dfid =
            json
                .optJSONObject("data")
                ?.optString("dfid")
                ?.trim()
                .orEmpty()
        return dfid.takeIf { it.isNotBlank() && it.length <= 128 }
    }

    private fun appendCookie(
        parts: MutableMap<String, String>,
        raw: String?,
    ) {
        if (raw.isNullOrBlank()) return
        raw
            .trim()
            .removePrefix("Cookie:")
            .split(';')
            .forEach { segment ->
                val idx = segment.indexOf('=')
                if (idx <= 0) return@forEach
                val name = segment.substring(0, idx).trim()
                val value = segment.substring(idx + 1).trim()
                if (name.isNotEmpty() && value.isNotEmpty()) parts[name] = value
            }
    }
}

/**
 * 酷狗设备标识 dfid 的按需注册与缓存：
 * - 已持久化的 dfid 直接复用，不重复请求 `/register/dev`；
 * - 没有时调用注入的注册接口，成功后落盘，之后随 cookie 请求头带给搜索 / 取流 / 详情；
 * - 并发调用只会注册一次；注册失败返回 null，不阻塞免登录搜索，下次调用会重试。
 */
internal class KugouNodeSession(
    private val readDfid: () -> String?,
    private val writeDfid: (String) -> Unit,
    private val register: suspend () -> JSONObject?,
) {
    private val mutex = Mutex()

    @Volatile private var cached: String? = null

    suspend fun ensureDfid(): String? {
        cached?.let { return it }
        readDfid()?.trim()?.takeIf { it.isNotBlank() }?.let {
            cached = it
            return it
        }
        return mutex.withLock {
            cached?.let { return@withLock it }
            val stored = readDfid()?.trim()?.takeIf { it.isNotBlank() }
            if (stored != null) {
                cached = stored
                return@withLock stored
            }
            val fresh = KugouNodeAuth.parseDfid(runCatching { register() }.getOrNull()) ?: return@withLock null
            runCatching { writeDfid(fresh) }
            cached = fresh
            fresh
        }
    }

    /** 传给酷狗上游的 `Authorization` 头值；无 dfid 且未登录时返回 null。 */
    suspend fun cookieParam(loginCookie: String?): String? =
        KugouNodeAuth.composeCookie(loginCookie, ensureDfid()).takeIf { it.isNotBlank() }
}
