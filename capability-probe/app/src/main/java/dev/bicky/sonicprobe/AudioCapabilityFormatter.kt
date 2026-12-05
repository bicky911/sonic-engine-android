package dev.bicky.sonicprobe

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioMixerAttributes
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

fun mixerBehaviorLabel(value: Int): String = when (value) {
    AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT -> "DEFAULT"
    AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT -> "BIT_PERFECT"
    else -> "UNKNOWN ($value)"
}

fun isUsbAudioOutputType(type: Int): Boolean = when (type) {
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_ACCESSORY -> true
    else -> false
}

fun formatAudioEncoding(value: Int): String {
    val label = when (value) {
        AudioFormat.ENCODING_DEFAULT -> "DEFAULT"
        AudioFormat.ENCODING_PCM_8BIT -> "PCM 8-bit"
        AudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"
        AudioFormat.ENCODING_PCM_FLOAT -> "PCM float"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24-bit packed"
        AudioFormat.ENCODING_PCM_32BIT -> "PCM 32-bit"
        else -> null
    }
    return label?.let { "${it} (${value})" } ?: "Unknown encoding (${value})"
}

fun formatCapabilityReport(
    snapshot: CapabilitySnapshot,
    requestResult: PreferenceProbeResult? = null,
    usbInspection: UsbDeviceInspectionReport? = null
): String {
    val timestamp = DateTimeFormatter.ISO_INSTANT
        .withZone(ZoneOffset.UTC)
        .format(Instant.ofEpochMilli(snapshot.capturedAtEpochMillis))
    return buildString {
        appendLine("SONIC PROBE — ANDROID USB AUDIO CAPABILITY REPORT")
        appendLine("Captured: ${timestamp}")
        appendLine("Manufacturer: ${snapshot.manufacturer}")
        appendLine("Model: ${snapshot.model}")
        appendLine("Android: ${snapshot.androidRelease} (API ${snapshot.apiLevel})")
        appendLine("Build: ${snapshot.buildDisplay}")
        appendLine()

        if (snapshot.mediaRouteLookupAvailable) {
            appendLine("Media route lookup: available")
            appendLine("Media route query: ${snapshot.mediaRouteQueryStatus}")
            val routeIds = if (
                snapshot.mediaRouteQueryStatus.startsWith("ERROR") ||
                snapshot.mediaRouteQueryStatus.startsWith("INCONCLUSIVE")
            ) {
                "not available (route query inconclusive)"
            } else {
                snapshot.mediaRouteDeviceIds.joinToString()
            }
            appendLine("Media route device IDs: $routeIds")
        } else {
            appendLine("Media route lookup: unavailable (requires API 33+)")
        }
        appendLine()

        if (snapshot.outputs.isEmpty()) {
            appendLine("Connected outputs: none returned")
        } else {
            appendLine("CONNECTED OUTPUTS")
            snapshot.outputs.forEachIndexed { index, output ->
                val routeLabel = when {
                    !snapshot.mediaRouteLookupAvailable -> "unavailable (requires API 33+)"
                    snapshot.mediaRouteQueryStatus.startsWith("ERROR") ||
                        snapshot.mediaRouteQueryStatus.startsWith("INCONCLUSIVE") -> "unknown (query inconclusive)"
                    output.mediaRoute == true -> "yes"
                    output.mediaRoute == false -> "no"
                    else -> "unknown"
                }
                appendLine()
                appendLine("Output ${index + 1}: ${output.name}")
                appendLine("  Android device ID: ${output.id}")
                appendLine("  Android type: ${output.type}")
                appendLine("  USB audio output: ${if (isUsbAudioOutputType(output.type)) "yes" else "no"}")
                appendLine("  Media route for USAGE_MEDIA: $routeLabel")
                appendLine("  Sample rates: ${formatCapabilityValues(output.sampleRates, output.sampleRatesArbitrary) { "${it} Hz" }}")
                appendLine("  Encodings: ${formatCapabilityValues(output.encodings, output.encodingsArbitrary, ::formatAudioEncoding)}")
                appendLine("  Channel counts: ${formatCapabilityValues(output.channelCounts, output.channelCountsArbitrary)}")
                appendLine("  Channel masks: ${formatCapabilityValues(output.channelMasks, output.channelMasksArbitrary, ::formatMask)}")
                appendLine("  Channel index masks: ${formatCapabilityValues(output.channelIndexMasks, output.channelIndexMasksArbitrary, ::formatMask)}")
                appendLine("  Mixer profile query: ${output.mixerQueryStatus}")
                output.mixerProfiles.forEach { profile ->
                    appendLine("    Profile ${profile.index}:")
                    appendLine("      Sample rate: ${profile.sampleRate} Hz")
                    appendLine("      Encoding: ${formatAudioEncoding(profile.encoding)}")
                    appendLine("      Channel mask: ${formatMask(profile.channelMask)}")
                    appendLine("      Channel index mask: ${formatMask(profile.channelIndexMask)}")
                    appendLine("      Mixer behavior: ${mixerBehaviorLabel(profile.behavior)}")
                }
            }
        }

        if (requestResult != null) {
            appendLine()
            appendLine("PREFERRED MIXER REQUEST CHECK")
            appendLine("Device ID: ${requestResult.deviceId}")
            appendLine("Profile index: ${requestResult.profileIndex}")
            appendLine("Request accepted: ${requestResult.requestAccepted?.toString() ?: "not attempted"}")
            appendLine("Read-back matched: ${requestResult.readBackMatched?.toString() ?: "not available"}")
            appendLine("Preference cleared: ${requestResult.cleared?.toString() ?: "not attempted"}")
            appendLine("Result: ${requestResult.message}")
        }

        appendLine()
        appendLine("VERIFICATION LIMITS")
        appendLine("Active stream: NOT TESTED")
        appendLine("Bit-perfect sample verification: NOT PERFORMED")
        appendLine("The audio section describes Android framework capability/configuration responses only.")
        usbInspection?.let {
            appendLine()
            appendLine(formatUsbDeviceInspectionReport(it))
        }
    }
}

private fun formatCapabilityValues(
    values: List<Int>,
    arbitrary: Boolean,
    formatter: (Int) -> String = Int::toString
): String = if (arbitrary) {
    "arbitrary (Android did not enumerate a fixed list)"
} else if (values.isEmpty()) {
    "none reported"
} else {
    values.joinToString { formatter(it) }
}

private fun formatMask(value: Int): String = "0x%08X".format(value)
