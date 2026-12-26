package com.kyant.backdrop.catalog

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ArtworkTagWriterTest {
    private val cover = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66)

    private fun tempFile(extension: String): File = File.createTempFile("artwork-tag-", ".$extension").apply { deleteOnExit() }

    private fun syncSafe(value: Int): ByteArray =
        byteArrayOf(
            ((value ushr 21) and 0x7F).toByte(),
            ((value ushr 14) and 0x7F).toByte(),
            ((value ushr 7) and 0x7F).toByte(),
            (value and 0x7F).toByte(),
        )

    private fun readSyncSafe(
        bytes: ByteArray,
        offset: Int,
    ): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun id3Frame(
        id: String,
        body: ByteArray,
    ): ByteArray {
        val size = body.size
        return id.toByteArray(Charsets.ISO_8859_1) +
            byteArrayOf(
                ((size ushr 24) and 0xFF).toByte(),
                ((size ushr 16) and 0xFF).toByte(),
                ((size ushr 8) and 0xFF).toByte(),
                (
                    size and
                        0xFF
                ).toByte(),
                0,
                0,
            ) +
            body
    }

    private fun id3Tag(
        payload: ByteArray,
        major: Int = 3,
    ): ByteArray = "ID3".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(major.toByte(), 0, 0) + syncSafe(payload.size) + payload

    private fun containsSubsequence(
        haystack: ByteArray,
        needle: ByteArray,
    ): Boolean {
        if (needle.isEmpty() || needle.size > haystack.size) return false
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
            return true
        }
        return false
    }

    @Test
    fun embedMp3WithoutExistingTagPrependsId3v23AndKeepsAudioBytes() {
        val audio = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x64.toByte(), 1, 2, 3, 4, 5)
        val file = tempFile("mp3").apply { writeBytes(audio) }

        assertTrue(ArtworkTagWriter.embed(file, "mp3", cover))

        val result = file.readBytes()
        assertEquals("ID3", String(result, 0, 3, Charsets.ISO_8859_1))
        assertEquals(3, result[3].toInt())
        val tagSize = readSyncSafe(result, 6)
        val tag = result.copyOfRange(10, 10 + tagSize)
        assertTrue(containsSubsequence(tag, "APIC".toByteArray(Charsets.ISO_8859_1)))
        assertTrue(containsSubsequence(tag, "image/jpeg".toByteArray(Charsets.ISO_8859_1)))
        assertTrue(containsSubsequence(tag, cover))
        assertArrayEquals(audio, result.copyOfRange(10 + tagSize, result.size))
    }

    @Test
    fun embedMp3ReplacesExistingApicAndPreservesOtherFramesAndAudio() {
        val titleBody = byteArrayOf(0) + "Old Title".toByteArray(Charsets.ISO_8859_1)
        val oldApicBody =
            byteArrayOf(0) + "image/png".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0, 3, 0) +
                byteArrayOf(0x77, 0x66, 0x55)
        val payload = id3Frame("TIT2", titleBody) + id3Frame("APIC", oldApicBody)
        val audio = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x11, 0x22, 0x33)
        val file = tempFile("mp3").apply { writeBytes(id3Tag(payload) + audio) }

        assertTrue(ArtworkTagWriter.embed(file, "mp3", cover))

        val result = file.readBytes()
        val tagSize = readSyncSafe(result, 6)
        val tag = result.copyOfRange(10, 10 + tagSize)
        assertTrue(containsSubsequence(tag, "Old Title".toByteArray(Charsets.ISO_8859_1)))
        assertTrue(containsSubsequence(tag, cover))
        assertFalse(containsSubsequence(tag, byteArrayOf(0x77, 0x66, 0x55)))
        assertArrayEquals(audio, result.copyOfRange(10 + tagSize, result.size))
    }

    @Test
    fun embedMp3SupportsId3v24AndUsesSyncSafeFrameSize() {
        val oldTitle = byteArrayOf(0) + "V24".toByteArray(Charsets.ISO_8859_1)
        val frameSize = oldTitle.size
        val v24TitleFrame =
            "TIT2".toByteArray(Charsets.ISO_8859_1) +
                syncSafe(frameSize) + byteArrayOf(0, 0) + oldTitle
        val audio = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x05)
        val file = tempFile("mp3").apply { writeBytes(id3Tag(v24TitleFrame, major = 4) + audio) }

        assertTrue(ArtworkTagWriter.embed(file, "mp3", cover))

        val result = file.readBytes()
        assertEquals(4, result[3].toInt())
        val tagSize = readSyncSafe(result, 6)
        val tag = result.copyOfRange(10, 10 + tagSize)
        assertTrue(containsSubsequence(tag, "V24".toByteArray(Charsets.ISO_8859_1)))
        assertTrue(containsSubsequence(tag, cover))
        assertArrayEquals(audio, result.copyOfRange(10 + tagSize, result.size))
    }

    @Test
    fun embedFlacReplacesOldPictureAndKeepsMetadataAndAudioFrames() {
        val streamInfo = byteArrayOf(1, 2, 3, 4)
        val oldPicture = byteArrayOf(9, 9, 9)
        val audio = byteArrayOf(0x7F, 0x66, 0x11, 0x22, 0x33)
        val bytes =
            "fLaC".toByteArray(Charsets.ISO_8859_1) +
                byteArrayOf(0, 0, 0, streamInfo.size.toByte()) + streamInfo +
                byteArrayOf(0x86.toByte(), 0, 0, oldPicture.size.toByte()) + oldPicture +
                audio
        val file = tempFile("flac").apply { writeBytes(bytes) }

        assertTrue(ArtworkTagWriter.embed(file, "flac", cover))

        val result = file.readBytes()
        assertEquals("fLaC", String(result, 0, 4, Charsets.ISO_8859_1))
        var pos = 4
        val blocks = mutableListOf<Triple<Int, Boolean, ByteArray>>()
        while (true) {
            val first = result[pos].toInt() and 0xFF
            val last = (first and 0x80) != 0
            val type = first and 0x7F
            val length =
                ((result[pos + 1].toInt() and 0xFF) shl 16) or
                    ((result[pos + 2].toInt() and 0xFF) shl 8) or
                    (result[pos + 3].toInt() and 0xFF)
            pos += 4
            blocks += Triple(type, last, result.copyOfRange(pos, pos + length))
            pos += length
            if (last) break
        }
        assertEquals(2, blocks.size)
        assertEquals(0, blocks[0].first)
        assertFalse(blocks[0].second)
        assertArrayEquals(streamInfo, blocks[0].third)
        assertEquals(6, blocks[1].first)
        assertTrue(blocks[1].second)
        assertTrue(containsSubsequence(blocks[1].third, cover))
        assertFalse(containsSubsequence(blocks[1].third, oldPicture))
        assertArrayEquals(audio, result.copyOfRange(pos, result.size))
    }

    @Test
    fun unsupportedExtensionOrEmptyCoverLeavesFileUntouched() {
        val original = byteArrayOf(1, 2, 3, 4)
        val file = tempFile("m4a").apply { writeBytes(original) }

        assertFalse(ArtworkTagWriter.embed(file, "m4a", cover))
        assertFalse(ArtworkTagWriter.embed(file, "mp3", ByteArray(0)))
        assertArrayEquals(original, file.readBytes())
    }
}
