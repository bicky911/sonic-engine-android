package dev.bicky.sonicplayer.playback

import android.media.AudioFormat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class SamplePreservingPcmAudioSinkTest {

    @Test
    fun forwardsOnlyFramesBetweenEncoderDelayAndPaddingAcrossBuffers() {
        val output = RecordingAudioOutput()
        val sink = SamplePreservingPcmAudioSink(RecordingOutputProvider(output))
        val format = pcmFormat(encoderDelay = 1, encoderPadding = 1)

        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        val first = stereoFrames(startFrame = 0, frameCount = 4)
        assertTrue(sink.handleBuffer(first, FIRST_PTS_US, 1))
        val second = stereoFrames(startFrame = 4, frameCount = 3)
        assertTrue(sink.handleBuffer(second, FIRST_PTS_US + 4_000L, 1))

        drainToEnd(sink)

        assertArrayEquals(stereoFrameBytes(startFrame = 1, frameCount = 5), output.bytes())
        assertEquals(listOf(FIRST_PTS_US + 1_000L, FIRST_PTS_US + 3_000L), output.writeTimestamps.distinct())
        assertTrue(output.stopped)
    }

    @Test
    fun adjustsPresentationTimeAfterLargeDecoderTimestampDiscontinuity() {
        val output = RecordingAudioOutput()
        val sink = SamplePreservingPcmAudioSink(RecordingOutputProvider(output))
        sink.configure(AudioSink.AudioSinkConfig.Builder(pcmFormat(0, 0)).build())

        val first = stereoFrames(startFrame = 0, frameCount = 2)
        assertTrue(sink.handleBuffer(first, FIRST_PTS_US, 1))

        val secondPtsUs = FIRST_PTS_US + 500_000L
        val second = stereoFrames(startFrame = 2, frameCount = 2)
        assertTrue(sink.handleBuffer(second, secondPtsUs, 1))

        assertEquals(
            listOf(FIRST_PTS_US, secondPtsUs),
            output.writeTimestamps.distinct()
        )
        assertArrayEquals(stereoFrameBytes(0, 4), output.bytes())
    }

    @Test
    fun drainsOldTrimmerTailBeforeStartingNewTimestampSegment() {
        val output = RecordingAudioOutput()
        val sink = SamplePreservingPcmAudioSink(RecordingOutputProvider(output))
        sink.configure(AudioSink.AudioSinkConfig.Builder(pcmFormat(0, 1)).build())

        val first = stereoFrames(startFrame = 0, frameCount = 3)
        assertTrue(sink.handleBuffer(first, FIRST_PTS_US, 1))

        val secondPtsUs = FIRST_PTS_US + 500_000L
        val second = stereoFrames(startFrame = 3, frameCount = 3)
        assertTrue(sink.handleBuffer(second, secondPtsUs, 1))

        drainToEnd(sink)

        assertArrayEquals(stereoFrameBytes(0, 5), output.bytes())
        assertEquals(
            listOf(FIRST_PTS_US, FIRST_PTS_US + 2_000L, secondPtsUs),
            output.writeTimestamps.distinct()
        )
        assertEquals(secondPtsUs + 2_000L, sink.getCurrentPositionUs(true))
    }

    @Test
    fun rejectsMultichannelPcmWhenSourceChannelOrderIsUnknown() {
        val output = RecordingAudioOutput()
        val sink = SamplePreservingPcmAudioSink(RecordingOutputProvider(output))
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setSampleRate(SAMPLE_RATE)
            .setChannelCount(6)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .build()

        assertEquals(AudioSink.SINK_FORMAT_UNSUPPORTED, sink.getFormatSupport(format))
    }

    @Test
    fun formatSupportRejectsProviderOutputWithDifferentChannelMask() {
        val output = RecordingAudioOutput()
        val sink = SamplePreservingPcmAudioSink(RecordingOutputProvider(output))
        val monoFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setSampleRate(SAMPLE_RATE)
            .setChannelCount(1)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .build()

        assertEquals(AudioSink.SINK_FORMAT_UNSUPPORTED, sink.getFormatSupport(monoFormat))
    }

    @Test
    fun rejectsEncoderDelayMetadataThatWouldExceedSafeTrimMemoryLimit() {
        val output = RecordingAudioOutput()
        val sink = SamplePreservingPcmAudioSink(RecordingOutputProvider(output))
        val format = pcmFormat(encoderDelay = 5_000_000, encoderPadding = 0)

        try {
            sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())
            throw AssertionError("Expected excessive encoder-delay metadata to be rejected.")
        } catch (expected: AudioSink.ConfigurationException) {
            assertTrue(expected.message.orEmpty().contains("safe trim-buffer limit"))
        }
    }

    @Test
    fun audioAttributeAndSessionChangesRebuildProviderOutputConfiguration() {
        val output = RecordingAudioOutput()
        val provider = RecordingOutputProvider(output)
        val sink = SamplePreservingPcmAudioSink(provider)
        sink.configure(AudioSink.AudioSinkConfig.Builder(pcmFormat(0, 0)).build())

        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_ALARM)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        sink.setAudioAttributes(attributes)
        sink.setAudioSessionId(1234)

        val latestConfig = provider.requestedOutputConfigs.last()
        assertEquals(attributes, latestConfig.audioAttributes)
        assertEquals(1234, latestConfig.audioSessionId)
    }

    @Test
    fun partialAudioOutputWritesRetrySameBufferAndTimestampWithoutDuplicatingSamples() {
        val output = RecordingAudioOutput(maxBytesPerWrite = 4)
        val sink = SamplePreservingPcmAudioSink(RecordingOutputProvider(output))
        val format = pcmFormat(encoderDelay = 1, encoderPadding = 1)

        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        val first = stereoFrames(startFrame = 0, frameCount = 4)
        assertTrue(sink.handleBuffer(first, FIRST_PTS_US, 1))
        val second = stereoFrames(startFrame = 4, frameCount = 3)
        assertTrue(sink.handleBuffer(second, FIRST_PTS_US + 4_000L, 1))

        drainToEnd(sink)

        assertArrayEquals(stereoFrameBytes(startFrame = 1, frameCount = 5), output.bytes())
        assertEquals(FIRST_PTS_US + 1_000L, output.writeTimestamps.first())
        assertTrue(
            "A partial write must be retried with its original presentation timestamp.",
            output.writeTimestamps.count { it == FIRST_PTS_US + 1_000L } > 1
        )
        assertTrue(output.stopped)
    }

    private fun drainToEnd(sink: SamplePreservingPcmAudioSink) {
        repeat(32) {
            if (sink.isEnded()) return
            sink.playToEndOfStream()
        }
        assertTrue("The sink did not reach end-of-stream.", sink.isEnded())
    }

    private fun pcmFormat(encoderDelay: Int, encoderPadding: Int): Format =
        Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setSampleRate(SAMPLE_RATE)
            .setChannelCount(CHANNEL_COUNT)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setEncoderDelay(encoderDelay)
            .setEncoderPadding(encoderPadding)
            .build()

    private fun stereoFrames(startFrame: Int, frameCount: Int): ByteBuffer =
        ByteBuffer.wrap(stereoFrameBytes(startFrame, frameCount))
            .order(ByteOrder.nativeOrder())
            .let { source ->
                ByteBuffer.allocateDirect(source.remaining())
                    .order(ByteOrder.nativeOrder())
                    .put(source)
                    .flip() as ByteBuffer
            }

    private fun stereoFrameBytes(startFrame: Int, frameCount: Int): ByteArray {
        val buffer = ByteBuffer.allocate(frameCount * BYTES_PER_FRAME)
            .order(ByteOrder.nativeOrder())
        repeat(frameCount) { index ->
            val frame = startFrame + index
            buffer.putShort((frame * 2).toShort())
            buffer.putShort((frame * 2 + 1).toShort())
        }
        return buffer.array()
    }

    private class RecordingOutputProvider(
        private val output: RecordingAudioOutput
    ) : AudioOutputProvider {
        val requestedOutputConfigs = mutableListOf<AudioOutputProvider.OutputConfig>()

        override fun getFormatSupport(
            formatConfig: AudioOutputProvider.FormatConfig
        ): AudioOutputProvider.FormatSupport =
            AudioOutputProvider.FormatSupport.Builder()
                .setFormatSupportLevel(AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY)
                .build()

        override fun getOutputConfig(
            formatConfig: AudioOutputProvider.FormatConfig
        ): AudioOutputProvider.OutputConfig =
            AudioOutputProvider.OutputConfig.Builder()
                .setEncoding(formatConfig.format.pcmEncoding)
                .setSampleRate(formatConfig.format.sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .setBufferSize(4096)
                .setAudioAttributes(formatConfig.audioAttributes)
                .setAudioSessionId(formatConfig.audioSessionId)
                .build()
                .also(requestedOutputConfigs::add)

        override fun getAudioOutput(
            config: AudioOutputProvider.OutputConfig
        ): AudioOutput = output

        override fun addListener(listener: AudioOutputProvider.Listener) = Unit
        override fun removeListener(listener: AudioOutputProvider.Listener) = Unit
        override fun release() = Unit
    }

    private class RecordingAudioOutput(
        private val maxBytesPerWrite: Int = Int.MAX_VALUE
    ) : AudioOutput {
        private val written = ByteArrayOutputStream()
        val writeTimestamps = mutableListOf<Long>()
        var stopped = false
            private set
        private var sampleRate = SAMPLE_RATE

        fun bytes(): ByteArray = written.toByteArray()

        override fun play() = Unit
        override fun pause() = Unit
        override fun write(
            buffer: ByteBuffer,
            encodedAccessUnitCount: Int,
            presentationTimeUs: Long
        ): Boolean {
            writeTimestamps += presentationTimeUs
            val byteCount = min(buffer.remaining(), maxBytesPerWrite)
            val chunk = ByteArray(byteCount)
            buffer.get(chunk)
            written.write(chunk)
            return !buffer.hasRemaining()
        }

        override fun flush() {
            written.reset()
            writeTimestamps.clear()
            stopped = false
        }

        override fun stop() {
            stopped = true
        }

        override fun release() = Unit
        override fun setVolume(volume: Float) = Unit
        override fun isOffloadedPlayback(): Boolean = false
        override fun getAudioSessionId(): Int = C.AUDIO_SESSION_ID_UNSET
        override fun getSampleRate(): Int = sampleRate
        override fun getBufferSizeInFrames(): Long = 1024L
        override fun getPositionUs(): Long =
            written.size().toLong() / BYTES_PER_FRAME * C.MICROS_PER_SECOND / sampleRate

        override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT
        override fun isStalled(): Boolean = false
        override fun addListener(listener: AudioOutput.Listener) = Unit
        override fun removeListener(listener: AudioOutput.Listener) = Unit
        override fun setPlaybackParameters(playbackParams: PlaybackParameters) = Unit
        override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) = Unit
        override fun setOffloadEndOfStream() = Unit
        override fun attachAuxEffect(effectId: Int) = Unit
        override fun setAuxEffectSendLevel(level: Float) = Unit
        override fun setPreferredDevice(preferredDevice: android.media.AudioDeviceInfo?) = Unit
    }

    companion object {
        private const val SAMPLE_RATE = 1_000
        private const val CHANNEL_COUNT = 2
        private const val BYTES_PER_FRAME = 4
        private const val FIRST_PTS_US = 7_000_000L
    }
}
