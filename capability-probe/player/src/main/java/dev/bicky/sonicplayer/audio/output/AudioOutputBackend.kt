package dev.bicky.sonicplayer.audio.output

import dev.bicky.sonicplayer.audio.pcm.PcmBuffer
import dev.bicky.sonicplayer.audio.pcm.PcmFormat

enum class OutputBackendType { ANDROID_SHARED, ANDROID_PREFERRED_MIXER, NATIVE_USB, OTHER }
enum class OutputBackendAvailability { AVAILABLE, PERMISSION_REQUIRED, DISCONNECTED, UNSUPPORTED, ERROR }
enum class OutputClockingMode { NOT_APPLICABLE, UNKNOWN, SYNCHRONOUS, ADAPTIVE, ASYNCHRONOUS }

/**
 * Describes what the backend contract establishes about PCM payload handling.
 * A direct backend is not assumed to preserve samples merely because it uses USB.
 */
enum class OutputSamplePathGuarantee {
    UNKNOWN,
    PLATFORM_MANAGED,
    DIRECT_EXCLUSIVE_UNVERIFIED,
    DIRECT_PCM_PAYLOAD_PRESERVING
}

enum class CapabilityEvidenceSource {
    ANDROID_API, USB_DESCRIPTOR, CLASS_CONTROL_TRANSFER, RUNTIME_STREAM, PHYSICAL_TEST
}
enum class CapabilityEvidenceLevel { DECLARED, OBSERVED, PHYSICALLY_TESTED }

/**
 * A descriptor declaration and a successful physical stream are not equivalent evidence.
 * Descriptions must not contain private media paths or USB serial numbers.
 */
data class CapabilityEvidence(
    val source: CapabilityEvidenceSource,
    val level: CapabilityEvidenceLevel,
    val description: String
) {
    init {
        require(description.isNotBlank()) { "Evidence description must not be blank." }
    }
}

data class SupportedPcmProfile(
    val format: PcmFormat,
    val clockingMode: OutputClockingMode = OutputClockingMode.UNKNOWN,
    val evidence: List<CapabilityEvidence>
) {
    init {
        require(evidence.isNotEmpty()) { "A supported profile must include its evidence." }
    }
}

data class OutputBackendCapabilities(
    val backendId: String,
    val backendType: OutputBackendType,
    val availability: OutputBackendAvailability,
    val supportedProfiles: List<SupportedPcmProfile> = emptyList(),
    val evidence: List<CapabilityEvidence> = emptyList(),
    val routeId: String? = null,
    val unavailableReason: String? = null,
    val samplePathGuarantee: OutputSamplePathGuarantee = OutputSamplePathGuarantee.UNKNOWN
) {
    init {
        require(backendId.isNotBlank()) { "Backend ID must not be blank." }
        require(routeId == null || routeId.isNotBlank()) { "Route ID must be null or non-blank." }
        require(unavailableReason == null || unavailableReason.isNotBlank()) {
            "Unavailable reason must be null or non-blank."
        }
    }
}

/** Independent of Media3, Compose and USB-specific platform classes. */
interface AudioOutputBackend {
    val backendId: String
    val backendType: OutputBackendType

    fun queryCapabilities(): OutputBackendCapabilities
    fun open(plan: OutputPlan): AudioOutputSession
}

/** Owns route resources; stop/close must be safe around disconnects and callbacks. */
interface AudioOutputSession : AutoCloseable {
    val activeFormat: PcmFormat

    fun start()
    fun write(buffer: PcmBuffer): OutputWriteResult
    fun stop()
    override fun close()
}

sealed interface OutputWriteResult {
    data class Accepted(val framesAccepted: Int) : OutputWriteResult {
        init {
            require(framesAccepted > 0) { "Accepted frame count must be positive." }
        }
    }

    data object WouldBlock : OutputWriteResult

    data class Failed(val code: String, val message: String) : OutputWriteResult {
        init {
            require(code.isNotBlank()) { "Failure code must not be blank." }
            require(message.isNotBlank()) { "Failure message must not be blank." }
        }
    }
}
