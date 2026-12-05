package dev.bicky.sonicplayer.audio.output

import android.media.AudioFormat
import dev.bicky.sonicplayer.audio.pcm.PcmByteOrder
import dev.bicky.sonicplayer.audio.pcm.PcmChannelLayout
import dev.bicky.sonicplayer.audio.pcm.PcmSampleEncoding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AndroidPcmFormatMapperTest {
    @Test
    fun mapsPackedPcm24WithoutPromotingItTo32Bit() {
        val format = AndroidPcmFormatMapper.toPcmFormat(
            AndroidPcmFormatDescriptor(
                sampleRateHz = 96_000,
                encoding = AudioFormat.ENCODING_PCM_24BIT_PACKED,
                channelMask = AudioFormat.CHANNEL_OUT_STEREO,
                littleEndian = true
            )
        )

        requireNotNull(format)
        assertEquals(PcmSampleEncoding.SIGNED_INTEGER, format.encoding)
        assertEquals(24, format.validBitsPerSample)
        assertEquals(24, format.containerBitsPerSample)
        assertEquals(6, format.bytesPerFrame)
        assertEquals(PcmByteOrder.LITTLE_ENDIAN, format.byteOrder)
        assertEquals(PcmChannelLayout.STEREO, format.channelLayout)
    }

    @Test
    fun mapsAndroidFloatAsFullWidthFloatPcm() {
        val format = AndroidPcmFormatMapper.toPcmFormat(
            AndroidPcmFormatDescriptor(
                sampleRateHz = 48_000,
                encoding = AudioFormat.ENCODING_PCM_FLOAT,
                channelMask = AudioFormat.CHANNEL_OUT_MONO,
                littleEndian = true
            )
        )

        requireNotNull(format)
        assertEquals(PcmSampleEncoding.FLOAT, format.encoding)
        assertEquals(32, format.validBitsPerSample)
        assertEquals(32, format.containerBitsPerSample)
    }

    @Test
    fun mapsAndroidPcm8AsUnsignedInteger() {
        val format = AndroidPcmFormatMapper.toPcmFormat(
            AndroidPcmFormatDescriptor(
                sampleRateHz = 44_100,
                encoding = AudioFormat.ENCODING_PCM_8BIT,
                channelMask = AudioFormat.CHANNEL_OUT_MONO,
                littleEndian = true
            )
        )

        requireNotNull(format)
        assertEquals(PcmSampleEncoding.UNSIGNED_INTEGER, format.encoding)
        assertEquals(8, format.validBitsPerSample)
    }

    @Test
    fun rejectsUnsupportedChannelMasksRatherThanGuessing() {
        val format = AndroidPcmFormatMapper.toPcmFormat(
            AndroidPcmFormatDescriptor(
                sampleRateHz = 48_000,
                encoding = AudioFormat.ENCODING_PCM_16BIT,
                channelMask = AudioFormat.CHANNEL_OUT_FRONT_LEFT,
                littleEndian = true
            )
        )

        assertNull(format)
    }

    @Test
    fun rejectsBigEndianAndInvalidRate() {
        assertNull(
            AndroidPcmFormatMapper.toPcmFormat(
                AndroidPcmFormatDescriptor(
                    sampleRateHz = 48_000,
                    encoding = AudioFormat.ENCODING_PCM_16BIT,
                    channelMask = AudioFormat.CHANNEL_OUT_STEREO,
                    littleEndian = false
                )
            )
        )
        assertNull(
            AndroidPcmFormatMapper.toPcmFormat(
                AndroidPcmFormatDescriptor(
                    sampleRateHz = 0,
                    encoding = AudioFormat.ENCODING_PCM_16BIT,
                    channelMask = AudioFormat.CHANNEL_OUT_STEREO,
                    littleEndian = true
                )
            )
        )
    }
    @Test
    fun mapsFivePointOneAndSevenPointOneLayoutsExplicitly() {
        val fiveOne = AndroidPcmFormatMapper.toPcmFormat(
            AndroidPcmFormatDescriptor(
                sampleRateHz = 48_000,
                encoding = AudioFormat.ENCODING_PCM_24BIT_PACKED,
                channelMask = AudioFormat.CHANNEL_OUT_5POINT1,
                littleEndian = true
            )
        )
        val sevenOne = AndroidPcmFormatMapper.toPcmFormat(
            AndroidPcmFormatDescriptor(
                sampleRateHz = 48_000,
                encoding = AudioFormat.ENCODING_PCM_24BIT_PACKED,
                channelMask = AudioFormat.CHANNEL_OUT_7POINT1_SURROUND,
                littleEndian = true
            )
        )

        requireNotNull(fiveOne)
        requireNotNull(sevenOne)
        assertEquals(6, fiveOne.channelCount)
        assertEquals(18, fiveOne.bytesPerFrame)
        assertEquals(8, sevenOne.channelCount)
        assertEquals(24, sevenOne.bytesPerFrame)
    }

}
