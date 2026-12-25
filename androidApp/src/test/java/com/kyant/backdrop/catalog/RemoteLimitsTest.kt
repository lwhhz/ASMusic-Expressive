package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.BoundedIo
import com.kyant.backdrop.catalog.appstore.music.RemoteLimits
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

class RemoteLimitsTest {
    @Test
    fun boundedIoAcceptsExactLimitAndRejectsOverflow() {
        val data = ByteArray(1024) { it.toByte() }
        assertArrayEquals(data, BoundedIo.readBounded(ByteArrayInputStream(data), 1024))
        assertNull(BoundedIo.readBounded(ByteArrayInputStream(ByteArray(1025)), 1024))
        assertNull(BoundedIo.readBounded(ByteArrayInputStream(data), 0))
    }

    @Test
    fun absurdImageDimensionsAreRejectedBeforeDecode() {
        assertTrue(RemoteLimits.isAcceptableDimensions(1080, 1920))
        assertFalse(RemoteLimits.isAcceptableDimensions(20000, 20000))
        assertFalse(RemoteLimits.isAcceptableDimensions(9000, 100))
        assertFalse(RemoteLimits.isAcceptableDimensions(5000, 5000))
        assertFalse(RemoteLimits.isAcceptableDimensions(0, 100))
        assertFalse(RemoteLimits.isAcceptableDimensions(-1, 100))
    }

    @Test
    fun sampleSizeDownsamplesToRequestedEdgeWithinBounds() {
        assertEquals(1, RemoteLimits.sampleSizeFor(800, 600, 800))
        assertEquals(2, RemoteLimits.sampleSizeFor(1600, 1200, 800))
        assertEquals(8, RemoteLimits.sampleSizeFor(4000, 3000, 800))
        assertEquals(4, RemoteLimits.sampleSizeFor(8000, 1000, 5000))
        assertEquals(1, RemoteLimits.sampleSizeFor(0, 0, 800))
    }

    @Test
    fun oversizedImagePayloadIsRejectedWithoutDecoding() {
        val tooLarge = ByteArray((RemoteLimits.MAX_IMAGE_BYTES + 1).toInt())
        assertNull(RemoteImageDecoder.decode(tooLarge, 800))
        assertNull(RemoteImageDecoder.decode(ByteArray(0), 800))
    }

    @Test
    fun hugeDimensionPngIsRejectedBeforeBitmapAllocation() {
        val bytes = pngHeaderOnly(20000, 20000)
        assertNull(RemoteImageDecoder.decode(bytes, 800))
    }

    private fun pngHeaderOnly(
        width: Int,
        height: Int,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val data =
            ByteArrayOutputStream()
                .apply {
                    write(intBytes(width))
                    write(intBytes(height))
                    write(byteArrayOf(8, 2, 0, 0, 0))
                }.toByteArray()
        out.write(intBytes(data.size))
        val typeAndData = "IHDR".toByteArray() + data
        out.write(typeAndData)
        val crc = CRC32().apply { update(typeAndData) }.value
        out.write(intBytes(crc.toInt()))
        return out.toByteArray()
    }

    private fun intBytes(value: Int): ByteArray =
        byteArrayOf(
            (value ushr 24).toByte(),
            (value ushr 16).toByte(),
            (value ushr 8).toByte(),
            value.toByte(),
        )
}
