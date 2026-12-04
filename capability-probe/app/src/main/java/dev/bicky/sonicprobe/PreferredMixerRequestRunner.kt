package dev.bicky.sonicprobe

data class MixerProfileSignature(
    val sampleRate: Int,
    val encoding: Int,
    val channelMask: Int,
    val channelIndexMask: Int,
    val behavior: Int
) {
    companion object {
        fun from(report: MixerProfileReport) = MixerProfileSignature(
            sampleRate = report.sampleRate,
            encoding = report.encoding,
            channelMask = report.channelMask,
            channelIndexMask = report.channelIndexMask,
            behavior = report.behavior
        )
    }
}

internal fun findCurrentProfileIndex(
    currentProfiles: List<MixerProfileSignature>,
    expectedProfile: MixerProfileSignature
): Int? = currentProfiles.indexOf(expectedProfile).takeIf { it >= 0 }

internal interface MixerPreferenceAccess {
    fun getPreferred(): MixerProfileSignature?
    fun setPreferred(): Boolean
    fun clearPreferred(): Boolean
}

internal fun runPreferredMixerRequestCheck(
    deviceId: Int,
    profileIndex: Int,
    expected: MixerProfileSignature,
    access: MixerPreferenceAccess
): PreferenceProbeResult {
    val existingPreference = try {
        access.getPreferred()
    } catch (error: RuntimeException) {
        return PreferenceProbeResult(
            deviceId = deviceId,
            profileIndex = profileIndex,
            requestAccepted = null,
            readBackMatched = null,
            cleared = null,
            message = "Could not inspect the existing preference: ${error.message ?: error.javaClass.simpleName}"
        )
    }

    if (existingPreference != null) {
        return PreferenceProbeResult(
            deviceId = deviceId,
            profileIndex = profileIndex,
            requestAccepted = null,
            readBackMatched = null,
            cleared = null,
            message = "Skipped: an existing preferred mixer configuration was found and was not overwritten."
        )
    }

    var requestAccepted: Boolean? = null
    var readBackMatched: Boolean? = null
    var cleared: Boolean? = null
    var detail = "Request was not completed."
    var cleanupNeeded = false

    try {
        cleanupNeeded = true
        requestAccepted = access.setPreferred()
        if (requestAccepted == true) {
            readBackMatched = access.getPreferred() == expected
            detail = if (readBackMatched == true) {
                "Android accepted the preference and the read-back matched. This is configuration evidence only."
            } else {
                "Android accepted the preference, but the read-back did not match the requested profile."
            }
        } else {
            cleanupNeeded = false
            detail = "Android rejected the preferred mixer request."
        }
    } catch (error: RuntimeException) {
        detail = "The set request failed: ${error.message ?: error.javaClass.simpleName}"
    } finally {
        if (cleanupNeeded) {
            try {
                val clearAccepted = access.clearPreferred()
                val preferenceAfterClear = access.getPreferred()
                cleared = clearAccepted && preferenceAfterClear == null
                if (cleared != true) {
                    detail += " Cleanup could not be confirmed; use the manual clear action."
                }
            } catch (error: RuntimeException) {
                cleared = false
                detail += " Cleanup failed: ${error.message ?: error.javaClass.simpleName}. Use the manual clear action."
            }
        }
    }

    return PreferenceProbeResult(
        deviceId = deviceId,
        profileIndex = profileIndex,
        requestAccepted = requestAccepted,
        readBackMatched = readBackMatched,
        cleared = cleared,
        message = detail
    )
}
