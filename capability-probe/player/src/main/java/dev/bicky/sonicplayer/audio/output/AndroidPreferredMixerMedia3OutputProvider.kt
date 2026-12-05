package dev.bicky.sonicplayer.audio.output

import android.annotation.TargetApi
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutput
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import androidx.media3.exoplayer.audio.AudioOutputProvider.FormatConfig
import androidx.media3.exoplayer.audio.AudioOutputProvider.OutputConfig
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Routes Media3's normal AudioTrack output to a selected USB sink and, when
 * Android reports an exact matching BIT_PERFECT mixer profile, requests that
 * mixer behavior for the created output.
 *
 * This provider is now used by Sonic's custom PCM sink, which bypasses
 * DefaultAudioSink's 20 ms startup volume ramp. Android AudioTrack/HAL/USB/DAC
 * processing is still not proven to preserve samples, so mixer preference
 * readback must never be presented as end-to-end bit-perfect verification.
 */
@OptIn(UnstableApi::class)
@TargetApi(34)
class AndroidPreferredMixerMedia3OutputProvider(
    context: Context,
    private val preferredUsbDeviceId: () -> Int?
) : ForwardingAudioOutputProvider(createDelegate(context)) {

    private val appContext = context.applicationContext
    private val audioManager = requireNotNull(
        appContext.getSystemService(AudioManager::class.java)
    ) { "AudioManager is unavailable." }

    override fun getFormatSupport(formatConfig: FormatConfig): AudioOutputProvider.FormatSupport {
        AudioDiagnosticsStore.recordDecodedFormat(formatConfig.format)
        return super.getFormatSupport(withPreferredUsbDevice(formatConfig))
    }

    override fun getOutputConfig(formatConfig: FormatConfig): OutputConfig {
        AudioDiagnosticsStore.recordDecodedFormat(formatConfig.format)
        return super.getOutputConfig(withPreferredUsbDevice(formatConfig))
    }

    override fun getAudioOutput(config: OutputConfig): AudioOutput {
        val device = connectedPreferredUsbDevice()
        if (device == null) {
            AudioDiagnosticsStore.recordOutputSelection(
                config = config,
                device = null,
                routingStatus = "No preferred USB target selected; Media3 AudioTrack default routing is used.",
                mixerStatus = "Not requested because no preferred USB target was selected."
            )
            return super.getAudioOutput(config).also {
                AudioDiagnosticsStore.recordAudioOutputCreated(it)
            }
        }

        val mixerProfiles = if (Build.VERSION.SDK_INT >= 34) {
            runCatching { audioManager.getSupportedMixerAttributes(device) }.getOrNull()
        } else {
            null
        }
        AudioDiagnosticsStore.recordMixerProfiles(device, mixerProfiles)

        val output = if (
            Build.VERSION.SDK_INT >= 34 &&
            !config.isOffload &&
            !config.isTunneling
        ) {
            createOutputWithPreferredMixer(config, device)
        } else {
            createOutputRoutedToUsb(
                config,
                device,
                mixerStatus = if (Build.VERSION.SDK_INT < 34) {
                    "Not available: Android preferred mixer attributes require API 34 or later."
                } else {
                    "Not requested for offload or tunneling output."
                }
            )
        }
        return output
    }

    private fun createOutputWithPreferredMixer(
        config: OutputConfig,
        device: AudioDeviceInfo
    ): AudioOutput {
        val attributes = config.audioAttributes.getPlatformAudioAttributes()
        val requestedFormat = runCatching {
            AudioFormat.Builder()
                .setSampleRate(config.sampleRate)
                .setChannelMask(config.channelMask)
                .setEncoding(config.encoding)
                .build()
        }.getOrNull() ?: return createOutputRoutedToUsb(
            config,
            device,
            mixerStatus = "Could not construct the requested Android AudioFormat; BIT_PERFECT profile matching was not attempted."
        )

        val supportedProfile = runCatching {
            audioManager.getSupportedMixerAttributes(device).firstOrNull { profile ->
                profile.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                    sameAudioFormat(profile.format, requestedFormat)
            }
        }.getOrNull() ?: return createOutputRoutedToUsb(
            config,
            device,
            mixerStatus = "No exact matching Android BIT_PERFECT mixer profile was reported for the requested PCM format."
        )

        val lease = PreferredMixerPreferenceLeases.acquire(
            audioManager = audioManager,
            attributes = attributes,
            device = device,
            requested = supportedProfile
        ) ?: return createOutputRoutedToUsb(
            config,
            device,
            mixerStatus = "A matching BIT_PERFECT profile was found, but set/readback was not confirmed or another active output held the preference lease."
        )

        val output = try {
            super.getAudioOutput(config).also { it.setPreferredDevice(device) }
        } catch (failure: Throwable) {
            lease.close()
            throw failure
        }

        AudioDiagnosticsStore.recordOutputSelection(
            config = config,
            device = device,
            routingStatus = "AudioTrack preferred USB route was requested; active route is queried from the live AudioTrack while it is playing.",
            mixerStatus = "Android AudioManager accepted the BIT_PERFECT preference and immediate getPreferredMixerAttributes() readback matched the requested profile. This is not USB-payload or DAC-side verification."
        )

        AudioDiagnosticsStore.recordAudioOutputCreated(output)

        return object : ForwardingAudioOutput(output) {
            private val released = AtomicBoolean(false)

            override fun release() {
                if (!released.compareAndSet(false, true)) return
                try {
                    super.release()
                } finally {
                    lease.close()
                    AudioDiagnosticsStore.recordAudioOutputReleased()
                }
            }
        }
    }

    private fun createOutputRoutedToUsb(
        config: OutputConfig,
        device: AudioDeviceInfo,
        mixerStatus: String
    ): AudioOutput = super.getAudioOutput(config).also {
        it.setPreferredDevice(device)
        AudioDiagnosticsStore.recordOutputSelection(
            config = config,
            device = device,
            routingStatus = "AudioTrack preferred USB route was requested; active route is queried from the live AudioTrack while it is playing.",
            mixerStatus = mixerStatus
        )
        AudioDiagnosticsStore.recordAudioOutputCreated(it)
    }

    private fun withPreferredUsbDevice(config: FormatConfig): FormatConfig {
        val device = config.preferredDevice ?: connectedPreferredUsbDevice() ?: return config
        return config.buildUpon().setPreferredDevice(device).build()
    }

    private fun connectedPreferredUsbDevice(): AudioDeviceInfo? {
        val requestedId = preferredUsbDeviceId() ?: return null
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.id == requestedId && it.isSink && it.isUsbAudioDevice() }
    }

    private fun AudioDeviceInfo.isUsbAudioDevice(): Boolean =
        type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_ACCESSORY

    private fun sameAudioFormat(left: AudioFormat, right: AudioFormat): Boolean =
        left.sampleRate == right.sampleRate &&
            left.encoding == right.encoding &&
            left.channelMask == right.channelMask

    private class PreferredMixerPreferenceLeases {
        companion object {
            private val activeDeviceIds = mutableSetOf<Int>()
            private val blockedDeviceIds = mutableSetOf<Int>()

            @Synchronized
            fun acquire(
                audioManager: AudioManager,
                attributes: android.media.AudioAttributes,
                device: AudioDeviceInfo,
                requested: AudioMixerAttributes
            ): AutoCloseable? {
                if (device.id in activeDeviceIds || device.id in blockedDeviceIds) return null

                val previous = runCatching {
                    audioManager.getPreferredMixerAttributes(attributes, device)
                }.getOrNull()

                val applied = runCatching {
                    audioManager.setPreferredMixerAttributes(attributes, device, requested)
                }.getOrDefault(false)

                val reported = runCatching {
                    audioManager.getPreferredMixerAttributes(attributes, device)
                }.getOrNull()

                if (!applied || reported != requested) {
                    val restored = restore(audioManager, attributes, device, previous, requested)
                    if (!restored) blockedDeviceIds += device.id
                    return null
                }

                activeDeviceIds += device.id
                val closed = AtomicBoolean(false)
                return AutoCloseable {
                    if (!closed.compareAndSet(false, true)) return@AutoCloseable
                    synchronized(this) {
                        val restored = restore(
                            audioManager = audioManager,
                            attributes = attributes,
                            device = device,
                            previous = previous,
                            requested = requested
                        )
                        if (restored) {
                            activeDeviceIds -= device.id
                        } else {
                            // Do not let a new session overwrite a mixer state we failed to restore.
                            blockedDeviceIds += device.id
                            activeDeviceIds -= device.id
                        }
                    }
                }
            }

            private fun restore(
                audioManager: AudioManager,
                attributes: android.media.AudioAttributes,
                device: AudioDeviceInfo,
                previous: AudioMixerAttributes?,
                requested: AudioMixerAttributes
            ): Boolean {
                val current = runCatching {
                    audioManager.getPreferredMixerAttributes(attributes, device)
                }.getOrNull()

                // If another component changed the preference, do not overwrite that newer state.
                if (current != requested) return true

                return if (previous == null) {
                    val cleared = runCatching {
                        audioManager.clearPreferredMixerAttributes(attributes, device)
                    }.getOrDefault(false)
                    cleared || runCatching {
                        audioManager.getPreferredMixerAttributes(attributes, device) == null
                    }.getOrDefault(false)
                } else {
                    val restored = runCatching {
                        audioManager.setPreferredMixerAttributes(attributes, device, previous)
                    }.getOrDefault(false)
                    restored && runCatching {
                        audioManager.getPreferredMixerAttributes(attributes, device) == previous
                    }.getOrDefault(false)
                }
            }
        }
    }

    companion object {
        private fun createDelegate(context: Context): AudioTrackAudioOutputProvider =
            AudioTrackAudioOutputProvider.Builder(context.applicationContext).build()
    }
}
