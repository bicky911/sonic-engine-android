package dev.bicky.sonicprobe

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build

class AudioCapabilityRepository(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
        ?: throw IllegalStateException("Android AudioManager service is unavailable")

    fun scan(): CapabilitySnapshot {
        val outputDevices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        val mediaRouteAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val mediaRouteResult = queryMediaRoute()

        val reports = outputDevices.map { device ->
            val isUsb = isUsbAudioOutputType(device.type)
            val mixerResult = queryMixerProfiles(device, isUsb)
            OutputDeviceReport(
                id = device.id,
                name = device.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Unnamed audio output",
                type = device.type,
                sampleRates = device.sampleRates.toList(),
                sampleRatesArbitrary = device.sampleRates.isEmpty(),
                encodings = device.encodings.toList(),
                encodingsArbitrary = device.encodings.isEmpty(),
                channelCounts = device.channelCounts.toList(),
                channelCountsArbitrary = device.channelCounts.isEmpty(),
                channelMasks = device.channelMasks.toList(),
                channelMasksArbitrary = device.channelMasks.isEmpty(),
                channelIndexMasks = device.channelIndexMasks.toList(),
                channelIndexMasksArbitrary = device.channelIndexMasks.isEmpty(),
                mediaRoute = if (mediaRouteResult.querySucceeded) {
                    mediaRouteResult.deviceIds.contains(device.id)
                } else {
                    null
                },
                mixerQueryStatus = mixerResult.status,
                mixerProfiles = mixerResult.profiles
            )
        }

        return CapabilitySnapshot(
            capturedAtEpochMillis = System.currentTimeMillis(),
            manufacturer = Build.MANUFACTURER ?: "unknown",
            model = Build.MODEL ?: "unknown",
            androidRelease = Build.VERSION.RELEASE ?: "unknown",
            apiLevel = Build.VERSION.SDK_INT,
            buildDisplay = Build.DISPLAY ?: "unknown",
            mediaRouteLookupAvailable = mediaRouteAvailable,
            mediaRouteDeviceIds = mediaRouteResult.deviceIds,
            mediaRouteQueryStatus = mediaRouteResult.status,
            outputs = reports
        )
    }

    fun requestAndClearProfile(
        deviceId: Int,
        expectedProfile: MixerProfileSignature
    ): PreferenceProbeResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return PreferenceProbeResult(
                deviceId, profileIndex, null, null, null,
                "Unavailable: preferred mixer attributes require API 34+."
            )
        }

        val device = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.id == deviceId && isUsbAudioOutputType(it.type) }
            ?: return PreferenceProbeResult(
                deviceId, profileIndex, null, null, null,
                "The selected USB audio output is no longer connected."
            )

        val profiles = try {
            audioManager.getSupportedMixerAttributes(device)
        } catch (error: RuntimeException) {
            return PreferenceProbeResult(
                deviceId, -1, null, null, null,
                "Could not refresh mixer profiles: ${error.message ?: error.javaClass.simpleName}"
            )
        }

        val currentSignatures = profiles.map { it.toSignature() }
        val currentIndex = findCurrentProfileIndex(currentSignatures, expectedProfile)
            ?: return PreferenceProbeResult(
                deviceId, -1, null, null, null,
                "The selected profile is no longer advertised by Android; refresh and select it again."
            )
        val selected = profiles[currentIndex]

        val mediaAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .build()
        val expected = selected.toSignature()
        val access = object : MixerPreferenceAccess {
            override fun getPreferred(): MixerProfileSignature? =
                audioManager.getPreferredMixerAttributes(mediaAttributes, device)?.toSignature()

            override fun setPreferred(): Boolean =
                audioManager.setPreferredMixerAttributes(mediaAttributes, device, selected)

            override fun clearPreferred(): Boolean =
                audioManager.clearPreferredMixerAttributes(mediaAttributes, device)
        }

        return runPreferredMixerRequestCheck(deviceId, currentIndex, expected, access)
    }

    fun clearPreferredMixerPreference(deviceId: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false

        val device = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.id == deviceId && isUsbAudioOutputType(it.type) }
            ?: return false

        val mediaAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .build()
        val existing = audioManager.getPreferredMixerAttributes(mediaAttributes, device)
        if (existing == null) return true

        val clearAccepted = audioManager.clearPreferredMixerAttributes(mediaAttributes, device)
        return clearAccepted && audioManager.getPreferredMixerAttributes(mediaAttributes, device) == null
    }

    private fun AudioMixerAttributes.toSignature(): MixerProfileSignature {
        val format = this.format
        return MixerProfileSignature(
            sampleRate = format.sampleRate,
            encoding = format.encoding,
            channelMask = format.channelMask,
            channelIndexMask = format.channelIndexMask,
            behavior = mixerBehavior
        )
    }

    private fun queryMediaRoute(): MediaRouteResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return MediaRouteResult(
                deviceIds = emptyList(),
                querySucceeded = false,
                status = "Unavailable; requires API 33+"
            )
        }

        return try {
            val mediaAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .build()
            val devices = audioManager.getAudioDevicesForAttributes(mediaAttributes)
            if (devices.isEmpty()) {
                MediaRouteResult(
                    deviceIds = emptyList(),
                    querySucceeded = false,
                    status = "INCONCLUSIVE: Android returned an empty list; the API documents this for a request issue."
                )
            } else {
                MediaRouteResult(
                    deviceIds = devices.map { it.id },
                    querySucceeded = true,
                    status = "Queried successfully; ${devices.size} device(s) returned"
                )
            }
        } catch (error: RuntimeException) {
            MediaRouteResult(
                deviceIds = emptyList(),
                querySucceeded = false,
                status = "ERROR: ${error.javaClass.simpleName}: ${error.message ?: "no detail"}"
            )
        }
    }

    private fun queryMixerProfiles(
        device: AudioDeviceInfo,
        isUsbOutput: Boolean
    ): MixerQueryResult {
        if (!isUsbOutput) {
            return MixerQueryResult(emptyList(), "Not a USB audio output")
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return MixerQueryResult(emptyList(), "API unavailable (requires API 34+)")
        }

        return try {
            val profiles: List<AudioMixerAttributes> = audioManager.getSupportedMixerAttributes(device)
            val mapped = profiles.mapIndexed { index, attributes ->
                val format = attributes.format
                MixerProfileReport(
                    index = index,
                    sampleRate = format.sampleRate,
                    encoding = format.encoding,
                    channelMask = format.channelMask,
                    channelIndexMask = format.channelIndexMask,
                    behavior = attributes.mixerBehavior
                )
            }
            val status = if (mapped.isEmpty()) {
                "Queried; Android returned no mixer profiles"
            } else {
                "Queried; Android returned ${mapped.size} profile(s)"
            }
            MixerQueryResult(mapped, status)
        } catch (error: RuntimeException) {
            MixerQueryResult(
                emptyList(),
                "ERROR: ${error.javaClass.simpleName}: ${error.message ?: "no detail"}"
            )
        }
    }

    private data class MediaRouteResult(
        val deviceIds: List<Int>,
        val querySucceeded: Boolean,
        val status: String
    )

    private data class MixerQueryResult(
        val profiles: List<MixerProfileReport>,
        val status: String
    )
}
