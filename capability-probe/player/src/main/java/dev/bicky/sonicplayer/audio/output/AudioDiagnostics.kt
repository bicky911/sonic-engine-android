package dev.bicky.sonicplayer.audio.output

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioMixerAttributes
import android.media.AudioTrack
import android.os.Build
import androidx.media3.common.Format
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutput
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Point-in-time observations exposed by the app and Android APIs.
 *
 * These values describe requests and API readbacks, not a verified physical
 * route or proof that PCM samples reach a DAC unchanged.
 */
data class AudioDiagnosticsSnapshot(
    val capturedAtMs: Long,
    val device: String,
    val androidVersion: String,
    val preferredUsbDevice: String = "Not evaluated",
    val usbDiscovery: String = "Waiting for playback service",
    val sourcePcmFormat: String = "No decoded PCM format observed yet",
    val configuredOutput: String = "No AudioOutput configuration observed yet",
    val runtimeOutput: String = "No AudioOutput has been created yet",
    val routingRequest: String = "No routing request observed yet",
    val activeRoute: String =
        "Waiting for AudioTrack to enter PLAYSTATE_PLAYING so Android can report its active route",
    val mixerPreference: String = "Not evaluated",
    val supportedMixerProfiles: String = "Not evaluated",
    val appSoftwareVolume: Float = 0.08f,
    val playbackStatus: String = "Not evaluated",
    val processingInventory: String =
        "INCOMPLETE — downstream Android/HAL/USB/DAC processing is not fully inspectable"
)

object AudioDiagnosticsStore {
    @Volatile
    private var liveAudioTrack: WeakReference<AudioTrack>? = null

    @Volatile
    private var current = AudioDiagnosticsSnapshot(
        capturedAtMs = System.currentTimeMillis(),
        device = listOfNotNull(
            Build.MANUFACTURER?.takeIf { it.isNotBlank() },
            Build.MODEL?.takeIf { it.isNotBlank() }
        ).joinToString(" ").ifBlank { "Unknown Android device" },
        androidVersion = "${Build.VERSION.RELEASE ?: "unknown"} (API ${Build.VERSION.SDK_INT})"
    )

    val snapshot: AudioDiagnosticsSnapshot
        get() {
            val base = current
            val track = liveAudioTrack?.get() ?: return base
            return base.copy(
                activeRoute = describeActiveRoute(track),
                runtimeOutput = describeRuntimeTrack(track, base.runtimeOutput)
            )
        }

    @Synchronized
    private fun update(transform: (AudioDiagnosticsSnapshot) -> AudioDiagnosticsSnapshot) {
        current = transform(current).copy(capturedAtMs = System.currentTimeMillis())
    }

    fun recordUsbSelection(device: AudioDeviceInfo?, note: String) {
        update { previous ->
            previous.copy(
                preferredUsbDevice = device?.let(::describeDevice) ?: "No USB audio output selected",
                usbDiscovery = note
            )
        }
    }

    fun recordDecodedFormat(format: Format) {
        val channelMask = if (format.channelMask != Format.NO_VALUE) {
            channelMaskName(format.channelMask)
        } else {
            "not supplied by decoder"
        }
        val sampleRate = format.sampleRate.takeIf { it > 0 }?.let { "$it Hz" } ?: "unknown sample rate"
        val channels = format.channelCount.takeIf { it > 0 }?.let { "$it ch" } ?: "unknown channels"

        update {
            it.copy(
                sourcePcmFormat = listOf(
                    sampleRate,
                    channels,
                    encodingName(format.pcmEncoding),
                    "layout: $channelMask",
                    "encoder delay/padding: ${format.encoderDelay}/${format.encoderPadding} frames"
                ).joinToString(" · ")
            )
        }
    }

    fun recordOutputSelection(
        config: AudioOutputProvider.OutputConfig,
        device: AudioDeviceInfo?,
        routingStatus: String,
        mixerStatus: String
    ) {
        update {
            it.copy(
                preferredUsbDevice = device?.let(::describeDevice)
                    ?: "No preferred USB target for this AudioOutput",
                configuredOutput = outputConfigDescription(config),
                routingRequest = routingStatus,
                mixerPreference = mixerStatus
            )
        }
    }

    fun recordMixerProfiles(device: AudioDeviceInfo, profiles: List<AudioMixerAttributes>?) {
        val summary = profiles.orEmpty().joinToString("; ") { profile ->
            val behavior = if (
                profile.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
            ) "BIT_PERFECT" else "DEFAULT"
            val format = profile.format
            "$behavior ${format.sampleRate} Hz / ${encodingName(format.encoding)} / ${channelMaskName(format.channelMask)}"
        }.ifBlank { "No mixer profiles returned by Android for this USB device." }
        update {
            it.copy(
                preferredUsbDevice = describeDevice(device),
                supportedMixerProfiles = summary
            )
        }
    }

    fun recordAudioOutputCreated(output: AudioOutput) {
        val track = (output as? AudioTrackAudioOutput)?.audioTrack
        if (track != null) liveAudioTrack = WeakReference(track)
        update {
            it.copy(
                runtimeOutput = buildString {
                    append("AudioOutput reports ")
                    append(output.sampleRate)
                    append(" Hz; buffer ")
                    append(output.bufferSizeInFrames)
                    append(" frames; session ID ")
                    append(output.audioSessionId)
                    append("; offload=")
                    append(output.isOffloadedPlayback)
                    append("; speed=")
                    append(output.playbackParameters.speed)
                    append("x")
                    if (track != null) append("; ").append(describeRuntimeTrack(track, ""))
                },
                activeRoute = track?.let(::describeActiveRoute) ?: it.activeRoute
            )
        }
    }

    fun recordPlaybackStatus(state: String, playWhenReady: Boolean, isPlaying: Boolean, error: String?) {
        update {
            it.copy(
                playbackStatus = buildString {
                    append(state)
                    append("; playWhenReady=")
                    append(playWhenReady)
                    append("; isPlaying=")
                    append(isPlaying)
                    if (!error.isNullOrBlank()) append("; error=").append(error)
                }
            )
        }
    }

    private fun describeRuntimeTrack(track: AudioTrack, fallback: String): String = runCatching {
        val effective = track.bufferSizeInFrames
        val capacity = if (Build.VERSION.SDK_INT >= 24) track.bufferCapacityInFrames else -1
        val threshold = if (Build.VERSION.SDK_INT >= 31) track.startThresholdInFrames else -1
        val underruns = if (Build.VERSION.SDK_INT >= 24) track.underrunCount else -1
        "AudioTrack effective buffer=${effective} frames" +
            (if (capacity >= 0) ", capacity=${capacity} frames" else "") +
            (if (threshold >= 0) ", start threshold=${threshold} frames" else "") +
            (if (underruns >= 0) ", underruns=${underruns}" else "") +
            ", playState=${track.playState}, state=${track.state}"
    }.getOrDefault(fallback)

    private fun describeActiveRoute(track: AudioTrack): String = runCatching {
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
            return@runCatching "NOT CURRENTLY QUERYABLE — AudioTrack is not playing; route queries are valid during playback."
        }
        val devices = if (Build.VERSION.SDK_INT >= 36) {
            track.routedDevices
        } else {
            listOfNotNull(track.routedDevice)
        }
        devices.joinToString(", ") { describeDevice(it) }
            .ifBlank { "NO ROUTED DEVICE REPORTED while AudioTrack is playing" }
    }.getOrElse { "ROUTE QUERY FAILED — ${it.javaClass.simpleName}: ${it.message}" }

    fun recordRoutingRequest(device: AudioDeviceInfo?) {
        update {
            it.copy(
                routingRequest = if (device == null) {
                    "The player cleared its preferred-device request; Android selects the route"
                } else {
                    "AudioOutput.setPreferredDevice() was called for ${describeDevice(device)}. This is a routing request, not active-route confirmation."
                }
            )
        }
    }

    fun recordPlayerVolume(volume: Float) {
        update { it.copy(appSoftwareVolume = volume.coerceIn(0f, 0.5f)) }
    }

    fun recordAudioOutputReleased() {
        liveAudioTrack = null
        update {
            it.copy(
                runtimeOutput = "AudioOutput released; no live output instance",
                activeRoute = "No active AudioTrack"
            )
        }
    }

    private fun describeDevice(device: AudioDeviceInfo): String =
        "${device.productName} (id=${device.id}, ${deviceTypeName(device.type)})"

    private fun outputConfigDescription(config: AudioOutputProvider.OutputConfig): String =
        "${config.sampleRate} Hz · ${encodingName(config.encoding)} · " +
            "${channelMaskName(config.channelMask)} · buffer=${config.bufferSize} bytes · " +
            "offload=${config.isOffload} · tunneling=${config.isTunneling}"

    private fun deviceTypeName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB device"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB accessory"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "built-in speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "earpiece"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired headphones"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired headset"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
        else -> "device type $type"
    }

    private fun encodingName(encoding: Int): String = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> "PCM 8-bit"
        AudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24-bit packed"
        AudioFormat.ENCODING_PCM_32BIT -> "PCM 32-bit"
        AudioFormat.ENCODING_PCM_FLOAT -> "PCM float 32-bit"
        else -> "encoding=$encoding"
    }

    private fun channelMaskName(mask: Int): String = when (mask) {
        AudioFormat.CHANNEL_OUT_MONO -> "mono"
        AudioFormat.CHANNEL_OUT_STEREO -> "stereo"
        AudioFormat.CHANNEL_OUT_QUAD -> "quad"
        AudioFormat.CHANNEL_OUT_5POINT1 -> "5.1"
        AudioFormat.CHANNEL_OUT_6POINT1 -> "6.1"
        AudioFormat.CHANNEL_OUT_7POINT1_SURROUND -> "7.1"
        else -> "channel mask 0x${mask.toString(16)}"
    }
}

object AudioDiagnosticsFormatter {
    fun format(snapshot: AudioDiagnosticsSnapshot): String = buildString {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
            .format(Date(snapshot.capturedAtMs))

        appendLine("SONIC — AUDIO DIAGNOSTIC REPORT")
        appendLine("Captured: $timestamp")
        appendLine("Device: ${snapshot.device}")
        appendLine("Android: ${snapshot.androidVersion}")
        appendLine()
        appendLine("USB / OUTPUT DEVICE")
        appendLine("Preferred target: ${snapshot.preferredUsbDevice}")
        appendLine("Discovery: ${snapshot.usbDiscovery}")
        appendLine("Routing request: ${snapshot.routingRequest}")
        appendLine("Active routed device: ${snapshot.activeRoute}")
        appendLine()
        appendLine("PCM / AUDIO OUTPUT")
        appendLine("Decoded PCM: ${snapshot.sourcePcmFormat}")
        appendLine("Configured output: ${snapshot.configuredOutput}")
        appendLine("Runtime output: ${snapshot.runtimeOutput}")
        appendLine()
        appendLine("ANDROID MIXER")
        appendLine(snapshot.mixerPreference)
        appendLine("USB MIXER PROFILES")
        appendLine(snapshot.supportedMixerProfiles)
        appendLine("App software gain: ${(snapshot.appSoftwareVolume * 100f).toInt()}% (temporary test limit 50%)")
        appendLine("Playback state: ${snapshot.playbackStatus}")
        appendLine()
        appendLine("PROCESSING INVENTORY")
        appendLine(snapshot.processingInventory)
        appendLine()
        appendLine("BIT-PERFECT STATUS: NOT VERIFIED")
        appendLine(
            "A matching format or Android mixer-preference readback does not prove " +
                "USB payload identity or unchanged samples at the DAC."
        )
    }
}
