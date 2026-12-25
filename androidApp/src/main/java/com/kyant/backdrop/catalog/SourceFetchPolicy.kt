package com.kyant.backdrop.catalog

/**
 * 用户音源脚本取流的网络安全策略（纯 Kotlin，便于 JVM 单测）：
 * - 只允许 https；
 * - 阻断 localhost / .local / .internal / .home.arpa 等本地域名；
 * - 阻断回环、私网、链路本地、保留、组播、IPv4 映射/NAT64 等地址。
 *
 * 原策略在 `node_source_server.js` 的 `resolveAllowedTarget` / `isPrivateIPv4` /
 * `isPrivateIPv6`；QuickJS 宿主在 Kotlin 侧重建一份更严格的 IPv6 字节级判断，
 * 避免 `0:0:0:0:0:ffff:127.0.0.1` 这类完整写法的映射地址绕过字符串前缀检查。
 */
internal object SourceFetchPolicy {
    private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
    private val HEADER_NAME_REGEX = Regex("^[!#$%&'*+.^_`|~0-9A-Za-z-]+$")
    private val METHOD_REGEX = Regex("^[A-Z][A-Z0-9_-]{0,15}$")

    fun normalizeHostname(raw: String): String {
        var host = raw.trim().lowercase()
        if (host.startsWith("[") && host.endsWith("]") && host.length > 2) {
            host = host.substring(1, host.length - 1)
        }
        while (host.endsWith(".")) host = host.dropLast(1)
        return host
    }

    fun isBlockedHostname(raw: String): Boolean {
        val host = normalizeHostname(raw)
        return host.isEmpty() ||
            host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host.endsWith(".home.arpa")
    }

    fun isValidMethod(method: String): Boolean = METHOD_REGEX.matches(method)

    fun isValidHeaderName(name: String): Boolean = name.length in 1..128 && HEADER_NAME_REGEX.matches(name)

    fun isIpLiteral(raw: String): Boolean {
        val host = normalizeHostname(raw)
        return parseIpv4(host) != null || host.contains(':')
    }

    /** 解析失败或非 IP 一律视为不可用（安全默认值）。 */
    fun isBlockedAddress(raw: String): Boolean {
        val host = normalizeHostname(raw)
        val ipv4 = parseIpv4(host)
        if (ipv4 != null) return isPrivateIPv4(ipv4)
        if (host.contains(':')) return isPrivateIPv6(host)
        return true
    }

    private fun parseIpv4(raw: String): IntArray? {
        val match = IPV4_REGEX.matchEntire(raw) ?: return null
        val parts = IntArray(4)
        for (i in 0 until 4) {
            val value = match.groupValues[i + 1].toIntOrNull() ?: return null
            if (value !in 0..255) return null
            parts[i] = value
        }
        return parts
    }

    private fun isPrivateIPv4(parts: IntArray): Boolean {
        val a = parts[0]
        val b = parts[1]
        val c = parts[2]
        return a == 0 ||
            a == 10 ||
            a == 127 ||
            (a == 100 && b in 64..127) ||
            (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 0 && c == 0) ||
            (a == 192 && b == 168) ||
            (a == 198 && (b == 18 || b == 19)) ||
            a >= 224
    }

    private fun u(byte: Byte): Int = byte.toInt() and 0xff

    private fun isPrivateIPv6(raw: String): Boolean {
        val bytes = parseIpv6(raw) ?: return true
        // ::（未指定）与 ::1（回环）
        if (bytes.all { it == 0.toByte() }) return true
        if (bytes.copyOfRange(0, 15).all { it == 0.toByte() } && bytes[15] == 1.toByte()) return true

        // IPv4 映射地址 ::ffff:a.b.c.d（含完整展开写法）按内嵌 IPv4 判断。
        if (bytes.copyOfRange(0, 10).all { it == 0.toByte() } &&
            u(bytes[10]) == 0xff &&
            u(bytes[11]) == 0xff
        ) {
            return isPrivateIPv4(
                intArrayOf(u(bytes[12]), u(bytes[13]), u(bytes[14]), u(bytes[15])),
            )
        }

        // 已废弃的 IPv4 兼容地址 ::a.b.c.d，与 Node 侧一样整体阻断。
        if (bytes.copyOfRange(0, 12).all { it == 0.toByte() }) return true

        // NAT64：64:ff9b::/96 按内嵌 IPv4 判断，64:ff9b:1::/48 本地用途整体阻断。
        if (u(bytes[0]) == 0x00 && u(bytes[1]) == 0x64 && u(bytes[2]) == 0xff && u(bytes[3]) == 0x9b) {
            if (u(bytes[4]) == 0x00 && u(bytes[5]) == 0x01) return true
            if (bytes.copyOfRange(4, 12).all { it == 0.toByte() }) {
                return isPrivateIPv4(
                    intArrayOf(u(bytes[12]), u(bytes[13]), u(bytes[14]), u(bytes[15])),
                )
            }
            return true
        }

        val b0 = u(bytes[0])
        val b1 = u(bytes[1])
        // fc00::/7 唯一本地地址
        if ((b0 and 0xfe) == 0xfc) return true
        // fe80::/10 链路本地
        if (b0 == 0xfe && (b1 and 0xc0) == 0x80) return true
        // fec0::/10 站点本地（已废弃）
        if (b0 == 0xfe && (b1 and 0xc0) == 0xc0) return true
        // ff00::/8 组播
        if (b0 == 0xff) return true
        // 2001:db8::/32 文档地址
        if (b0 == 0x20 && b1 == 0x01 && u(bytes[2]) == 0x0d && u(bytes[3]) == 0xb8) return true
        return false
    }

    /** 解析失败返回 null；支持 `::` 缩写、IPv6 zone id 与末尾内嵌 IPv4。 */
    private fun parseIpv6(raw: String): ByteArray? {
        var text = raw.lowercase()
        val zone = text.indexOf('%')
        if (zone >= 0) text = text.substring(0, zone)
        if (text.isEmpty()) return null

        val lastColon = text.lastIndexOf(':')
        if (lastColon >= 0) {
            val tail = text.substring(lastColon + 1)
            if (tail.contains('.')) {
                val v4 = parseIpv4(tail) ?: return null
                val prefix = text.substring(0, lastColon + 1)
                text = prefix + Integer.toHexString((v4[0] shl 8) or v4[1]) + ":" + Integer.toHexString((v4[2] shl 8) or v4[3])
            }
        }

        val doubleColon = text.indexOf("::")
        val groups = ArrayList<Int>(8)
        if (doubleColon >= 0) {
            if (text.indexOf("::", doubleColon + 2) >= 0) return null
            val leftText = text.substring(0, doubleColon)
            val rightText = text.substring(doubleColon + 2)
            val left = if (leftText.isEmpty()) emptyList() else leftText.split(':')
            val right = if (rightText.isEmpty()) emptyList() else rightText.split(':')
            if (left.any { it.isEmpty() } || right.any { it.isEmpty() }) return null
            if (left.size + right.size > 7) return null
            left.forEach { groups.add(parseHextet(it) ?: return null) }
            repeat(8 - left.size - right.size) { groups.add(0) }
            right.forEach { groups.add(parseHextet(it) ?: return null) }
        } else {
            val parts = text.split(':')
            if (parts.size != 8 || parts.any { it.isEmpty() }) return null
            parts.forEach { groups.add(parseHextet(it) ?: return null) }
        }
        if (groups.size != 8) return null
        val bytes = ByteArray(16)
        for (i in 0 until 8) {
            bytes[i * 2] = ((groups[i] shr 8) and 0xff).toByte()
            bytes[i * 2 + 1] = (groups[i] and 0xff).toByte()
        }
        return bytes
    }

    private fun parseHextet(text: String): Int? {
        if (text.isEmpty() || text.length > 4) return null
        if (text.any { it !in "0123456789abcdef" }) return null
        return text.toIntOrNull(16)
    }
}
