package dev.bicky.sonicplayer.audio.pcm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class PcmFormatTest {
    @Test
    fun packedPcm24AndPcm24In32RemainDistinct() {
        val packed = PcmFormat(
            sampleRateHz = 96_000,
            channelLayout = PcmChannelLayout.STEREO,
            encoding = PcmSampleEncoding.SIGNED_INTEGER,
            validBitsPerSample = 24,
            containerBitsPerSample = 24
        )
        val in32 = packed.copy(containerBitsPerSample = 32)

        assertNotEquals(packed, in32)
        assertEquals(6, packed.bytesPerFrame)
        assertEquals(8, in32.bytesPerFrame)
        assertEquals(1_152, packed.byteCountForFrames(192))
        assertEquals(1_536, in32.byteCountForFrames(192))
    }

    @Test
    fun floatFormatRequiresFullContainerAndNoIntegerAlignment() {
        assertThrows(IllegalArgumentException::class.java) {
            PcmFormat(
                sampleRateHz = 48_000,
                channelLayout = PcmChannelLayout.STEREO,
                encoding = PcmSampleEncoding.FLOAT,
                validBitsPerSample = 24,
                containerBitsPerSample = 32,
                sampleAlignment = PcmSampleAlignment.NOT_APPLICABLE
            )
        }

        val float32 = PcmFormat(
            sampleRateHz = 48_000,
            channelLayout = PcmChannelLayout.STEREO,
            encoding = PcmSampleEncoding.FLOAT,
            validBitsPerSample = 32,
            containerBitsPerSample = 32,
            sampleAlignment = PcmSampleAlignment.NOT_APPLICABLE
        )
        assertEquals(8, float32.bytesPerFrame)
    }

    @Test
    fun rejectsInvalidRateContainerAndChannelLayout() {
        assertThrows(IllegalArgumentException::class.java) {
            PcmFormat(
                sampleRateHz = 0,
                channelLayout = PcmChannelLayout.STEREO,
                encoding = PcmSampleEncoding.SIGNED_INTEGER,
                validBitsPerSample = 16,
                containerBitsPerSample = 16
            )
        }

        assertThrows(IllegalArgumentException::class.java) {
            PcmFormat(
                sampleRateHz = 44_100,
                channelLayout = PcmChannelLayout.STEREO,
                encoding = PcmSampleEncoding.SIGNED_INTEGER,
                validBitsPerSample = 24,
                containerBitsPerSample = 20
            )
        }

        assertThrows(IllegalArgumentException::class.java) {
            PcmChannelLayout.Positioned(
                listOf(
                    PcmChannelPosition.FRONT_LEFT,
                    PcmChannelPosition.FRONT_LEFT
                )
            )
        }
    }

    @Test
    fun supportsKnownCountWithUnspecifiedSpeakerMapping() {
        val format = PcmFormat(
            sampleRateHz = 192_000,
            channelLayout = PcmChannelLayout.Unspecified(6),
            encoding = PcmSampleEncoding.SIGNED_INTEGER,
            validBitsPerSample = 32,
            containerBitsPerSample = 32
        )

        assertEquals(6, format.channelCount)
        assertEquals(24, format.bytesPerFrame)
    }

    @Test
    fun pcmBufferExposesReadOnlyDataLimitedToDeclaredFrames() {
        val format = PcmFormat(
            sampleRateHz = 48_000,
            channelLayout = PcmChannelLayout.STEREO,
            encoding = PcmSampleEncoding.SIGNED_INTEGER,
            validBitsPerSample = 16,
            containerBitsPerSample = 16
        )
        val pcm = PcmBuffer(
            format = format,
            frameCount = 4,
            presentationTimeUs = 0L,
            data = ByteBuffer.allocate(32)
        )

        assertEquals(16, pcm.byteCount)
        assertEquals(16, pcm.dataForRead().remaining())
        assertTrue(pcm.dataForRead().isReadOnly)
    }
}
