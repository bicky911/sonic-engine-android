package dev.bicky.sonicprobe

data class MixerProfileReport(
    val index: Int,
    val sampleRate: Int,
    val encoding: Int,
    val channelMask: Int,
    val channelIndexMask: Int,
    val behavior: Int
)

data class OutputDeviceReport(
    val id: Int,
    val name: String,
    val type: Int,
    val sampleRates: List<Int>,
    val sampleRatesArbitrary: Boolean,
    val encodings: List<Int>,
    val encodingsArbitrary: Boolean,
    val channelCounts: List<Int>,
    val channelCountsArbitrary: Boolean,
    val channelMasks: List<Int>,
    val channelMasksArbitrary: Boolean,
    val channelIndexMasks: List<Int>,
    val channelIndexMasksArbitrary: Boolean,
    val mediaRoute: Boolean?,
    val mixerQueryStatus: String,
    val mixerProfiles: List<MixerProfileReport>
)

data class CapabilitySnapshot(
    val capturedAtEpochMillis: Long,
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val apiLevel: Int,
    val buildDisplay: String,
    val mediaRouteLookupAvailable: Boolean,
    val mediaRouteDeviceIds: List<Int>,
    val mediaRouteQueryStatus: String,
    val outputs: List<OutputDeviceReport>
)

data class PreferenceProbeResult(
    val deviceId: Int,
    val profileIndex: Int,
    val requestAccepted: Boolean?,
    val readBackMatched: Boolean?,
    val cleared: Boolean?,
    val message: String
)
