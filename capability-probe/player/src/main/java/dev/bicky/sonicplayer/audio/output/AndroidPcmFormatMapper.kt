package dev.bicky.sonicplayer.audio.output

import android.media.AudioFormat
import dev.bicky.sonicplayer.audio.pcm.PcmByteOrder
import dev.bicky.sonicplayer.audio.pcm.PcmChannelLayout
import dev.bicky.sonicplayer.audio.pcm.PcmChannelPosition
import dev.bicky.sonicplayer.audio.pcm.PcmFormat
import dev.bicky.sonicplayer.audio.pcm.PcmInterleaving
import dev.bicky.sonicplayer.audio.pcm.PcmSampleAlignment
import dev.bicky.sonicplayer.audio.pcm.PcmSampleEncoding
import java.nio.ByteOrder

/**
 * Small, testable projection of the fields Android exposes for a mixer format.
 * Only output layouts and encodings whose byte representation is explicit here
 * are accepted; everything else is rejected rather than guessed.
 */
data class AndroidPcmFormatDescriptor(
    val sampleRateHz: Int,
    val encoding: Int,
    val channelMask: Int,
    val littleEndian: Boolean
)

object AndroidPcmFormatMapper {
    fun fromAndroidAudioFormat(format: AudioFormat): PcmFormat? =
        toPcmFormat(
            AndroidPcmFormatDescriptor(
                sampleRateHz = format.sampleRate,
                encoding = format.encoding,
                channelMask = format.channelMask,
                littleEndian = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
            )
        )

    fun toPcmFormat(descriptor: AndroidPcmFormatDescriptor): PcmFormat? {
        if (descriptor.sampleRateHz <= 0 || !descriptor.littleEndian) return null

        val layout = when (descriptor.channelMask) {
            AudioFormat.CHANNEL_OUT_MONO -> PcmChannelLayout.MONO
            AudioFormat.CHANNEL_OUT_STEREO -> PcmChannelLayout.STEREO
            AudioFormat.CHANNEL_OUT_QUAD -> PcmChannelLayout.Positioned(
                listOf(
                    PcmChannelPosition.FRONT_LEFT,
                    PcmChannelPosition.FRONT_RIGHT,
                    PcmChannelPosition.BACK_LEFT,
                    PcmChannelPosition.BACK_RIGHT
                )
            )
            AudioFormat.CHANNEL_OUT_5POINT1 -> PcmChannelLayout.Positioned(
                listOf(
                    PcmChannelPosition.FRONT_LEFT,
                    PcmChannelPosition.FRONT_RIGHT,
                    PcmChannelPosition.FRONT_CENTER,
                    PcmChannelPosition.LOW_FREQUENCY,
                    PcmChannelPosition.BACK_LEFT,
                    PcmChannelPosition.BACK_RIGHT
                )
            )
            AudioFormat.CHANNEL_OUT_6POINT1 -> PcmChannelLayout.Positioned(
                listOf(
                    PcmChannelPosition.FRONT_LEFT,
                    PcmChannelPosition.FRONT_RIGHT,
                    PcmChannelPosition.FRONT_CENTER,
                    PcmChannelPosition.LOW_FREQUENCY,
                    PcmChannelPosition.BACK_LEFT,
                    PcmChannelPosition.BACK_RIGHT,
                    PcmChannelPosition.BACK_CENTER
                )
            )
            AudioFormat.CHANNEL_OUT_7POINT1_SURROUND -> PcmChannelLayout.Positioned(
                listOf(
                    PcmChannelPosition.FRONT_LEFT,
                    PcmChannelPosition.FRONT_RIGHT,
                    PcmChannelPosition.FRONT_CENTER,
                    PcmChannelPosition.LOW_FREQUENCY,
                    PcmChannelPosition.BACK_LEFT,
                    PcmChannelPosition.BACK_RIGHT,
                    PcmChannelPosition.SIDE_LEFT,
                    PcmChannelPosition.SIDE_RIGHT
                )
            )
            else -> return null
        }

        val sample = when (descriptor.encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> SampleDescription(
                encoding = PcmSampleEncoding.UNSIGNED_INTEGER,
                validBits = 8,
                containerBits = 8,
                alignment = PcmSampleAlignment.LEAST_SIGNIFICANT
            )

            AudioFormat.ENCODING_PCM_16BIT -> SampleDescription(
                encoding = PcmSampleEncoding.SIGNED_INTEGER,
                validBits = 16,
                containerBits = 16,
                alignment = PcmSampleAlignment.LEAST_SIGNIFICANT
            )

            AudioFormat.ENCODING_PCM_24BIT_PACKED -> SampleDescription(
                encoding = PcmSampleEncoding.SIGNED_INTEGER,
                validBits = 24,
                containerBits = 24,
                alignment = PcmSampleAlignment.LEAST_SIGNIFICANT
            )

            AudioFormat.ENCODING_PCM_32BIT -> SampleDescription(
                encoding = PcmSampleEncoding.SIGNED_INTEGER,
                validBits = 32,
                containerBits = 32,
                alignment = PcmSampleAlignment.LEAST_SIGNIFICANT
            )

            AudioFormat.ENCODING_PCM_FLOAT -> SampleDescription(
                encoding = PcmSampleEncoding.FLOAT,
                validBits = 32,
                containerBits = 32,
                alignment = PcmSampleAlignment.NOT_APPLICABLE
            )

            else -> return null
        }

        return runCatching {
            PcmFormat(
                sampleRateHz = descriptor.sampleRateHz,
                channelLayout = layout,
                encoding = sample.encoding,
                validBitsPerSample = sample.validBits,
                containerBitsPerSample = sample.containerBits,
                sampleAlignment = sample.alignment,
                byteOrder = PcmByteOrder.LITTLE_ENDIAN,
                interleaving = PcmInterleaving.INTERLEAVED
            )
        }.getOrNull()
    }

    private data class SampleDescription(
        val encoding: PcmSampleEncoding,
        val validBits: Int,
        val containerBits: Int,
        val alignment: PcmSampleAlignment
    )
}
