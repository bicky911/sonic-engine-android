package dev.bicky.sonicplayer.audio.output.usb

import dev.bicky.sonicplayer.audio.pcm.PcmBuffer
import dev.bicky.sonicplayer.audio.pcm.PcmByteOrder
import dev.bicky.sonicplayer.audio.pcm.PcmInterleaving
import dev.bicky.sonicplayer.audio.pcm.PcmSampleAlignment
import dev.bicky.sonicplayer.audio.pcm.PcmSampleEncoding
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Converts interleaved signed integer PCM into signed 32-bit, left-justified
 * samples for Sonic's native USB transport boundary.
 *
 * This is a representation change only: it does not resample, change gain,
 * dither, clip, or apply DSP. Floating-point and unsigned PCM are deliberately
 * rejected rather than silently converted on the direct-output path.
 *
 * The destination is written in little-endian byte order, as required by the
 * initial Android/ARM64 USB transport target.
 */
object PcmToUsbInt32Packer {
    const val OUTPUT_BYTES_PER_SAMPLE = Int.SIZE_BYTES

    /**
     * Packs all declared frames from [input] and returns the number of bytes written.
     *
     * The destination must be a writable direct buffer. Its current position is
     * preserved as the write start and advanced by the exact number of bytes.
     */
    fun pack(input: PcmBuffer, destination: ByteBuffer): Int {
        val format = input.format
        require(format.encoding == PcmSampleEncoding.SIGNED_INTEGER) {
            "Direct USB integer packing requires signed integer PCM."
        }
        require(format.interleaving == PcmInterleaving.INTERLEAVED) {
            "Planar PCM is not supported by the direct USB packer."
        }
        require(format.containerBitsPerSample in SUPPORTED_CONTAINER_BITS) {
            "Unsupported PCM container width: ${format.containerBitsPerSample} bits."
        }
        require(format.validBitsPerSample in 1..32) {
            "Valid PCM bit depth must be between 1 and 32 bits."
        }
        require(format.sampleAlignment != PcmSampleAlignment.NOT_APPLICABLE) {
            "Integer PCM must declare valid-bit alignment."
        }
        require(destination.isDirect) {
            "The USB transport destination must be a direct ByteBuffer."
        }
        require(!destination.isReadOnly) {
            "The USB transport destination must be writable."
        }

        val sampleCount = Math.multiplyExact(input.frameCount, format.channelCount)
        val requiredBytes = Math.multiplyExact(sampleCount, OUTPUT_BYTES_PER_SAMPLE)
        require(destination.remaining() >= requiredBytes) {
            "Destination needs $requiredBytes bytes but has ${destination.remaining()} remaining."
        }

        val source = input.dataForRead()
        val containerBytes = format.bytesPerSample
        val alignmentShift = format.containerBitsPerSample - format.validBitsPerSample
        destination.order(ByteOrder.LITTLE_ENDIAN)

        repeat(sampleCount) {
            val raw = readUnsignedSample(source, containerBytes, format.byteOrder)
            val aligned = when (format.sampleAlignment) {
                PcmSampleAlignment.LEAST_SIGNIFICANT -> raw
                PcmSampleAlignment.MOST_SIGNIFICANT -> raw ushr alignmentShift
                PcmSampleAlignment.NOT_APPLICABLE -> error("Validated integer alignment.")
            }
            val signed = signExtend(aligned, format.validBitsPerSample)
            val leftJustified = if (format.validBitsPerSample == Int.SIZE_BITS) {
                signed.toInt()
            } else {
                (signed shl (Int.SIZE_BITS - format.validBitsPerSample)).toInt()
            }
            destination.putInt(leftJustified)
        }

        return requiredBytes
    }

    private fun readUnsignedSample(
        source: ByteBuffer,
        byteCount: Int,
        byteOrder: PcmByteOrder
    ): Long {
        var value = 0L
        when (byteOrder) {
            PcmByteOrder.LITTLE_ENDIAN -> {
                repeat(byteCount) { index ->
                    value = value or ((source.get().toLong() and 0xFFL) shl (index * 8))
                }
            }
            PcmByteOrder.BIG_ENDIAN -> {
                repeat(byteCount) {
                    value = (value shl 8) or (source.get().toLong() and 0xFFL)
                }
            }
        }
        return value
    }

    private fun signExtend(value: Long, validBits: Int): Long {
        if (validBits == Int.SIZE_BITS) return value.toInt().toLong()
        val mask = (1L shl validBits) - 1L
        val masked = value and mask
        val signBit = 1L shl (validBits - 1)
        return if ((masked and signBit) != 0L) {
            masked or mask.inv()
        } else {
            masked
        }
    }

    private val SUPPORTED_CONTAINER_BITS = setOf(8, 16, 24, 32)
}
