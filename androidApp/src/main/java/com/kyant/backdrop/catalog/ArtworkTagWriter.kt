package com.kyant.backdrop.catalog

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * 把封面写入下载音频文件的元数据标签，让系统内置媒体播放器 / 文件管理器也能读到封面：
 * - MP3：重写 ID3v2.3 / v2.4 标签中的 APIC 帧（保留其它帧；旧 v2.2 标签整体升级为 v2.3 APIC）；
 * - FLAC：移除旧 PICTURE 块并在元数据块末尾追加新的 PICTURE 块，音频帧原样保留。
 *
 * 纯文件重写，不依赖 Android；写入采用同目录临时文件 + 原子替换，失败不破坏原文件。
 */
internal object ArtworkTagWriter {
    private const val MAX_TAG_BYTES = 64 * 1024 * 1024

    fun supports(extension: String): Boolean {
        val ext = extension.lowercase(Locale.ROOT)
        return ext == "mp3" || ext == "flac"
    }

    fun embed(
        file: File,
        extension: String,
        coverJpeg: ByteArray,
    ): Boolean {
        if (!file.isFile || coverJpeg.isEmpty()) return false
        return when (extension.lowercase(Locale.ROOT)) {
            "mp3" -> embedMp3(file, coverJpeg)
            "flac" -> embedFlac(file, coverJpeg)
            else -> false
        }
    }

    private fun embedMp3(
        file: File,
        cover: ByteArray,
    ): Boolean {
        val header = ByteArray(10)
        val existingFrames = ArrayList<ByteArray>()
        var version = 3
        var oldTagTotal = 0
        FileInputStream(file).use { input ->
            val read = readFully(input, header)
            val hasId3 = read == 10 && header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()
            if (hasId3) {
                val major = header[3].toInt() and 0xFF
                val flags = header[5].toInt() and 0xFF
                val size = syncSafeInt(header, 6)
                if (major in 3..4 && size in 0 until MAX_TAG_BYTES) {
                    val tag = readN(input, size) ?: return false
                    val footer = if (major == 4 && (flags and 0x10) != 0) 10 else 0
                    oldTagTotal = 10 + size + footer
                    version = major
                    existingFrames += parseId3Frames(tag, major)
                } else if (major == 2 && size in 0 until MAX_TAG_BYTES) {
                    // v2.2 标签的帧格式不兼容，跳过旧标签并升级为 v2.3 APIC。
                    oldTagTotal = 10 + size
                    version = 3
                } else if (major in 2..4 && size in 0 until MAX_TAG_BYTES) {
                    oldTagTotal = 10 + size
                    version = 3
                } else {
                    return false
                }
            }
        }
        val framePayload =
            buildApicBody(cover).let { body ->
                buildId3Frame("APIC", body, version)
            }
        val tagPayload =
            ByteArrayOutputStream()
                .apply {
                    existingFrames.forEach { write(it) }
                    write(framePayload)
                }.toByteArray()
        if (tagPayload.size >= MAX_TAG_BYTES) return false
        val newTag =
            ByteArrayOutputStream(10 + tagPayload.size)
                .apply {
                    write("ID3".toByteArray(Charsets.ISO_8859_1))
                    write(version)
                    write(0)
                    write(0)
                    write(syncSafeBytes(tagPayload.size))
                    write(tagPayload)
                }.toByteArray()
        val temp = File(file.parentFile, ".${file.name}.artwork.tmp")
        try {
            FileOutputStream(temp).use { output ->
                output.write(newTag)
                FileInputStream(file).use { input ->
                    skipFully(input, oldTagTotal.toLong())
                    input.copyTo(output, 64 * 1024)
                }
                output.fd.sync()
            }
            replaceFile(temp, file)
            return true
        } catch (_: IOException) {
            temp.delete()
            return false
        }
    }

    private fun parseId3Frames(
        tag: ByteArray,
        major: Int,
    ): List<ByteArray> {
        val frames = ArrayList<ByteArray>()
        var pos = 0
        while (pos + 10 <= tag.size) {
            if (tag[pos].toInt() == 0) break
            val id = String(tag, pos, 4, Charsets.ISO_8859_1)
            if (!id.all { it.isLetterOrDigit() }) break
            val size = if (major == 4) syncSafeInt(tag, pos + 4) else bigEndianInt(tag, pos + 4, 4)
            if (size <= 0 || pos + 10 + size > tag.size) break
            if (id != "APIC") frames += tag.copyOfRange(pos, pos + 10 + size)
            pos += 10 + size
        }
        return frames
    }

    private fun buildApicBody(cover: ByteArray): ByteArray =
        ByteArrayOutputStream(cover.size + 32)
            .apply {
                write(0) // ISO-8859-1 description encoding
                write("image/jpeg".toByteArray(Charsets.ISO_8859_1))
                write(0) // MIME terminator
                write(3) // front cover picture type
                write(0) // empty description terminator
                write(cover)
            }.toByteArray()

    private fun buildId3Frame(
        id: String,
        body: ByteArray,
        major: Int,
    ): ByteArray =
        ByteArrayOutputStream(body.size + 10)
            .apply {
                write(id.toByteArray(Charsets.ISO_8859_1))
                if (major == 4) write(syncSafeBytes(body.size)) else write(bigEndianBytes(body.size, 4))
                write(0)
                write(0)
                write(body)
            }.toByteArray()

    private fun embedFlac(
        file: File,
        cover: ByteArray,
    ): Boolean {
        val pictureBlock = buildFlacPictureBlock(cover) ?: return false
        val temp = File(file.parentFile, ".${file.name}.artwork.tmp")
        try {
            FileInputStream(file).use { input ->
                val magic = readN(input, 4) ?: return false
                if (!magic.contentEquals("fLaC".toByteArray(Charsets.ISO_8859_1))) return false
                val blocks = ArrayList<Pair<Int, ByteArray>>()
                var last = false
                while (!last) {
                    val header = readN(input, 4) ?: return false
                    val first = header[0].toInt() and 0xFF
                    last = (first and 0x80) != 0
                    val type = first and 0x7F
                    val length =
                        ((header[1].toInt() and 0xFF) shl 16) or
                            ((header[2].toInt() and 0xFF) shl 8) or
                            (header[3].toInt() and 0xFF)
                    if (length < 0 || length > MAX_TAG_BYTES) return false
                    val data = readN(input, length) ?: return false
                    // 去掉旧封面块，其余元数据块原样保留；新封面追加为最后一个元数据块。
                    if (type != 6) blocks += type to data
                }
                FileOutputStream(temp).use { output ->
                    output.write("fLaC".toByteArray(Charsets.ISO_8859_1))
                    blocks.forEach { (type, data) ->
                        writeFlacBlockHeader(output, type, data.size, isLast = false)
                        output.write(data)
                    }
                    writeFlacBlockHeader(output, 6, pictureBlock.size, isLast = true)
                    output.write(pictureBlock)
                    input.copyTo(output, 64 * 1024)
                    output.fd.sync()
                }
            }
            replaceFile(temp, file)
            return true
        } catch (_: IOException) {
            temp.delete()
            return false
        }
    }

    private fun buildFlacPictureBlock(cover: ByteArray): ByteArray? {
        if (cover.size > 16 * 1024 * 1024) return null
        val mime = "image/jpeg".toByteArray(Charsets.ISO_8859_1)
        val body =
            ByteArrayOutputStream(cover.size + 64)
                .apply {
                    DataOutputStream(this).apply {
                        writeInt(3) // front cover
                        writeInt(mime.size)
                        write(mime)
                        writeInt(0) // description length
                        writeInt(0) // width (unknown)
                        writeInt(0) // height (unknown)
                        writeInt(0) // color depth (unknown)
                        writeInt(0) // indexed colors (unknown)
                        writeInt(cover.size)
                        write(cover)
                        flush()
                    }
                }.toByteArray()
        if (body.size >= (1 shl 24)) return null
        return body
    }

    private fun writeFlacBlockHeader(
        output: FileOutputStream,
        type: Int,
        length: Int,
        isLast: Boolean,
    ) {
        output.write((if (isLast) 0x80 else 0) or (type and 0x7F))
        output.write((length ushr 16) and 0xFF)
        output.write((length ushr 8) and 0xFF)
        output.write(length and 0xFF)
    }

    private fun replaceFile(
        temp: File,
        target: File,
    ) {
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun syncSafeInt(
        bytes: ByteArray,
        offset: Int,
    ): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun syncSafeBytes(value: Int): ByteArray =
        byteArrayOf(
            ((value ushr 21) and 0x7F).toByte(),
            ((value ushr 14) and 0x7F).toByte(),
            ((value ushr 7) and 0x7F).toByte(),
            (value and 0x7F).toByte(),
        )

    private fun bigEndianBytes(
        value: Int,
        length: Int,
    ): ByteArray = ByteArray(length) { index -> ((value ushr ((length - 1 - index) * 8)) and 0xFF).toByte() }

    private fun bigEndianInt(
        bytes: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        var result = 0
        for (i in 0 until length) result = (result shl 8) or (bytes[offset + i].toInt() and 0xFF)
        return result
    }

    private fun readFully(
        input: FileInputStream,
        buffer: ByteArray,
    ): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    private fun readN(
        input: FileInputStream,
        size: Int,
    ): ByteArray? {
        val buffer = ByteArray(size)
        return if (readFully(input, buffer) == size) buffer else null
    }

    private fun skipFully(
        input: FileInputStream,
        count: Long,
    ) {
        var remaining = count
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else {
                if (input.read() < 0) return
                remaining--
            }
        }
    }
}
