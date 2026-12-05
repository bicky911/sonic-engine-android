package dev.bicky.sonicplayer.playback

import android.media.AudioDeviceInfo
import android.media.AudioTrack
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * PCM-only sink that forwards decoder output directly to Media3's AudioOutput.
 *
 * Unlike DefaultAudioSink, this class has no AudioProcessor chain and does not
 * apply DefaultAudioSink's 20 ms PCM startup volume ramp. AudioOutput still
 * owns platform AudioTrack creation, routing, timestamps and buffer tracking.
 *
 * This is a sample-preserving application-side write path, not proof of
 * end-to-end bit-perfect output. Android/HAL/USB/DAC behavior remains outside
 * this class. Encoder delay/padding trimming is deliberately not implemented
 * yet; formats carrying that metadata must remain ineligible for a gapless or
 * end-to-end bit-perfect claim.
 *
 * The sink intentionally rejects encoded passthrough, offload, tunneling and
 * PCM channel remapping. ExoPlayer must decode compressed media to PCM first.
 */
@OptIn(UnstableApi::class)
class SamplePreservingPcmAudioSink(
    outputProvider: AudioOutputProvider
) : AudioSink {

    private var audioOutputProvider: AudioOutputProvider = outputProvider
    private var audioSinkListener: AudioSink.Listener? = null
    private var audioOutput: AudioOutput? = null
    private var audioOutputConfig: AudioOutputProvider.OutputConfig? = null
    private var configuredFormat: Format? = null

    private var audioAttributes: AudioAttributes = AudioAttributes.Builder().build()
    private var audioSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var preferredDevice: AudioDeviceInfo? = null
    private var virtualDeviceId: Int = C.INDEX_UNSET
    private var outputStreamOffsetUs: Long = 0L
    private var preferredBufferSize: Int = C.LENGTH_UNSET

    private var auxEffectInfo: AuxEffectInfo? = null
    private var volume: Float = 1f
    private var playbackParameters: PlaybackParameters = PlaybackParameters.DEFAULT
    private var skipSilenceRequested: Boolean = false
    private var tunnelingEnabled: Boolean = false
    private var playWhenReady: Boolean = false
    private var endOfStream: Boolean = false
    private var discontinuityPending: Boolean = false

    private var activeInputBuffer: java.nio.ByteBuffer? = null
    private var activeInputPresentationTimeUs: Long = C.TIME_UNSET
    private var activeInputFrameCount: Long = 0L
    private var lastInputEndTimeUs: Long = C.TIME_UNSET
    private var writtenDurationUs: Long = 0L
    private var lastFeedTimeMs: Long = 0L

    private val outputListener = object : AudioOutput.Listener {
        override fun onPositionAdvancing(playoutStartSystemTimeMs: Long) {
            audioSinkListener?.onPositionAdvancing(playoutStartSystemTimeMs)
        }

        override fun onOffloadDataRequest() {
            // Offload is disabled for this PCM-only sink.
        }

        override fun onOffloadPresentationEnded() {
            // Offload is disabled for this PCM-only sink.
        }

        override fun onUnderrun() {
            val output = audioOutput ?: return
            val sampleRate = output.sampleRate
            val frameCount = output.bufferSizeInFrames
            val bytesPerFrame = configuredFormat?.let(::bytesPerFrame) ?: 0
            val bufferBytes = if (bytesPerFrame > 0) {
                (frameCount * bytesPerFrame).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            } else {
                0
            }
            val bufferDurationMs = if (sampleRate > 0) {
                frameCount * 1_000L / sampleRate
            } else {
                C.TIME_UNSET
            }
            val elapsed = if (lastFeedTimeMs == 0L) {
                0L
            } else {
                (System.currentTimeMillis() - lastFeedTimeMs).coerceAtLeast(0L)
            }
            audioSinkListener?.onUnderrun(bufferBytes, bufferDurationMs, elapsed)
        }

        override fun onReleased() {
            // Output lifetime is managed synchronously by this sink.
        }
    }

    override fun setListener(listener: AudioSink.Listener) {
        audioSinkListener = listener
    }

    override fun setPlayerId(playerId: PlayerId?) {
        this.playerId = playerId
        playerId?.let { audioOutput?.setPlayerId(it) }
    }

    override fun setClock(clock: Clock) {
        audioOutputProvider.setClock(clock)
    }

    override fun supportsFormat(format: Format): Boolean =
        getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun getFormatSupport(format: Format): Int {
        if (tunnelingEnabled || !isDirectPcmFormat(format)) {
            return AudioSink.SINK_FORMAT_UNSUPPORTED
        }

        return runCatching {
            val support = audioOutputProvider.getFormatSupport(buildFormatConfig(format))
            if (support.supportLevel == AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY) {
                AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
            } else {
                AudioSink.SINK_FORMAT_UNSUPPORTED
            }
        }.getOrDefault(AudioSink.SINK_FORMAT_UNSUPPORTED)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val output = audioOutput ?: return AudioSink.CURRENT_POSITION_NOT_SET
        val positionUs = output.positionUs
        return if (positionUs == C.TIME_UNSET) {
            AudioSink.CURRENT_POSITION_NOT_SET
        } else {
            positionUs.coerceAtLeast(0L)
        }
    }

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        val format = audioSinkConfig.format
        if (audioSinkConfig.outputChannelMapping != null) {
            throw AudioSink.ConfigurationException(
                "PCM channel remapping is not supported by the sample-preserving sink.",
                format
            )
        }
        if (tunnelingEnabled || !isDirectPcmFormat(format)) {
            throw AudioSink.ConfigurationException(
                "The sample-preserving sink accepts direct linear PCM only.",
                format
            )
        }

        preferredBufferSize = audioSinkConfig.preferredBufferSizeOverride
            .takeIf { it > 0 } ?: C.LENGTH_UNSET

        if (configuredFormat != format) {
            releaseOutput()
            configuredFormat = format
            resetStreamState()
        }
    }

    override fun play() {
        playWhenReady = true
        audioOutput?.play()
    }

    override fun handleDiscontinuity() {
        discontinuityPending = true
    }

    override fun handleBuffer(
        buffer: java.nio.ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        val format = configuredFormat
            ?: throw AudioSink.WriteException(AudioTrack.ERROR_INVALID_OPERATION, Format.Builder().build(), false)

        if (encodedAccessUnitCount != 1) {
            throw AudioSink.WriteException(AudioTrack.ERROR_BAD_VALUE, format, false)
        }
        if (!buffer.isDirect) {
            throw AudioSink.WriteException(AudioTrack.ERROR_BAD_VALUE, format, false)
        }
        if (buffer.remaining() == 0) return true

        val bytesPerFrame = bytesPerFrame(format)
        if (bytesPerFrame <= 0 || buffer.remaining() % bytesPerFrame != 0) {
            throw AudioSink.WriteException(AudioTrack.ERROR_BAD_VALUE, format, false)
        }

        val output = ensureOutput(format)
        buffer.order(ByteOrder.nativeOrder())

        val isRetry = activeInputBuffer === buffer
        val adjustedPresentationTimeUs = if (isRetry) {
            activeInputPresentationTimeUs
        } else {
            val nextPts = safeAdd(presentationTimeUs, outputStreamOffsetUs)
            if (discontinuityPending ||
                (lastInputEndTimeUs != C.TIME_UNSET &&
                    abs(nextPts - lastInputEndTimeUs) > DISCONTINUITY_TOLERANCE_US)
            ) {
                audioSinkListener?.onPositionDiscontinuity()
            }
            discontinuityPending = false
            activeInputBuffer = buffer
            activeInputPresentationTimeUs = nextPts
            activeInputFrameCount = buffer.remaining().toLong() / bytesPerFrame
            nextPts
        }

        val totalDurationUs = activeInputFrameCount * 1_000_000L / format.sampleRate
        lastFeedTimeMs = System.currentTimeMillis()

        val fullyHandled = try {
            output.write(buffer, 1, adjustedPresentationTimeUs)
        } catch (failure: AudioOutput.WriteException) {
            activeInputBuffer = null
            throw AudioSink.WriteException(failure.errorCode, format, failure.isRecoverable)
        }

        if (fullyHandled) {
            lastInputEndTimeUs = safeAdd(adjustedPresentationTimeUs, totalDurationUs)
            writtenDurationUs = safeAdd(writtenDurationUs, totalDurationUs)
            activeInputBuffer = null
            activeInputPresentationTimeUs = C.TIME_UNSET
            activeInputFrameCount = 0L
        } else if (buffer.position() > buffer.limit()) {
            throw AudioSink.WriteException(AudioTrack.ERROR_BAD_VALUE, format, false)
        }

        return fullyHandled
    }

    override fun playToEndOfStream() {
        endOfStream = true
        if (activeInputBuffer == null) {
            audioOutput?.stop()
        }
    }

    override fun isEnded(): Boolean =
        endOfStream && activeInputBuffer == null && !hasPendingData()

    override fun hasPendingData(): Boolean {
        val output = audioOutput ?: return false
        val positionUs = output.positionUs
        return positionUs != C.TIME_UNSET && positionUs < writtenDurationUs
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        this.playbackParameters = playbackParameters
        audioOutput?.setPlaybackParameters(playbackParameters)
    }

    override fun getPlaybackParameters(): PlaybackParameters =
        audioOutput?.playbackParameters ?: playbackParameters

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
        if (skipSilenceRequested != skipSilenceEnabled) {
            skipSilenceRequested = skipSilenceEnabled
            // This sink does not contain a silence-skipping processor.
            audioSinkListener?.onSkipSilenceEnabledChanged(false)
        }
    }

    override fun getSkipSilenceEnabled(): Boolean = false

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        if (this.audioAttributes != audioAttributes) {
            this.audioAttributes = audioAttributes
            audioSessionId = C.AUDIO_SESSION_ID_UNSET
            releaseOutput()
        }
    }

    override fun getAudioAttributes(): AudioAttributes = audioAttributes

    override fun setAudioSessionId(audioSessionId: Int) {
        if (this.audioSessionId != audioSessionId) {
            this.audioSessionId = audioSessionId
            releaseOutput()
        }
    }

    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) {
        this.auxEffectInfo = auxEffectInfo
        audioOutput?.let { output ->
            output.attachAuxEffect(auxEffectInfo.effectId)
            output.setAuxEffectSendLevel(auxEffectInfo.sendLevel)
        }
    }

    override fun setPreferredDevice(audioDeviceInfo: AudioDeviceInfo?) {
        if (preferredDevice?.id != audioDeviceInfo?.id) {
            preferredDevice = audioDeviceInfo
            releaseOutput()
        }
    }

    override fun setVirtualDeviceId(virtualDeviceId: Int) {
        if (this.virtualDeviceId != virtualDeviceId) {
            this.virtualDeviceId = virtualDeviceId
            releaseOutput()
        }
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        this.outputStreamOffsetUs = outputStreamOffsetUs
    }

    override fun getAudioTrackBufferSizeUs(): Long {
        val output = audioOutput ?: return C.TIME_UNSET
        val sampleRate = output.sampleRate
        if (sampleRate <= 0) return C.TIME_UNSET
        return output.bufferSizeInFrames * 1_000_000L / sampleRate
    }

    override fun enableTunnelingV21() {
        tunnelingEnabled = true
        releaseOutput()
    }

    override fun disableTunneling() {
        if (tunnelingEnabled) {
            tunnelingEnabled = false
            audioSessionId = C.AUDIO_SESSION_ID_UNSET
            releaseOutput()
        }
    }

    override fun setAudioOutputProvider(audioOutputProvider: AudioOutputProvider) {
        if (this.audioOutputProvider !== audioOutputProvider) {
            releaseOutput()
            this.audioOutputProvider = audioOutputProvider
        }
    }

    override fun setVolume(volume: Float) {
        this.volume = volume.coerceIn(0f, 1f)
        audioOutput?.setVolume(this.volume)
    }

    override fun pause() {
        playWhenReady = false
        audioOutput?.pause()
    }

    override fun flush() {
        audioOutput?.flush()
        resetStreamState()
    }

    override fun reset() {
        releaseOutput()
        configuredFormat = null
        resetStreamState()
    }

    override fun release() {
        reset()
        audioOutputProvider.release()
    }

    private fun ensureOutput(format: Format): AudioOutput {
        audioOutput?.let { return it }

        val formatConfig = buildFormatConfig(format)
        val support = audioOutputProvider.getFormatSupport(formatConfig)
        if (support.supportLevel != AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY) {
            throw AudioSink.InitializationException(
                "The selected AudioOutputProvider cannot handle this PCM format directly.",
                AudioTrack.STATE_UNINITIALIZED,
                format,
                false,
                null
            )
        }

        val outputConfig = try {
            audioOutputProvider.getOutputConfig(formatConfig)
        } catch (failure: AudioOutputProvider.ConfigurationException) {
            throw AudioSink.InitializationException(
                "Unable to configure the PCM AudioOutput.",
                AudioTrack.STATE_UNINITIALIZED,
                format,
                false,
                failure
            )
        }

        val output = try {
            audioOutputProvider.getAudioOutput(outputConfig)
        } catch (failure: AudioOutputProvider.InitializationException) {
            throw AudioSink.InitializationException(
                "Unable to initialize the PCM AudioOutput.",
                AudioTrack.STATE_UNINITIALIZED,
                format,
                false,
                failure
            )
        }

        audioOutputConfig = outputConfig
        audioOutput = output
        output.addListener(outputListener)
        audioSinkListener?.onAudioTrackInitialized(
            AudioSink.AudioTrackConfig(
                outputConfig.encoding,
                outputConfig.sampleRate,
                outputConfig.channelMask,
                outputConfig.isTunneling,
                outputConfig.isOffload,
                outputConfig.bufferSize
            )
        )
        output.setVolume(volume)
        output.setPlaybackParameters(playbackParameters)
        playerId?.let(output::setPlayerId)
        auxEffectInfo?.let {
            output.attachAuxEffect(it.effectId)
            output.setAuxEffectSendLevel(it.sendLevel)
        }
        if (playWhenReady) output.play()
        val sessionId = output.audioSessionId
        if (sessionId != C.AUDIO_SESSION_ID_UNSET) {
            audioSinkListener?.onAudioSessionIdChanged(sessionId)
        }
        return output
    }

    private var playerId: PlayerId? = null

    private fun buildFormatConfig(format: Format): AudioOutputProvider.FormatConfig {
        val builder = AudioOutputProvider.FormatConfig.Builder(format)
            .setAudioAttributes(audioAttributes)
            .setAudioSessionId(audioSessionId)
            .setEnableHighResolutionPcmOutput(true)
            .setEnableOffload(false)
            .setEnablePlaybackParameters(true)
            .setEnableTunneling(false)
            .setPreferredDevice(preferredDevice)
            .setVirtualDeviceId(virtualDeviceId)

        if (preferredBufferSize != C.LENGTH_UNSET) {
            builder.setPreferredBufferSize(preferredBufferSize)
        }
        return builder.build()
    }

    private fun releaseOutput() {
        val output = audioOutput ?: return
        output.removeListener(outputListener)
        val outputConfig = audioOutputConfig
        output.release()
        if (outputConfig != null) {
            audioSinkListener?.onAudioTrackReleased(
                AudioSink.AudioTrackConfig(
                    outputConfig.encoding,
                    outputConfig.sampleRate,
                    outputConfig.channelMask,
                    outputConfig.isTunneling,
                    outputConfig.isOffload,
                    outputConfig.bufferSize
                )
            )
        }
        audioOutput = null
        audioOutputConfig = null
    }

    private fun resetStreamState() {
        activeInputBuffer = null
        activeInputPresentationTimeUs = C.TIME_UNSET
        activeInputFrameCount = 0L
        lastInputEndTimeUs = C.TIME_UNSET
        writtenDurationUs = 0L
        lastFeedTimeMs = 0L
        endOfStream = false
        discontinuityPending = false
    }

    private fun isDirectPcmFormat(format: Format): Boolean =
        !tunnelingEnabled &&
            format.sampleMimeType == MimeTypes.AUDIO_RAW &&
            Util.isEncodingLinearPcm(format.pcmEncoding) &&
            format.sampleRate > 0 &&
            format.channelCount > 0

    private fun bytesPerFrame(format: Format): Int =
        runCatching { Util.getPcmFrameSize(format.pcmEncoding, format.channelCount) }
            .getOrDefault(0)

    private fun safeAdd(left: Long, right: Long): Long = when {
        right > 0 && left > Long.MAX_VALUE - right -> Long.MAX_VALUE
        right < 0 && left < Long.MIN_VALUE - right -> Long.MIN_VALUE
        else -> left + right
    }

    companion object {
        private const val DISCONTINUITY_TOLERANCE_US = 2_000L
    }
}
