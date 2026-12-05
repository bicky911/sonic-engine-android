package dev.bicky.sonicplayer.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.exoplayer.audio.TrimmingAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class PcmEncoderTrimmingTest {

    @Test
    fun trimsEncoderDelayAndPaddingByWholePcmFrames() {
        val processor = TrimmingAudioProcessor()
        val format = AudioFormat(
            /* sampleRate= */ 48_000,
            /* channelCount= */ 2,
            C.ENCODING_PCM_16BIT
        )
        processor.setTrimFrameCount(/* start= */ 2, /* end= */ 2)
        processor.configure(format)
        processor.flush()

        val input = stereoPcm16Frames(10)
        processor.queueInput(input)
        assertEquals(0, input.remaining())

        // Reconfiguration pending at EOS tells TrimmingAudioProcessor that
        // the held tail is encoder padding, not samples to flush to output.
        processor.setTrimFrameCount(/* start= */ 2, /* end= */ 2)
        processor.configure(format)
        processor.queueEndOfStream()

        val output = drainShortSamples(processor)
        assertEquals(
            listOf(4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
            output
        )
        assertEquals(4L, processor.trimmedFrameCount)
    }

    @Test
    fun holdsTailAcrossInputBuffersAndTrimsItOnlyAtTrackBoundary() {
        val processor = TrimmingAudioProcessor()
        val format = AudioFormat(
            /* sampleRate= */ 44_100,
            /* channelCount= */ 2,
            C.ENCODING_PCM_16BIT
        )
        processor.setTrimFrameCount(/* start= */ 2, /* end= */ 2)
        processor.configure(format)
        processor.flush()

        val firstBuffer = stereoPcm16Frames(startFrame = 0, frameCount = 4)
        processor.queueInput(firstBuffer)
        assertEquals(0, firstBuffer.remaining())
        assertEquals(0, processor.output.remaining())

        val secondBuffer = stereoPcm16Frames(startFrame = 4, frameCount = 6)
        processor.queueInput(secondBuffer)
        assertEquals(0, secondBuffer.remaining())

        processor.setTrimFrameCount(/* start= */ 2, /* end= */ 2)
        processor.configure(format)
        processor.queueEndOfStream()

        val output = drainShortSamples(processor)
        assertEquals(
            listOf(4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
            output
        )
        assertEquals(4L, processor.trimmedFrameCount)
    }

    private fun stereoPcm16Frames(frameCount: Int): ByteBuffer =
        stereoPcm16Frames(startFrame = 0, frameCount = frameCount)

    private fun stereoPcm16Frames(startFrame: Int, frameCount: Int): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(frameCount * 4).order(ByteOrder.nativeOrder())
        repeat(frameCount) { index ->
            val frame = startFrame + index
            buffer.putShort((frame * 2).toShort())
            buffer.putShort((frame * 2 + 1).toShort())
        }
        return buffer.apply { flip() }
    }

    private fun drainShortSamples(processor: TrimmingAudioProcessor): List<Int> {
        val result = mutableListOf<Int>()
        while (!processor.isEnded()) {
            val output = processor.output
            while (output.remaining() >= Short.SIZE_BYTES) {
                result += output.short.toInt()
            }
        }
        return result
    }
}
