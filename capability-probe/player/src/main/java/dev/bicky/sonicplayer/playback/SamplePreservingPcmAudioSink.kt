package dev.bicky.sonicplayer.playback

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.TrimmingAudioProcessor
import dev.bicky.sonicplayer.audio.output.AudioDiagnosticsStore
import dev.bicky.sonicplayer.audio.output.ProcessingInventoryStatus
import dev.bicky.sonicplayer.audio.output.SampleProcessingOperation
import dev.bicky.sonicplayer.audio.output.SampleProcessingState
import dev.bicky.sonicplayer.audio.output.SampleProcessingStep
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque

/**
 * PCM-only Media3 sink.
 *
 * Decoded PCM is passed through Media3's metadata trimmer and then directly to
 * AudioOutput.write(). There is no DefaultAudioSink AudioProcessor chain and no
 * DefaultAudioSink 20 ms startup volume ramp.
 *
 * Encoder delay/padding is removed in whole PCM frames by Media3's
 * TrimmingAudioProcessor. Pending configurations are drained before the next
 * stream is activated, allowing compatible AudioOutput instances to be reused
 * across track boundaries.
 *
 * Android AudioTrack/HAL/USB/DAC processing remains outside this class's
 * verification boundary, so the processing inventory remains INCOMPLETE.
 *
 * Encoded passthrough, offload, tunneling and channel remapping are rejected.
 */
@OptIn(UnstableApi::class)
class SamplePreservingPcmAudioSink(
    outputProvider: AudioOutputProvider
) : AudioSink {

    private data class SinkConfiguration(
        val format: Format,
        val formatConfig: AudioOutputProvider.FormatConfig,
        val outputConfig: AudioOutputProvider.OutputConfig
    )

    private data class MediaPositionCheckpoint(
        val outputFramePosition: Long,
        val mediaTimeUs: Long
    )

    private var audioOutputProvider: AudioOutputProvider = outputProvider
    private var audioSinkListener: AudioSink.Listener? = null
    private var audioOutput: AudioOutput? = null
    private var audioOutputConfig: AudioOutputProvider.OutputConfig? = null

    private var activeConfiguration: SinkConfiguration? = null
    private var pendingConfiguration: SinkConfiguration? = null
    private var pendingConfigurationEndQueued = false

    private val trimmingProcessor = TrimmingAudioProcessor()
    private var processorConfigured = false

    private var audioAttributes: AudioAttributes = AudioAttributes.Builder().build()
    private var audioSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var preferredDevice: AudioDeviceInfo? = null
    private var virtualDeviceId: Int = C.INDEX_UNSET
    private var outputStreamOffsetUs: Long = 0L
    private var preferredBufferSize: Int = C.LENGTH_UNSET

    private var auxEffectInfo = AuxEffectInfo(AuxEffectInfo.NO_AUX_EFFECT_ID, 0f)
    private var volume = 1f
    private var playbackParameters = PlaybackParameters.DEFAULT
    private var playerId: PlayerId? = null
    private var tunnelingEnabled = false
    private var playWhenReady = false

    private var inputBuffer: ByteBuffer? = null
    private var activeInputPresentationTimeUs = C.TIME_UNSET
    private var activeInputFrameCount = 0L
    private var expectedNextInputPresentationTimeUs = C.TIME_UNSET
    private var timestampDiscontinuityDrainPending = false
    private var timestampDiscontinuityFormat: Format? = null
    private var outputBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var outputBufferFrames = 0L
    private var outputBufferPresentationTimeUs = C.TIME_UNSET

    private var streamStarted = false
    private var streamStartPresentationTimeUs = C.TIME_UNSET
    private var streamOutputFrames = 0L
    private var seekStartDetectionPending = false
    private var discontinuityPending = false

    /** Cumulative frames written to the current AudioOutput since its creation. */
    private var writtenFrames = 0L
    private val mediaPositionCheckpoints = ArrayDeque<MediaPositionCheckpoint>()
    private var mediaTimeAnchorPending = true
    private var lastFeedTimeMs = 0L
    private var endOfStreamRequested = false
    private var endOfStreamHandled = false

    private val outputListener = object : AudioOutput.Listener {
        override fun onPositionAdvancing(playoutStartSystemTimeMs: Long) {
            audioSinkListener?.onPositionAdvancing(playoutStartSystemTimeMs)
        }

        override fun onOffloadDataRequest() = Unit
        override fun onOffloadPresentationEnded() = Unit

        override fun onUnderrun() {
            val output = audioOutput ?: return
            val sampleRate = output.sampleRate
            val frames = output.bufferSizeInFrames
            val bytesPerFrame = activeConfiguration?.let { bytesPerFrame(it.format) } ?: 0
            val bytes = if (bytesPerFrame > 0) {
                (frames * bytesPerFrame).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            } else {
                0
            }
            val durationMs = if (sampleRate > 0) frames * 1_000L / sampleRate else C.TIME_UNSET
            val elapsed = if (lastFeedTimeMs == 0L) {
                0L
            } else {
                (System.currentTimeMillis() - lastFeedTimeMs).coerceAtLeast(0L)
            }
            audioSinkListener?.onUnderrun(bytes, durationMs, elapsed)
        }

        override fun onReleased() = Unit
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
        if (tunnelingEnabled ||
            !isDirectPcmFormat(format) ||
            expectedOutputChannelMask(format) == null
        ) {
            return AudioSink.SINK_FORMAT_UNSUPPORTED
        }
        return runCatching {
            val formatConfig = buildFormatConfig(format)
            val support = audioOutputProvider.getFormatSupport(formatConfig)
            if (support.supportLevel != AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY) {
                return@runCatching AudioSink.SINK_FORMAT_UNSUPPORTED
            }

            val outputConfig = audioOutputProvider.getOutputConfig(formatConfig)
            validateExactOutputFormat(format, outputConfig)
            AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        }.getOrDefault(AudioSink.SINK_FORMAT_UNSUPPORTED)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val output = audioOutput ?: return AudioSink.CURRENT_POSITION_NOT_SET
        val positionUs = output.positionUs
        val sampleRate = output.sampleRate
        if (positionUs == C.TIME_UNSET || sampleRate <= 0) {
            return AudioSink.CURRENT_POSITION_NOT_SET
        }

        val playedFrames = positionUs.coerceAtLeast(0L) * sampleRate / C.MICROS_PER_SECOND
        while (mediaPositionCheckpoints.size > 1) {
            val nextCheckpoint = mediaPositionCheckpoints.elementAt(1)
            if (nextCheckpoint.outputFramePosition > playedFrames) break
            mediaPositionCheckpoints.removeFirst()
        }

        val checkpoint = mediaPositionCheckpoints.peekFirst()
            ?: return AudioSink.CURRENT_POSITION_NOT_SET
        val framesSinceCheckpoint =
            (playedFrames - checkpoint.outputFramePosition).coerceAtLeast(0L)
        return safeAdd(
            checkpoint.mediaTimeUs,
            framesToDurationUs(framesSinceCheckpoint, sampleRate)
        )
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

        val bytesPerFrame = bytesPerFrame(format).toLong()
        val startTrimBytes = format.encoderDelay.coerceAtLeast(0).toLong() * bytesPerFrame
        val endTrimBytes = format.encoderPadding.coerceAtLeast(0).toLong() * bytesPerFrame
        if (startTrimBytes > MAX_TRIM_BUFFER_BYTES ||
            endTrimBytes > MAX_TRIM_BUFFER_BYTES
        ) {
            throw AudioSink.ConfigurationException(
                "Encoder delay/padding metadata exceeds the safe trim-buffer limit.",
                format
            )
        }
        if (expectedOutputChannelMask(format) == null) {
            throw AudioSink.ConfigurationException(
                "A known source channel layout is required for multichannel PCM output.",
                format
            )
        }

        preferredBufferSize = audioSinkConfig.preferredBufferSizeOverride
            .takeIf { it > 0 } ?: C.LENGTH_UNSET

        val formatConfig = buildFormatConfig(format)
        val support = try {
            audioOutputProvider.getFormatSupport(formatConfig)
        } catch (failure: RuntimeException) {
            throw AudioSink.ConfigurationException(
                "Unable to query PCM output support: ${failure.message}",
                format
            )
        }
        if (support.supportLevel != AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY) {
            throw AudioSink.ConfigurationException(
                "The selected output does not advertise direct support for this PCM format.",
                format
            )
        }

        val outputConfig = try {
            audioOutputProvider.getOutputConfig(formatConfig)
        } catch (failure: AudioOutputProvider.ConfigurationException) {
            throw AudioSink.ConfigurationException(
                failure.message ?: "PCM output configuration failed.",
                format
            )
        }
        validateExactOutputFormat(format, outputConfig)
        AudioDiagnosticsStore.recordDecodedFormat(format)

        configureTrimmer(
            format,
            startTrimFrames = format.encoderDelay.coerceAtLeast(0),
            endTrimFrames = format.encoderPadding.coerceAtLeast(0)
        )

        val next = SinkConfiguration(format, formatConfig, outputConfig)
        if (activeConfiguration == null || !streamStarted) {
            activeConfiguration = next
            pendingConfiguration = null
            pendingConfigurationEndQueued = false
            trimmingProcessor.flush()
            processorConfigured = true
            resetStreamTiming()
        } else {
            // TrimmingAudioProcessor keeps the old active format until flush().
            // Its reconfiguration-pending state lets queueEndOfStream() discard
            // the old stream's encoder padding before the new format is activated.
            pendingConfiguration = next
            pendingConfigurationEndQueued = false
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
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        val initialConfiguration = activeConfiguration
            ?: throw AudioSink.WriteException(
                AudioTrack.ERROR_INVALID_OPERATION,
                EMPTY_FORMAT,
                false
            )

        if (encodedAccessUnitCount != 1) {
            throw AudioSink.WriteException(
                AudioTrack.ERROR_BAD_VALUE,
                initialConfiguration.format,
                false
            )
        }
        if (!buffer.isDirect) {
            throw AudioSink.WriteException(
                AudioTrack.ERROR_BAD_VALUE,
                initialConfiguration.format,
                false
            )
        }
        if (buffer.remaining() == 0) return true

        if (pendingConfiguration != null && !drainPendingConfiguration()) {
            return false
        }

        if (!drainProcessorOutput()) {
            return false
        }
        if (timestampDiscontinuityDrainPending && !finishTimestampDiscontinuity()) {
            return false
        }

        if (discontinuityPending && inputBuffer == null) {
            // A stream reconfiguration already resets stream timing and arms
            // its new encoder delay. Only flush the held tail for an intra-
            // stream discontinuity; do not accidentally cancel a new track's
            // encoder-delay trim at a period boundary.
            if (streamStarted) {
                trimmingProcessor.flush()
                resetStreamTiming()
                seekStartDetectionPending = true
            }
            discontinuityPending = false
        }

        val configuration = activeConfiguration
            ?: throw AudioSink.WriteException(
                AudioTrack.ERROR_INVALID_OPERATION,
                EMPTY_FORMAT,
                false
            )

        if (inputBuffer == null) {
            val bytesPerFrame = bytesPerFrame(configuration.format)
            if (bytesPerFrame <= 0 || buffer.remaining() % bytesPerFrame != 0) {
                throw AudioSink.WriteException(
                    AudioTrack.ERROR_BAD_VALUE,
                    configuration.format,
                    false
                )
            }

            val inputPtsUs = safeAdd(presentationTimeUs, outputStreamOffsetUs)
            if (!streamStarted) {
                prepareStreamTiming(configuration.format, presentationTimeUs)
            } else if (expectedNextInputPresentationTimeUs != C.TIME_UNSET) {
                val timingDeltaUs = inputPtsUs - expectedNextInputPresentationTimeUs
                if (timingDeltaUs > TIMESTAMP_DISCONTINUITY_TOLERANCE_US ||
                    timingDeltaUs < -TIMESTAMP_DISCONTINUITY_TOLERANCE_US
                ) {
                    // Finish the old segment with its held trimmer tail before
                    // arming a fresh encoder-delay/padding state for the new PTS.
                    // Otherwise old tail samples would inherit the new segment's
                    // presentation timestamp.
                    trimmingProcessor.queueEndOfStream()
                    timestampDiscontinuityDrainPending = true
                    timestampDiscontinuityFormat = configuration.format
                    audioSinkListener?.onPositionDiscontinuity()
                    if (!finishTimestampDiscontinuity()) return false
                    // finishTimestampDiscontinuity resets stream timing. Initialize
                    // the new segment from this buffer's PTS before queueing it.
                    prepareStreamTiming(configuration.format, presentationTimeUs)
                }
            }

            activeInputPresentationTimeUs = inputPtsUs
            activeInputFrameCount = buffer.remaining().toLong() / bytesPerFrame
            inputBuffer = buffer
        } else {
            check(inputBuffer === buffer) {
                "A partially consumed PCM input buffer must be retried unchanged."
            }
        }

        buffer.order(ByteOrder.nativeOrder())
        trimmingProcessor.queueInput(buffer)

        val fullyConsumed = !buffer.hasRemaining()
        drainProcessorOutput()

        if (fullyConsumed) {
            expectedNextInputPresentationTimeUs = safeAdd(
                activeInputPresentationTimeUs,
                framesToDurationUs(
                    activeInputFrameCount,
                    configuration.format.sampleRate
                )
            )
            activeInputPresentationTimeUs = C.TIME_UNSET
            activeInputFrameCount = 0L
            inputBuffer = null
            return true
        }
        return false
    }

    override fun playToEndOfStream() {
        if (activeConfiguration == null) {
            endOfStreamRequested = true
            endOfStreamHandled = true
            return
        }

        if (pendingConfiguration != null) {
            if (!pendingConfigurationEndQueued) {
                trimmingProcessor.queueEndOfStream()
                pendingConfigurationEndQueued = true
            }
            if (!drainProcessorOutput()) return
            if (trimmingProcessor.isEnded()) {
                activatePendingConfiguration()
            }
            return
        }

        if (!endOfStreamRequested) {
            val configuration = activeConfiguration ?: return
            // Reconfiguration arms TrimmingAudioProcessor's metadata-aware
            // end trim. queueEndOfStream then discards only the held padding.
            configureTrimmer(
                configuration.format,
                startTrimFrames = 0,
                endTrimFrames = configuration.format.encoderPadding.coerceAtLeast(0)
            )
            trimmingProcessor.queueEndOfStream()
            endOfStreamRequested = true
        }

        if (!drainProcessorOutput()) return
        if (trimmingProcessor.isEnded()) {
            audioOutput?.stop()
            endOfStreamHandled = true
        }
    }

    override fun isEnded(): Boolean =
        endOfStreamHandled && !hasPendingData() && !outputBuffer.hasRemaining()

    override fun hasPendingData(): Boolean {
        if (inputBuffer != null || outputBuffer.hasRemaining()) return true
        val output = audioOutput ?: return false
        if (writtenFrames == 0L) return false
        val positionUs = output.positionUs
        if (positionUs == C.TIME_UNSET) return true
        val sampleRate = output.sampleRate
        if (sampleRate <= 0) return true
        val playedFrames = positionUs.coerceAtLeast(0L) * sampleRate / C.MICROS_PER_SECOND
        return playedFrames < writtenFrames
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        this.playbackParameters = playbackParameters
        audioOutput?.setPlaybackParameters(playbackParameters)
    }

    override fun getPlaybackParameters(): PlaybackParameters =
        audioOutput?.playbackParameters ?: playbackParameters

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
        // Request is intentionally ignored; this sink does not skip silence.
        audioSinkListener?.onSkipSilenceEnabledChanged(false)
    }

    override fun getSkipSilenceEnabled(): Boolean = false

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        if (this.audioAttributes == audioAttributes) return
        this.audioAttributes = audioAttributes
        audioSessionId = C.AUDIO_SESSION_ID_UNSET
        reconfigureOutputAndFlush()
    }

    override fun getAudioAttributes(): AudioAttributes = audioAttributes

    override fun setAudioSessionId(audioSessionId: Int) {
        if (this.audioSessionId == audioSessionId) return
        this.audioSessionId = audioSessionId
        reconfigureOutputAndFlush()
    }

    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) {
        this.auxEffectInfo = auxEffectInfo
        audioOutput?.let { output ->
            output.attachAuxEffect(auxEffectInfo.effectId)
            output.setAuxEffectSendLevel(auxEffectInfo.sendLevel)
        }
    }

    override fun setPreferredDevice(audioDeviceInfo: AudioDeviceInfo?) {
        if (preferredDevice?.id == audioDeviceInfo?.id) return
        preferredDevice = audioDeviceInfo
        AudioDiagnosticsStore.recordRoutingRequest(audioDeviceInfo)
        // Preserve queued PCM and the trimmer's held tail during live routing
        // changes. A new device's mixer preference is not claimed until a
        // freshly created AudioOutput has requested it.
        audioOutput?.setPreferredDevice(audioDeviceInfo)
    }

    override fun setVirtualDeviceId(virtualDeviceId: Int) {
        if (this.virtualDeviceId == virtualDeviceId) return
        this.virtualDeviceId = virtualDeviceId
        reconfigureOutputAndFlush()
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        this.outputStreamOffsetUs = outputStreamOffsetUs
    }

    override fun getAudioTrackBufferSizeUs(): Long {
        val output = audioOutput ?: return C.TIME_UNSET
        val sampleRate = output.sampleRate
        if (sampleRate <= 0) return C.TIME_UNSET
        return output.bufferSizeInFrames * C.MICROS_PER_SECOND / sampleRate
    }

    override fun enableTunnelingV21() {
        tunnelingEnabled = true
        flush()
    }

    override fun disableTunneling() {
        if (!tunnelingEnabled) return
        tunnelingEnabled = false
        audioSessionId = C.AUDIO_SESSION_ID_UNSET
        flush()
    }

    override fun setAudioOutputProvider(audioOutputProvider: AudioOutputProvider) {
        if (this.audioOutputProvider === audioOutputProvider) return
        val currentFormat = activeConfiguration?.format
        releaseOutput()
        this.audioOutputProvider.release()
        this.audioOutputProvider = audioOutputProvider
        if (currentFormat != null) {
            activeConfiguration = null
            pendingConfiguration = null
            processorConfigured = false
            seekStartDetectionPending = true
            resetStreamTiming()
            configure(AudioSink.AudioSinkConfig.Builder(currentFormat).build())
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
        releaseOutput()
        if (pendingConfiguration != null) {
            activeConfiguration = pendingConfiguration
            pendingConfiguration = null
        }
        if (processorConfigured) {
            trimmingProcessor.flush()
        }
        inputBuffer = null
        activeInputPresentationTimeUs = C.TIME_UNSET
        activeInputFrameCount = 0L
        expectedNextInputPresentationTimeUs = C.TIME_UNSET
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        outputBufferFrames = 0L
        outputBufferPresentationTimeUs = C.TIME_UNSET
        pendingConfigurationEndQueued = false
        endOfStreamRequested = false
        endOfStreamHandled = false
        seekStartDetectionPending = activeConfiguration != null
        discontinuityPending = false
        resetStreamTiming()
    }

    override fun reset() {
        flush()
        trimmingProcessor.reset()
        processorConfigured = false
        activeConfiguration = null
        pendingConfiguration = null
        preferredBufferSize = C.LENGTH_UNSET
    }

    override fun release() {
        reset()
        audioOutputProvider.release()
    }

    /**
     * Returns an application-visible processing audit. It is intentionally
     * incomplete because AudioTrack/HAL processing is not fully inspectable.
     */
    fun processingSnapshot(): List<SampleProcessingStep> {
        val exactOutput = activeConfiguration?.let {
            audioOutputConfigMatches(it.format, it.outputConfig)
        } == true

        return listOf(
            step(
                SampleProcessingOperation.SOFTWARE_VOLUME,
                if (volume == 1f) SampleProcessingState.NOT_APPLIED
                else SampleProcessingState.APPLIED
            ),
            step(SampleProcessingOperation.EQUALIZER, SampleProcessingState.NOT_APPLIED),
            step(
                SampleProcessingOperation.DSP,
                if (auxEffectInfo.effectId == AuxEffectInfo.NO_AUX_EFFECT_ID) {
                    SampleProcessingState.NOT_APPLIED
                } else {
                    SampleProcessingState.APPLIED
                }
            ),
            step(SampleProcessingOperation.SAMPLE_RATE_CONVERSION, SampleProcessingState.UNKNOWN),
            step(
                SampleProcessingOperation.SAMPLE_FORMAT_CONVERSION,
                if (exactOutput) SampleProcessingState.NOT_APPLIED
                else SampleProcessingState.UNKNOWN
            ),
            step(SampleProcessingOperation.CHANNEL_REMAP, SampleProcessingState.NOT_APPLIED),
            step(SampleProcessingOperation.DITHER, SampleProcessingState.UNKNOWN),
            step(SampleProcessingOperation.DYNAMIC_RANGE_COMPRESSION, SampleProcessingState.UNKNOWN),
            step(SampleProcessingOperation.LIMITER, SampleProcessingState.UNKNOWN),
            step(SampleProcessingOperation.CROSSFADE, SampleProcessingState.NOT_APPLIED),
            step(SampleProcessingOperation.MEDIA3_STARTUP_VOLUME_RAMP, SampleProcessingState.NOT_APPLIED),
            step(
                SampleProcessingOperation.OTHER,
                if (playbackParameters != PlaybackParameters.DEFAULT) {
                    SampleProcessingState.APPLIED
                } else {
                    SampleProcessingState.UNKNOWN
                }
            )
        )
    }

    fun processingInventoryStatus(): ProcessingInventoryStatus =
        ProcessingInventoryStatus.INCOMPLETE

    private fun step(
        operation: SampleProcessingOperation,
        state: SampleProcessingState
    ) = SampleProcessingStep(operation, state)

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


    /**
     * Rebuilds the provider's output config after a routing/session attribute
     * change. Reusing a stale OutputConfig would retain the old audio attributes,
     * session ID or virtual device even though the next AudioOutput is new.
     */
    private fun reconfigureOutputAndFlush() {
        val format = pendingConfiguration?.format ?: activeConfiguration?.format
        if (format != null) {
            val formatConfig = buildFormatConfig(format)
            val support = runCatching {
                audioOutputProvider.getFormatSupport(formatConfig)
            }.getOrElse { failure ->
                throw IllegalStateException("Unable to recheck PCM output support.", failure)
            }
            check(support.supportLevel == AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY) {
                "The output provider no longer supports the active PCM format directly."
            }

            val outputConfig = try {
                audioOutputProvider.getOutputConfig(formatConfig)
            } catch (failure: AudioOutputProvider.ConfigurationException) {
                throw IllegalStateException("Unable to rebuild PCM output configuration.", failure)
            }
            validateExactOutputFormat(format, outputConfig)

            activeConfiguration = SinkConfiguration(format, formatConfig, outputConfig)
            pendingConfiguration = null
            pendingConfigurationEndQueued = false
            configureTrimmer(
                format,
                startTrimFrames = format.encoderDelay.coerceAtLeast(0),
                endTrimFrames = format.encoderPadding.coerceAtLeast(0)
            )
        }
        flush()
    }

    private fun finishTimestampDiscontinuity(): Boolean {
        val format = timestampDiscontinuityFormat ?: return true
        if (!drainProcessorOutput()) return false
        if (!trimmingProcessor.isEnded()) return false

        configureTrimmer(
            format,
            startTrimFrames = 0,
            endTrimFrames = format.encoderPadding.coerceAtLeast(0)
        )
        trimmingProcessor.flush()
        timestampDiscontinuityDrainPending = false
        timestampDiscontinuityFormat = null
        resetStreamTiming()
        seekStartDetectionPending = true
        return true
    }

    private fun configureTrimmer(
        format: Format,
        startTrimFrames: Int,
        endTrimFrames: Int
    ) {
        trimmingProcessor.setTrimFrameCount(startTrimFrames, endTrimFrames)
        try {
            trimmingProcessor.configure(AudioProcessor.AudioFormat(format))
        } catch (failure: AudioProcessor.UnhandledAudioFormatException) {
            throw AudioSink.ConfigurationException(
                "Encoder delay/padding cannot be applied to this PCM format.",
                format
            )
        }
        processorConfigured = true
    }

    private fun prepareStreamTiming(format: Format, inputPresentationTimeUs: Long) {
        var startTrimFrames = format.encoderDelay.coerceAtLeast(0)
        if (seekStartDetectionPending) {
            val mediaTimeUs = inputPresentationTimeUs - outputStreamOffsetUs
            startTrimFrames = if (mediaTimeUs <= SEEK_START_TOLERANCE_US) {
                format.encoderDelay.coerceAtLeast(0)
            } else {
                0
            }
            configureTrimmer(
                format,
                startTrimFrames,
                format.encoderPadding.coerceAtLeast(0)
            )
            trimmingProcessor.flush()
            seekStartDetectionPending = false
        }

        streamStartPresentationTimeUs = safeAdd(
            safeAdd(inputPresentationTimeUs, outputStreamOffsetUs),
            framesToDurationUs(startTrimFrames.toLong(), format.sampleRate)
        )
        streamOutputFrames = 0L
        streamStarted = true
    }

    private fun drainPendingConfiguration(): Boolean {
        if (pendingConfiguration == null) return true

        // Drain generated samples from the old stream before asking the
        // processor to finish and discard its held encoder-padding tail.
        if (!drainProcessorOutput()) return false

        if (!pendingConfigurationEndQueued) {
            trimmingProcessor.queueEndOfStream()
            pendingConfigurationEndQueued = true
        }
        if (!drainProcessorOutput()) return false
        if (!trimmingProcessor.isEnded()) return false

        return activatePendingConfiguration()
    }

    private fun activatePendingConfiguration(): Boolean {
        val next = pendingConfiguration ?: return true
        val previous = activeConfiguration
        val canReuseOutput = if (audioOutput != null && previous != null) {
            audioOutput!!.canReuseAudioOutput(
                previous.outputConfig,
                next.formatConfig,
                next.outputConfig
            )
        } else {
            false
        }

        if (audioOutput != null && !canReuseOutput) {
            if (hasPendingData()) return false
            releaseOutput()
        }

        activeConfiguration = next
        pendingConfiguration = null
        pendingConfigurationEndQueued = false
        trimmingProcessor.flush()
        processorConfigured = true
        resetStreamTiming()
        endOfStreamRequested = false
        endOfStreamHandled = false
        return true
    }

    private fun drainProcessorOutput(): Boolean {
        while (true) {
            if (!outputBuffer.hasRemaining()) {
                val nextOutput = trimmingProcessor.output
                if (!nextOutput.hasRemaining()) return true

                val configuration = activeConfiguration ?: return false
                val bytesPerFrame = bytesPerFrame(configuration.format)
                if (bytesPerFrame <= 0 || nextOutput.remaining() % bytesPerFrame != 0) {
                    throw AudioSink.WriteException(
                        AudioTrack.ERROR_BAD_VALUE,
                        configuration.format,
                        false
                    )
                }

                outputBuffer = nextOutput
                outputBufferFrames = nextOutput.remaining().toLong() / bytesPerFrame
                outputBufferPresentationTimeUs = safeAdd(
                    streamStartPresentationTimeUs,
                    framesToDurationUs(streamOutputFrames, configuration.format.sampleRate)
                )
                if (mediaTimeAnchorPending) {
                    val checkpoint = MediaPositionCheckpoint(
                        outputFramePosition = writtenFrames,
                        mediaTimeUs = outputBufferPresentationTimeUs
                    )
                    val previousCheckpoint = mediaPositionCheckpoints.peekLast()
                    if (previousCheckpoint != checkpoint) {
                        mediaPositionCheckpoints.addLast(checkpoint)
                    }
                    mediaTimeAnchorPending = false
                }
            }

            val output = ensureOutput()
            val configuration = activeConfiguration
                ?: throw AudioSink.WriteException(
                    AudioTrack.ERROR_INVALID_OPERATION,
                    EMPTY_FORMAT,
                    false
                )
            lastFeedTimeMs = System.currentTimeMillis()

            val fullyHandled = try {
                output.write(outputBuffer, 1, outputBufferPresentationTimeUs)
            } catch (failure: AudioOutput.WriteException) {
                throw AudioSink.WriteException(
                    failure.errorCode,
                    configuration.format,
                    failure.isRecoverable
                )
            }

            if (!fullyHandled) return false

            writtenFrames += outputBufferFrames
            streamOutputFrames += outputBufferFrames
            outputBuffer = AudioProcessor.EMPTY_BUFFER
            outputBufferFrames = 0L
            outputBufferPresentationTimeUs = C.TIME_UNSET
        }
    }

    private fun ensureOutput(): AudioOutput {
        audioOutput?.let { return it }
        val configuration = activeConfiguration
            ?: throw AudioSink.InitializationException(
                "No PCM format has been configured.",
                AudioTrack.STATE_UNINITIALIZED,
                EMPTY_FORMAT,
                false,
                null
            )

        val output = try {
            audioOutputProvider.getAudioOutput(configuration.outputConfig)
        } catch (failure: AudioOutputProvider.InitializationException) {
            throw AudioSink.InitializationException(
                "Unable to initialize the PCM AudioOutput.",
                AudioTrack.STATE_UNINITIALIZED,
                configuration.format,
                false,
                failure
            )
        }

        audioOutput = output
        audioOutputConfig = configuration.outputConfig
        AudioDiagnosticsStore.recordAudioOutputCreated(output)
        output.addListener(outputListener)
        output.setVolume(volume)
        output.setPlaybackParameters(playbackParameters)
        playerId?.let(output::setPlayerId)
        // Do not clear a provider-selected fallback device when ExoPlayer has
        // not supplied an explicit preference. The USB-aware provider may
        // have selected a connected DAC itself.
        preferredDevice?.let(output::setPreferredDevice)
        if (auxEffectInfo.effectId != AuxEffectInfo.NO_AUX_EFFECT_ID) {
            output.attachAuxEffect(auxEffectInfo.effectId)
            output.setAuxEffectSendLevel(auxEffectInfo.sendLevel)
        }
        if (playWhenReady) output.play()

        audioSinkListener?.onAudioTrackInitialized(
            AudioSink.AudioTrackConfig(
                configuration.outputConfig.encoding,
                configuration.outputConfig.sampleRate,
                configuration.outputConfig.channelMask,
                configuration.outputConfig.isTunneling,
                configuration.outputConfig.isOffload,
                configuration.outputConfig.bufferSize
            )
        )
        val sessionId = output.audioSessionId
        if (sessionId != C.AUDIO_SESSION_ID_UNSET) {
            audioSessionId = sessionId
            audioSinkListener?.onAudioSessionIdChanged(sessionId)
        }
        return output
    }

    private fun releaseOutput() {
        val output = audioOutput ?: return
        output.removeListener(outputListener)
        val config = audioOutputConfig
        output.release()
        AudioDiagnosticsStore.recordAudioOutputReleased()
        if (config != null) {
            audioSinkListener?.onAudioTrackReleased(
                AudioSink.AudioTrackConfig(
                    config.encoding,
                    config.sampleRate,
                    config.channelMask,
                    config.isTunneling,
                    config.isOffload,
                    config.bufferSize
                )
            )
        }
        audioOutput = null
        audioOutputConfig = null
        writtenFrames = 0L
        mediaPositionCheckpoints.clear()
        mediaTimeAnchorPending = true
    }

    private fun validateExactOutputFormat(
        format: Format,
        outputConfig: AudioOutputProvider.OutputConfig
    ) {
        val expectedChannelMask = expectedOutputChannelMask(format)
        if (outputConfig.isOffload ||
            outputConfig.isTunneling ||
            outputConfig.sampleRate != format.sampleRate ||
            outputConfig.encoding != format.pcmEncoding ||
            expectedChannelMask == null ||
            outputConfig.channelMask != expectedChannelMask
        ) {
            throw AudioSink.ConfigurationException(
                "Output configuration would require a mode or PCM format different from decoded input.",
                format
            )
        }
    }

    private fun audioOutputConfigMatches(
        format: Format,
        outputConfig: AudioOutputProvider.OutputConfig
    ): Boolean =
        !outputConfig.isOffload &&
            !outputConfig.isTunneling &&
            outputConfig.sampleRate == format.sampleRate &&
            outputConfig.encoding == format.pcmEncoding &&
            outputConfig.channelMask == expectedOutputChannelMask(format)

    private fun isDirectPcmFormat(format: Format): Boolean =
        !tunnelingEnabled &&
            format.sampleMimeType == MimeTypes.AUDIO_RAW &&
            Util.isEncodingLinearPcm(format.pcmEncoding) &&
            format.sampleRate > 0 &&
            format.channelCount > 0

    /**
     * Without a source channel mask, mono/stereo have conventional layouts.
     * For more channels, inventing a channel order would silently remap audio.
     */
    private fun expectedOutputChannelMask(format: Format): Int? =
        if (format.channelMask != Format.NO_VALUE) {
            format.channelMask
        } else {
            when (format.channelCount) {
                1 -> AudioFormat.CHANNEL_OUT_MONO
                2 -> AudioFormat.CHANNEL_OUT_STEREO
                else -> null
            }
        }

    private fun bytesPerFrame(format: Format): Int =
        runCatching { Util.getPcmFrameSize(format.pcmEncoding, format.channelCount) }
            .getOrDefault(0)

    private fun framesToDurationUs(frames: Long, sampleRate: Int): Long =
        if (sampleRate <= 0) 0L else frames * C.MICROS_PER_SECOND / sampleRate

    private fun resetStreamTiming() {
        streamStarted = false
        streamStartPresentationTimeUs = C.TIME_UNSET
        streamOutputFrames = 0L
        mediaTimeAnchorPending = true
        expectedNextInputPresentationTimeUs = C.TIME_UNSET
        timestampDiscontinuityDrainPending = false
        timestampDiscontinuityFormat = null
        activeInputPresentationTimeUs = C.TIME_UNSET
        activeInputFrameCount = 0L
    }

    private fun safeAdd(left: Long, right: Long): Long = when {
        right > 0 && left > Long.MAX_VALUE - right -> Long.MAX_VALUE
        right < 0 && left < Long.MIN_VALUE - right -> Long.MIN_VALUE
        else -> left + right
    }

    companion object {
        private const val MAX_TRIM_BUFFER_BYTES = 16L * 1024L * 1024L
        private const val SEEK_START_TOLERANCE_US = 2_000L
        private const val TIMESTAMP_DISCONTINUITY_TOLERANCE_US = 200_000L
        private val EMPTY_FORMAT = Format.Builder().build()
    }
}
