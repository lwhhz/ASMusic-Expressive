package com.kyant.backdrop.catalog.lyrics

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

/**
 * QQ QRC 密文的协议实现：私有变体 DES-ECB 三轮（密钥切片顺序 D/E/D）+ zlib。
 *
 * 协议里的 DES 与标准 DES 有三处差异：32 位字按“首位在最低位”存储、扩展与 P 置换使用固定
 * 位映射、S1/S4 两处查表值不同。这里用位编号辅助函数直接表达这套置换，不依赖外部加密库。
 * 完整样本向量见 `QrcLyricsTest`（首块 8 字节明文 `789c4d9a5baf56d7`）。
 */
object QrcCipher {
    private val KEY = "!@#)(*$%123ZXC!@!@#)(NHL".toByteArray(Charsets.US_ASCII)

    /** 8 个 S 盒，每个 64 项，按 sixBits 的行列索引展开。 */
    private val SBOX =
        intArrayOf(
            14,
            4,
            13,
            1,
            2,
            15,
            11,
            8,
            3,
            10,
            6,
            12,
            5,
            9,
            0,
            7,
            0,
            15,
            7,
            4,
            14,
            2,
            13,
            1,
            10,
            6,
            12,
            11,
            9,
            5,
            3,
            8,
            4,
            1,
            14,
            8,
            13,
            6,
            2,
            11,
            15,
            12,
            9,
            7,
            3,
            10,
            5,
            0,
            15,
            12,
            8,
            2,
            4,
            9,
            1,
            7,
            5,
            11,
            3,
            14,
            10,
            0,
            6,
            13,
            15,
            1,
            8,
            14,
            6,
            11,
            3,
            4,
            9,
            7,
            2,
            13,
            12,
            0,
            5,
            10,
            3,
            13,
            4,
            7,
            15,
            2,
            8,
            15,
            12,
            0,
            1,
            10,
            6,
            9,
            11,
            5,
            0,
            14,
            7,
            11,
            10,
            4,
            13,
            1,
            5,
            8,
            12,
            6,
            9,
            3,
            2,
            15,
            13,
            8,
            10,
            1,
            3,
            15,
            4,
            2,
            11,
            6,
            7,
            12,
            0,
            5,
            14,
            9,
            10,
            0,
            9,
            14,
            6,
            3,
            15,
            5,
            1,
            13,
            12,
            7,
            11,
            4,
            2,
            8,
            13,
            7,
            0,
            9,
            3,
            4,
            6,
            10,
            2,
            8,
            5,
            14,
            12,
            11,
            15,
            1,
            13,
            6,
            4,
            9,
            8,
            15,
            3,
            0,
            11,
            1,
            2,
            12,
            5,
            10,
            14,
            7,
            1,
            10,
            13,
            0,
            6,
            9,
            8,
            7,
            4,
            15,
            14,
            3,
            11,
            5,
            2,
            12,
            7,
            13,
            14,
            3,
            0,
            6,
            9,
            10,
            1,
            2,
            8,
            5,
            11,
            12,
            4,
            15,
            13,
            8,
            11,
            5,
            6,
            15,
            0,
            3,
            4,
            7,
            2,
            12,
            1,
            10,
            14,
            9,
            10,
            6,
            9,
            0,
            12,
            11,
            7,
            13,
            15,
            1,
            3,
            14,
            5,
            2,
            8,
            4,
            3,
            15,
            0,
            6,
            10,
            10,
            13,
            8,
            9,
            4,
            5,
            11,
            12,
            7,
            2,
            14,
            2,
            12,
            4,
            1,
            7,
            10,
            11,
            6,
            8,
            5,
            3,
            15,
            13,
            0,
            14,
            9,
            14,
            11,
            2,
            12,
            4,
            7,
            13,
            1,
            5,
            0,
            15,
            10,
            3,
            9,
            8,
            6,
            4,
            2,
            1,
            11,
            10,
            13,
            7,
            8,
            15,
            9,
            12,
            5,
            6,
            3,
            0,
            14,
            11,
            8,
            12,
            7,
            1,
            14,
            2,
            13,
            6,
            15,
            0,
            9,
            10,
            4,
            5,
            3,
            12,
            1,
            10,
            15,
            9,
            2,
            6,
            8,
            0,
            13,
            3,
            4,
            14,
            7,
            5,
            11,
            10,
            15,
            4,
            2,
            7,
            12,
            9,
            5,
            6,
            1,
            13,
            14,
            0,
            11,
            3,
            8,
            9,
            14,
            15,
            5,
            2,
            8,
            12,
            3,
            7,
            0,
            4,
            10,
            1,
            13,
            11,
            6,
            4,
            3,
            2,
            12,
            9,
            5,
            15,
            10,
            11,
            14,
            1,
            7,
            6,
            0,
            8,
            13,
            4,
            11,
            2,
            14,
            15,
            0,
            8,
            13,
            3,
            12,
            9,
            7,
            5,
            10,
            6,
            1,
            13,
            0,
            11,
            7,
            4,
            9,
            1,
            10,
            14,
            3,
            5,
            12,
            2,
            15,
            8,
            6,
            1,
            4,
            11,
            13,
            12,
            3,
            7,
            14,
            10,
            15,
            6,
            8,
            0,
            5,
            9,
            2,
            6,
            11,
            13,
            8,
            1,
            4,
            10,
            7,
            9,
            5,
            0,
            15,
            14,
            2,
            3,
            12,
            13,
            2,
            8,
            4,
            6,
            15,
            11,
            1,
            10,
            9,
            3,
            14,
            5,
            0,
            12,
            7,
            1,
            15,
            13,
            8,
            10,
            3,
            7,
            4,
            12,
            5,
            6,
            11,
            0,
            14,
            9,
            2,
            7,
            11,
            4,
            1,
            9,
            12,
            14,
            2,
            0,
            6,
            10,
            13,
            15,
            3,
            5,
            8,
            2,
            1,
            14,
            7,
            4,
            10,
            8,
            13,
            15,
            12,
            9,
            0,
            3,
            5,
            6,
            11,
        )

    private val IP_LEFT =
        intArrayOf(
            57,
            49,
            41,
            33,
            25,
            17,
            9,
            1,
            59,
            51,
            43,
            35,
            27,
            19,
            11,
            3,
            61,
            53,
            45,
            37,
            29,
            21,
            13,
            5,
            63,
            55,
            47,
            39,
            31,
            23,
            15,
            7,
        )

    private val IP_RIGHT =
        intArrayOf(
            56,
            48,
            40,
            32,
            24,
            16,
            8,
            0,
            58,
            50,
            42,
            34,
            26,
            18,
            10,
            2,
            60,
            52,
            44,
            36,
            28,
            20,
            12,
            4,
            62,
            54,
            46,
            38,
            30,
            22,
            14,
            6,
        )

    private val PC =
        intArrayOf(56, 48, 40, 32, 24, 16, 8, 0, 57, 49, 41, 33, 25, 17, 9, 1, 58, 50, 42, 34, 26, 18, 10, 2, 59, 51, 43, 35)

    private val PD =
        intArrayOf(62, 54, 46, 38, 30, 22, 14, 6, 61, 53, 45, 37, 29, 21, 13, 5, 60, 52, 44, 36, 28, 20, 12, 4, 27, 19, 11, 3)

    private val KC =
        intArrayOf(
            13,
            16,
            10,
            23,
            0,
            4,
            2,
            27,
            14,
            5,
            20,
            9,
            22,
            18,
            11,
            3,
            25,
            7,
            15,
            6,
            26,
            19,
            12,
            1,
            40,
            51,
            30,
            36,
            46,
            54,
            29,
            39,
            50,
            44,
            32,
            47,
            43,
            48,
            38,
            55,
            33,
            52,
            45,
            41,
            49,
            35,
            28,
            31,
        )

    private val SHIFTS = intArrayOf(1, 1, 2, 2, 2, 2, 2, 2, 1, 2, 2, 2, 2, 2, 2, 1)

    /** 字级 P 置换源位（目标位依次 0..31）。 */
    private val P_SOURCE =
        intArrayOf(15, 6, 19, 20, 28, 11, 27, 16, 0, 14, 22, 25, 4, 17, 30, 9, 1, 7, 23, 13, 31, 26, 2, 8, 18, 12, 29, 5, 21, 10, 3, 24)

    /** 字节序列中第 [bitIndex] 位（每 4 字节小端分组，组内高位在前的编号）。 */
    private fun bitnum(
        bytes: ByteArray,
        bitIndex: Int,
    ): Int {
        val byteIndex = (bitIndex / 32) * 4 + 3 - (bitIndex % 32) / 8
        if (byteIndex >= bytes.size) return 0
        return (bytes[byteIndex].toInt() ushr (7 - bitIndex % 8)) and 1
    }

    /** 取 32 位字里“从最低位起第 b 位”的位（与外围初始置换的编号一致）。 */
    private fun bitnumIntr(
        value: Int,
        b: Int,
    ): Int = (value ushr (31 - b)) and 1

    /** 取 value 的第 b 位放到结果的第 (31-c) 位。 */
    private fun bitnumIntl(
        value: Int,
        b: Int,
        c: Int,
    ): Int = (((value shl b) and Int.MIN_VALUE) ushr c)

    private fun sboxBit(value: Int): Int = (value and 32) or ((value and 31) ushr 1) or ((value and 1) shl 4)

    private fun initialPermutation(input: ByteArray): Pair<Int, Int> {
        var s0 = 0
        var s1 = 0
        for (i in 0 until 32) {
            s0 = s0 or (bitnum(input, IP_LEFT[i]) shl (31 - i))
            s1 = s1 or (bitnum(input, IP_RIGHT[i]) shl (31 - i))
        }
        return s0 to s1
    }

    private fun inversePermutation(
        s0: Int,
        s1: Int,
    ): ByteArray {
        val out = ByteArray(8)
        for (j in 0 until 8) {
            val k = (j + 4) % 8
            val value =
                (bitnumIntr(s1, k) shl 7) or
                    (bitnumIntr(s0, k) shl 6) or
                    (bitnumIntr(s1, k + 8) shl 5) or
                    (bitnumIntr(s0, k + 8) shl 4) or
                    (bitnumIntr(s1, k + 16) shl 3) or
                    (bitnumIntr(s0, k + 16) shl 2) or
                    (bitnumIntr(s1, k + 24) shl 1) or
                    bitnumIntr(s0, k + 24)
            out[j] = value.toByte()
        }
        return out
    }

    private fun desF(
        state: Int,
        key: ByteArray,
    ): Int {
        val t1 =
            (
                bitnumIntl(state, 31, 0) or
                    ((state and 0xF0000000.toInt()) ushr 1) or
                    bitnumIntl(state, 4, 5) or
                    bitnumIntl(state, 3, 6) or
                    ((state and 0x0F000000) ushr 3) or
                    bitnumIntl(state, 8, 11) or
                    bitnumIntl(state, 7, 12) or
                    ((state and 0x00F00000) ushr 5) or
                    bitnumIntl(state, 12, 17) or
                    bitnumIntl(state, 11, 18) or
                    ((state and 0x000F0000) ushr 7) or
                    bitnumIntl(state, 16, 23)
            )
        val t2 =
            (
                bitnumIntl(state, 15, 0) or
                    ((state and 0x0000F000) shl 15) or
                    bitnumIntl(state, 20, 5) or
                    bitnumIntl(state, 19, 6) or
                    ((state and 0x00000F00) shl 13) or
                    bitnumIntl(state, 24, 11) or
                    bitnumIntl(state, 23, 12) or
                    ((state and 0x000000F0) shl 11) or
                    bitnumIntl(state, 28, 17) or
                    bitnumIntl(state, 27, 18) or
                    ((state and 0x0000000F) shl 9) or
                    bitnumIntl(state, 0, 23)
            )
        val l =
            intArrayOf(
                ((t1 ushr 24) and 0xFF) xor (key[0].toInt() and 0xFF),
                ((t1 ushr 16) and 0xFF) xor (key[1].toInt() and 0xFF),
                ((t1 ushr 8) and 0xFF) xor (key[2].toInt() and 0xFF),
                ((t2 ushr 24) and 0xFF) xor (key[3].toInt() and 0xFF),
                ((t2 ushr 16) and 0xFF) xor (key[4].toInt() and 0xFF),
                ((t2 ushr 8) and 0xFF) xor (key[5].toInt() and 0xFF),
            )
        var substituted = 0
        for (box in 0 until 8) {
            val six =
                when (box) {
                    0 -> l[0] ushr 2
                    1 -> ((l[0] and 3) shl 4) or (l[1] ushr 4)
                    2 -> ((l[1] and 15) shl 2) or (l[2] ushr 6)
                    3 -> l[2] and 63
                    4 -> l[3] ushr 2
                    5 -> ((l[3] and 3) shl 4) or (l[4] ushr 4)
                    6 -> ((l[4] and 15) shl 2) or (l[5] ushr 6)
                    else -> l[5] and 63
                }
            substituted = (substituted shl 4) or SBOX[box * 64 + sboxBit(six)]
        }
        var permuted = 0
        for (target in 0 until 32) {
            permuted = permuted or bitnumIntl(substituted, P_SOURCE[target], target)
        }
        return permuted
    }

    private fun keySchedule(
        slice: ByteArray,
        decrypt: Boolean,
    ): Array<ByteArray> {
        val key = slice.copyOf(8)
        val schedule = Array(16) { ByteArray(6) }
        var c = 0
        var d = 0
        for (i in 0 until 28) {
            c = c or (bitnum(key, PC[i]) shl (31 - i))
            d = d or (bitnum(key, PD[i]) shl (31 - i))
        }
        for (i in 0 until 16) {
            val shift = SHIFTS[i]
            c = ((c shl shift) or (c ushr (28 - shift))) and 0xFFFFFFF0.toInt()
            d = ((d shl shift) or (d ushr (28 - shift))) and 0xFFFFFFF0.toInt()
            val target = if (decrypt) 15 - i else i
            for (j in 0 until 24) {
                val bit = bitnumIntr(c, KC[j]) shl (7 - (j % 8))
                schedule[target][j / 8] = (schedule[target][j / 8].toInt() or bit).toByte()
            }
            for (j in 24 until 48) {
                val bit = bitnumIntr(d, KC[j] - 27) shl (7 - (j % 8))
                schedule[target][j / 8] = (schedule[target][j / 8].toInt() or bit).toByte()
            }
        }
        return schedule
    }

    private fun cryptBlock(
        input: ByteArray,
        schedule: Array<ByteArray>,
    ): ByteArray {
        var (s0, s1) = initialPermutation(input)
        for (round in 0 until 15) {
            val previous = s1
            s1 = desF(s1, schedule[round]) xor s0
            s0 = previous
        }
        s0 = desF(s1, schedule[15]) xor s0
        return inversePermutation(s0, s1)
    }

    /** 解密完整密文（按 8 字节分组，尾部填充由 zlib 流自然忽略）。 */
    fun decrypt(encrypted: ByteArray): ByteArray {
        if (encrypted.isEmpty() || encrypted.size % 8 != 0) return ByteArray(0)
        val schedules =
            arrayOf(
                keySchedule(KEY.copyOfRange(16, 24), decrypt = true),
                keySchedule(KEY.copyOfRange(8, 16), decrypt = false),
                keySchedule(KEY.copyOfRange(0, 8), decrypt = true),
            )
        val out = ByteArray(encrypted.size)
        val block = ByteArray(8)
        var offset = 0
        while (offset < encrypted.size) {
            encrypted.copyInto(block, 0, offset, offset + 8)
            for (schedule in schedules) {
                cryptBlock(block, schedule).copyInto(block)
            }
            block.copyInto(out, offset)
            offset += 8
        }
        return out
    }

    /** hex 密文 → 3DES → zlib inflate → UTF-8 文本；失败返回 null。 */
    fun decodeHexHexPayload(
        raw: String,
        maxBytes: Int = 2_000_000,
    ): String? {
        val clean = raw.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        if (clean.length < 16 || clean.length % 2 != 0) return null
        val bytes = ByteArray(clean.length / 2)
        for (i in bytes.indices) {
            bytes[i] = clean.substring(i * 2, i * 2 + 2).toIntOrNull(16)?.toByte() ?: return null
        }
        if (bytes.size % 8 != 0) return null
        val plain = decrypt(bytes)
        if (plain.isEmpty()) return null
        return inflate(plain, maxBytes)
    }

    fun inflate(
        compressed: ByteArray,
        maxBytes: Int,
    ): String? = inflateBytes(compressed, maxBytes)?.toString(Charsets.UTF_8)

    fun inflateBytes(
        compressed: ByteArray,
        maxBytes: Int = 2_000_000,
    ): ByteArray? {
        val inflater = Inflater()
        inflater.setInput(compressed)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        try {
            var guard = 0
            while (!inflater.finished() && guard < 4096) {
                guard++
                val read = inflater.inflate(buffer)
                if (read == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                    continue
                }
                if (out.size() + read > maxBytes) return null
                out.write(buffer, 0, read)
            }
        } catch (_: Exception) {
            return null
        } finally {
            inflater.end()
        }
        if (out.size() == 0) return null
        return out.toByteArray()
    }
}
