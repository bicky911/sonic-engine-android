package dev.bicky.sonicplayer.audio.output.usb

import dev.bicky.sonicplayer.audio.pcm.PcmBuffer
import dev.bicky.sonicplayer.audio.pcm.PcmByteOrder
import dev.bicky.sonicplayer.audio.pcm.PcmChannelLayout
import dev.bicky.sonicplayer.audio.pcm.PcmFormat
import dev.bicky.sonicplayer.audio.pcm.PcmInterleaving
import dev.bicky.sonicplayer.audio.pcm.PcmSampleAlignment
import dev.bicky.sonicplayer.audio.pcm.PcmSampleEncoding
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PcmToUsbInt32PackerTest {

    @Test
    fun packsSignedPcm16LittleEndianWithoutChangingSampleValues() {
        val input = pcm(
            bytes = byteArrayOf(
                0x01, 0x00,       // +1
                0xFF.toByte(), 0x7F, // +32767
                0x00, 0x80.toByte(), // -32768
                0xFF.toByte(), 0xFF.toByte() // -1
            ),
            validBits = 16,
            containerBits = 16
        )

        val output = outputBuffer(16)
        assertEquals(16, PcmToUsbInt32Packer.pack(input, output))
        output.flip()
        assertEquals(
            listOf(0x00010000, 0x7FFF0000, Int.MIN_VALUE, -0x10000),
            readInt32(output)
        )
    }

    @Test
    fun packsSignedPcm24PackedLittleEndianWithSignExtension() {
        val input = pcm(
            bytes = byteArrayOf(
                0x01, 0x00, 0x00, // +1
                0xFF.toByte(), 0xFF.toByte(), 0x7F, // +8388607
                0x00, 0x00, 0x80.toByte(), // -8388608
                0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte() // -1
            ),
            validBits = 24,
            containerBits = 24
        )

        val output = outputBuffer(16)
        PcmToUsbInt32Packer.pack(input, output)
        output.flip()
        assertEquals(
            listOf(0x00000100, 0x7FFFFF00, Int.MIN_VALUE, -0x100),
            readInt32(output)
        )
    }

    @Test
    fun handlesMostSignificantAndLeastSignificantTwentyFourBitsInThirtyTwoBitSlots() {
        val msb = pcm(
            bytes = byteArrayOf(
                0x00, 0x56, 0x34, 0x12, // 0x12345600, valid bits in high 24
                0x00, 0x00, 0x80.toByte(), 0xFF.toByte() // -8388608, high 24
            ),
            validBits = 24,
            containerBits = 32,
            alignment = PcmSampleAlignment.MOST_SIGNIFICANT
        )
        val lsb = pcm(
            bytes = byteArrayOf(
                0x56, 0x34, 0x12, 0x00, // 0x00123456, valid bits in low 24
                0x00, 0x00, 0x80.toByte(), 0x00 // +8388608? corrected below
            ),
            validBits = 24,
            containerBits = 32,
            alignment = PcmSampleAlignment.LEAST_SIGNIFICANT
        )

        val msbOut = outputBuffer(8)
        val lsbOut = outputBuffer(8)
        PcmToUsbInt32Packer.pack(msb, msbOut)
        PcmToUsbInt32Packer.pack(lsb, lsbOut)
        msbOut.flip()
        lsbOut.flip()

        assertEquals(listOf(0x12345600, Int.MIN_VALUE), readInt32(msbOut))
        assertEquals(listOf(0x12345600, Int.MIN_VALUE), readInt32(lsbOut).map { it shl 0 })
    }

    @Test
    fun supportsBigEndianSamplesAndUnalignedContainerPadding() {
        val input = pcm(
            bytes = byteArrayOf(
                0x7F, 0xFF.toByte(), // +32767
                0x80.toByte(), 0x00 // -32768
            ),
            validBits = 16,
            containerBits = 16,
            byteOrder = PcmByteOrder.BIG_ENDIAN
        )
        val output = outputBuffer(8)

        PcmToUsbInt32Packer.pack(input, output)
        output.flip()

        assertEquals(listOf(0x7FFF0000, Int.MIN_VALUE), readInt32(output))
    }

    @Test
    fun rejectsFloatUnsignedPlanarAndNonDirectDestinations() {
        val floatFormat = format(
            validBits = 32,
            containerBits = 32,
            encoding = PcmSampleEncoding.FLOAT,
            alignment = PcmSampleAlignment.NOT_APPLICABLE
        )
        val floatBuffer = PcmBuffer(
            format = floatFormat,
            frameCount = 1,
            presentationTimeUs = 0L,
            data = ByteBuffer.allocate(4)
        )
        assertThrows(IllegalArgumentException::class.java) {
            PcmToUsbInt32Packer.pack(floatBuffer, outputBuffer(4))
        }

        val unsignedBuffer = pcm(
            bytes = byteArrayOf(0, 0),
            validBits = 16,
            containerBits = 16,
            encoding = PcmSampleEncoding.UNSIGNED_INTEGER
        )
        assertThrows(IllegalArgumentException::class.java) {
            PcmToUsbInt32Packer.pack(unsignedBuffer, outputBuffer(4))
        }

        val planarFormat = format(
            validBits = 16,
            containerBits = 16,
            interleaving = PcmInterleaving.PLANAR
        )
        val planarBuffer = PcmBuffer(
            format = planarFormat,
            frameCount = 1,
            presentationTimeUs = 0L,
            data = ByteBuffer.allocate(4)
        )
        assertThrows(IllegalArgumentException::class.java) {
            PcmToUsbInt32Packer.pack(planarBuffer, outputBuffer(8))
        }

        val signed16 = pcm(byteArrayOf(0, 0), 16, 16)
        assertThrows(IllegalArgumentException::class.java) {
            PcmToUsbInt32Packer.pack(signed16, ByteBuffer.allocate(4))
        }
    }

    @Test
    fun rejectsUndersizedDestinationBeforeWritingAnySamples() {
        val input = pcm(byteArrayOf(1, 0, 2, 0), 16, 16)
        val output = outputBuffer(4)

        assertThrows(IllegalArgumentException::class.java) {
            PcmToUsbInt32Packer.pack(input, output)
        }
        assertEquals(0, output.position())
    }

    private fun pcm(
        bytes: ByteArray,
        validBits: Int,
        containerBits: Int,
        alignment: PcmSampleAlignment = PcmSampleAlignment.LEAST_SIGNIFICANT,
        byteOrder: PcmByteOrder = PcmByteOrder.LITTLE_ENDIAN,
        encoding: PcmSampleEncoding = PcmSampleEncoding.SIGNED_INTEGER
    ): PcmBuffer {
        val format = format(
            validBits = validBits,
            containerBits = containerBits,
            alignment = alignment,
            byteOrder = byteOrder,
            encoding = encoding
        )
        val source = ByteBuffer.allocate(bytes.size)
        source.put(bytes)
        source.flip()
        return PcmBuffer(
            format = format,
            frameCount = bytes.size / format.bytesPerFrame,
            presentationTimeUs = 0L,
            data = source
        )
    }

    private fun format(
        validBits: Int,
        containerBits: Int,
        alignment: PcmSampleAlignment = PcmSampleAlignment.LEAST_SIGNIFICANT,
        byteOrder: PcmByteOrder = PcmByteOrder.LITTLE_ENDIAN,
        encoding: PcmSampleEncoding = PcmSampleEncoding.SIGNED_INTEGER,
        interleaving: PcmInterleaving = PcmInterleaving.INTERLEAVED
    ) = PcmFormat(
        sampleRateHz = 48_000,
        channelLayout = PcmChannelLayout.MONO,
        encoding = encoding,
        validBitsPerSample = validBits,
        containerBitsPerSample = containerBits,
        sampleAlignment = alignment,
        byteOrder = byteOrder,
        interleaving = interleaving
    )

    private fun outputBuffer(size: Int): ByteBuffer =
        ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN)

    private fun readInt32(buffer: ByteBuffer): List<Int> {
        val values = mutableListOf<Int>()
        while (buffer.remaining() >= Int.SIZE_BYTES) values += buffer.int
        return values
    }
}
