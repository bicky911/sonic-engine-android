package dev.bicky.sonicplayer.audio.output

import android.annotation.TargetApi
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioTrack
import android.os.Build
import dev.bicky.sonicplayer.audio.pcm.PcmBuffer
import dev.bicky.sonicplayer.audio.pcm.PcmFormat
import java.nio.ByteBuffer

/**
 * Uses Android's API 34+ preferred mixer attributes for a connected USB sink.
 *
 * This is not a USB host transport. Android retains USB ownership and system
 * routing. BIT_PERFECT is advertised only when the framework says that profile
 * is supported, and reported as active only after the session confirms the
 * preference and the AudioTrack's routed device.
 */
@TargetApi(34)
class AndroidPreferredMixerOutputBackend(
    context: Context,
    private val requestedDevice: AudioDeviceInfo
) : AudioOutputBackend {
    private val appContext = context.applicationContext
    private val audioManager = requireNotNull(
        appContext.getSystemService(AudioManager::class.java)
    ) { "AudioManager is unavailable." }

    override val backendId: String = "android-preferred-mixer-usb-${requestedDevice.id}"
    override val backendType: OutputBackendType = OutputBackendType.ANDROID_PREFERRED_MIXER

    private val routeId: String = "android-usb-device-${requestedDevice.id}"

    override fun queryCapabilities(): OutputBackendCapabilities {
        if (Build.VERSION.SDK_INT < 34) {
            return unavailable(OutputBackendAvailability.UNSUPPORTED, "Preferred mixer attributes require Android 14 / API 34.")
        }

        val device = findConnectedUsbSink()
            ?: return unavailable(OutputBackendAvailability.DISCONNECTED, "The selected USB output is no longer connected.")

        return try {
            val mixerAttributes = audioManager.getSupportedMixerAttributes(device)
            val profiles = mixerAttributes.mapNotNull { mixer ->
                val pcmFormat = AndroidPcmFormatMapper.fromAndroidAudioFormat(mixer.format)
                    ?: return@mapNotNull null
                val guarantee = when (mixer.mixerBehavior) {
                    AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT ->
                        OutputSamplePathGuarantee.ANDROID_BIT_PERFECT_MIXER_SUPPORTED
                    AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT ->
                        OutputSamplePathGuarantee.PLATFORM_MANAGED
                    else -> return@mapNotNull null
                }
                val behaviorName = if (
                    guarantee == OutputSamplePathGuarantee.ANDROID_BIT_PERFECT_MIXER_SUPPORTED
                ) "BIT_PERFECT" else "DEFAULT"

                SupportedPcmProfile(
                    format = pcmFormat,
                    clockingMode = OutputClockingMode.UNKNOWN,
                    evidence = listOf(
                        CapabilityEvidence(
                            source = CapabilityEvidenceSource.ANDROID_API,
                            level = CapabilityEvidenceLevel.OBSERVED,
                            description = "AudioManager reports this USB mixer profile with $behaviorName behavior."
                        )
                    ),
                    samplePathGuarantee = guarantee
                )
            }.sortedBy {
                if (it.samplePathGuarantee == OutputSamplePathGuarantee.ANDROID_BIT_PERFECT_MIXER_SUPPORTED) 0 else 1
            }

            if (profiles.isEmpty()) {
                unavailable(
                    OutputBackendAvailability.UNSUPPORTED,
                    "Android reported no supported mono/stereo PCM mixer profiles for this USB sink."
                )
            } else {
                OutputBackendCapabilities(
                    backendId = backendId,
                    backendType = backendType,
                    availability = OutputBackendAvailability.AVAILABLE,
                    supportedProfiles = profiles,
                    evidence = listOf(
                        CapabilityEvidence(
                            source = CapabilityEvidenceSource.ANDROID_API,
                            level = CapabilityEvidenceLevel.OBSERVED,
                            description = "AudioManager reports the selected USB sink as connected."
                        )
                    ),
                    routeId = routeId
                )
            }
        } catch (security: SecurityException) {
            unavailable(OutputBackendAvailability.PERMISSION_REQUIRED, security.message ?: "Audio settings permission is required.")
        } catch (failure: RuntimeException) {
            unavailable(OutputBackendAvailability.ERROR, failure.message ?: "Android mixer capability query failed.")
        }
    }

    override fun open(plan: OutputPlan): AudioOutputSession {
        check(Build.VERSION.SDK_INT >= 34) {
            "Preferred mixer attributes require Android 14 / API 34."
        }
        require(plan.backendId == backendId && plan.backendType == backendType) {
            "The output plan belongs to a different backend."
        }
        require(plan.routeId == routeId) {
            "The output plan refers to a different USB route."
        }

        val device = findConnectedUsbSink()
            ?: throw IllegalStateException("The selected USB output is no longer connected.")

        val expectedBehavior = when (plan.samplePathGuarantee) {
            OutputSamplePathGuarantee.ANDROID_BIT_PERFECT_MIXER_SUPPORTED ->
                AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
            OutputSamplePathGuarantee.PLATFORM_MANAGED ->
                AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT
            else -> throw IllegalArgumentException(
                "The selected plan is not an Android preferred-mixer profile."
            )
        }

        val mixer = audioManager.getSupportedMixerAttributes(device).firstOrNull {
            it.mixerBehavior == expectedBehavior &&
                AndroidPcmFormatMapper.fromAndroidAudioFormat(it.format) == plan.negotiatedFormat
        } ?: throw IllegalStateException(
            "The selected mixer profile is no longer supported by this USB sink."
        )

        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        check(ActiveUsbMixerRegistry.acquire(device.id)) {
            "An Android preferred-mixer session already owns this USB sink in this process."
        }

        var previousPreference: AudioMixerAttributes? = null
        var previousPreferenceRead = false
        var preferenceApplied = false
        var track: AudioTrack? = null
        try {
            previousPreference = audioManager.getPreferredMixerAttributes(attributes, device)
            previousPreferenceRead = true
            preferenceApplied = audioManager.setPreferredMixerAttributes(attributes, device, mixer)
            check(preferenceApplied) {
                "Android refused the preferred mixer attributes for this USB sink."
            }

            val reported = audioManager.getPreferredMixerAttributes(attributes, device)
            check(
                reported != null &&
                    reported.mixerBehavior == expectedBehavior &&
                    reported.format == mixer.format
            ) {
                "Android did not report the requested preferred mixer attributes after setting them."
            }

            track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(mixer.format)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            check(track.state == AudioTrack.STATE_INITIALIZED) {
                "AudioTrack failed to initialize for the selected USB mixer profile."
            }
            check(track.setPreferredDevice(device)) {
                "AudioTrack refused the selected USB output device."
            }

            return AndroidPreferredMixerSession(
                audioManager = audioManager,
                audioAttributes = attributes,
                device = device,
                mixerAttributes = mixer,
                previousMixerAttributes = previousPreference,
                plan = plan,
                track = track
            )
        } catch (failure: Throwable) {
            runCatching { track?.release() }.onFailure(failure::addSuppressed)
            var restored = !preferenceApplied
            if (preferenceApplied && previousPreferenceRead) {
                restored = runCatching {
                    restorePreferredMixerOrConfirm(attributes, device, previousPreference)
                }.onFailure(failure::addSuppressed).getOrDefault(false)
                if (!restored) {
                    failure.addSuppressed(
                        IllegalStateException(
                            "The previous preferred mixer state could not be restored; this process will block another session on this USB route."
                        )
                    )
                }
            }
            if (restored) ActiveUsbMixerRegistry.release(device.id)
            throw failure
        }
    }

    private fun findConnectedUsbSink(): AudioDeviceInfo? {
        if (!requestedDevice.isSink || !requestedDevice.isUsbAudioDevice()) return null
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.id == requestedDevice.id && it.isSink && it.isUsbAudioDevice() }
    }

    private fun AudioDeviceInfo.isUsbAudioDevice(): Boolean =
        type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_ACCESSORY

    private fun unavailable(
        availability: OutputBackendAvailability,
        reason: String
    ) = OutputBackendCapabilities(
        backendId = backendId,
        backendType = backendType,
        availability = availability,
        routeId = routeId,
        unavailableReason = reason
    )

    private fun restorePreferredMixerOrConfirm(
        attributes: AudioAttributes,
        device: AudioDeviceInfo,
        previous: AudioMixerAttributes?
    ): Boolean {
        return if (previous == null) {
            val removed = audioManager.clearPreferredMixerAttributes(attributes, device)
            removed || audioManager.getPreferredMixerAttributes(attributes, device) == null
        } else {
            val restored = audioManager.setPreferredMixerAttributes(attributes, device, previous)
            val reported = audioManager.getPreferredMixerAttributes(attributes, device)
            restored && reported?.mixerBehavior == previous.mixerBehavior &&
                reported.format == previous.format
        }
    }
}

private object ActiveUsbMixerRegistry {
    private val activeDeviceIds = mutableSetOf<Int>()

    @Synchronized
    fun acquire(deviceId: Int): Boolean = activeDeviceIds.add(deviceId)

    @Synchronized
    fun release(deviceId: Int) {
        activeDeviceIds.remove(deviceId)
    }
}

@TargetApi(34)
private class AndroidPreferredMixerSession(
    private val audioManager: AudioManager,
    private val audioAttributes: AudioAttributes,
    private val device: AudioDeviceInfo,
    private val mixerAttributes: AudioMixerAttributes,
    private val previousMixerAttributes: AudioMixerAttributes?,
    private val plan: OutputPlan,
    private val track: AudioTrack
) : AudioOutputSession {
    override val activeFormat: PcmFormat = plan.negotiatedFormat

    private var started = false
    private var trackReleased = false
    private var preferenceRestored = false
    private var closed = false
    private var directScratch: ByteBuffer? = null

    override val fidelityEvidence: List<FidelityVerificationEvidence>
        @Synchronized get() = buildList {
            if (
                started &&
                !closed &&
                plan.samplePathGuarantee == OutputSamplePathGuarantee.ANDROID_BIT_PERFECT_MIXER_SUPPORTED &&
                isRoutedToSelectedDevice() &&
                isPreferredBitPerfectMixerStillReported()
            ) {
                add(
                    FidelityVerificationEvidence(
                        stage = FidelityVerificationStage.ANDROID_BIT_PERFECT_MIXER_REPORTED,
                        method = FidelityVerificationMethod.ANDROID_PREFERRED_MIXER_REPORT,
                        evidence = CapabilityEvidence(
                            source = CapabilityEvidenceSource.ANDROID_API,
                            level = CapabilityEvidenceLevel.OBSERVED,
                            description = "AudioManager reports the active USB preferred mixer as BIT_PERFECT and AudioTrack reports the selected USB route."
                        ),
                        scope = "Android API 34+; device type ${device.type}; route id ${device.id}; ${activeFormat.sampleRateHz}Hz/${activeFormat.validBitsPerSample}-in-${activeFormat.containerBitsPerSample}/${activeFormat.channelCount}ch"
                    )
                )
            }
        }

    @Synchronized
    override fun start() {
        check(!closed) { "The output session is closed." }
        if (started) return
        track.play()
        started = true
    }

    @Synchronized
    override fun write(buffer: PcmBuffer): OutputWriteResult {
        if (closed) return OutputWriteResult.Failed("SESSION_CLOSED", "The output session is closed.")
        if (!started) return OutputWriteResult.Failed("SESSION_NOT_STARTED", "Start the output session before writing PCM.")
        if (buffer.format != activeFormat) {
            return OutputWriteResult.Failed("FORMAT_MISMATCH", "The PCM buffer does not match the active output format.")
        }

        return try {
            val source = buffer.dataForRead()
            val byteCount = source.remaining()
            val staging = obtainDirectBuffer(byteCount)
            staging.clear()
            staging.put(source)
            staging.flip()

            val written = track.write(staging, byteCount, AudioTrack.WRITE_BLOCKING)
            when {
                written < 0 -> OutputWriteResult.Failed(
                    "AUDIO_TRACK_WRITE_$written",
                    "AudioTrack rejected the PCM write."
                )
                written == 0 -> OutputWriteResult.WouldBlock
                written % activeFormat.bytesPerFrame != 0 -> OutputWriteResult.Failed(
                    "UNALIGNED_PARTIAL_WRITE",
                    "AudioTrack returned a byte count that is not aligned to PCM frames."
                )
                else -> OutputWriteResult.Accepted(written / activeFormat.bytesPerFrame)
            }
        } catch (failure: RuntimeException) {
            OutputWriteResult.Failed(
                "AUDIO_TRACK_WRITE_EXCEPTION",
                failure.message ?: "AudioTrack PCM write failed."
            )
        }
    }

    @Synchronized
    override fun stop() {
        if (closed || trackReleased) return
        if (track.playState != AudioTrack.PLAYSTATE_STOPPED) {
            track.stop()
        }
        started = false
    }

    @Synchronized
    override fun close() {
        if (closed) return

        if (!trackReleased) {
            runCatching {
                if (track.playState != AudioTrack.PLAYSTATE_STOPPED) track.stop()
            }
            track.release()
            trackReleased = true
            started = false
        }

        if (!preferenceRestored) {
            preferenceRestored = restorePreferredMixerOrConfirm()
            check(preferenceRestored) {
                "Android did not confirm restoration of the previous preferred mixer attributes."
            }
        }

        closed = true
        ActiveUsbMixerRegistry.release(device.id)
    }

    private fun obtainDirectBuffer(minimumCapacity: Int): ByteBuffer {
        var current = directScratch
        if (current == null || current.capacity() < minimumCapacity) {
            current = ByteBuffer.allocateDirect(minimumCapacity)
            directScratch = current
        }
        return current
    }

    private fun isRoutedToSelectedDevice(): Boolean {
        return if (Build.VERSION.SDK_INT >= 36) {
            track.routedDevices.any { it.id == device.id }
        } else {
            track.routedDevice?.id == device.id
        }
    }

    private fun isPreferredBitPerfectMixerStillReported(): Boolean {
        val current = audioManager.getPreferredMixerAttributes(audioAttributes, device)
            ?: return false
        return current.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
            current.format == mixerAttributes.format
    }

    private fun restorePreferredMixerOrConfirm(): Boolean {
        return if (previousMixerAttributes == null) {
            val removed = audioManager.clearPreferredMixerAttributes(audioAttributes, device)
            removed || audioManager.getPreferredMixerAttributes(audioAttributes, device) == null
        } else {
            val restored = audioManager.setPreferredMixerAttributes(
                audioAttributes,
                device,
                previousMixerAttributes
            )
            val reported = audioManager.getPreferredMixerAttributes(audioAttributes, device)
            restored && reported?.mixerBehavior == previousMixerAttributes.mixerBehavior &&
                reported.format == previousMixerAttributes.format
        }
    }
}
