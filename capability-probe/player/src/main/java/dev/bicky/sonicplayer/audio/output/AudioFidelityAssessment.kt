package dev.bicky.sonicplayer.audio.output

import dev.bicky.sonicplayer.audio.pcm.PcmFormat

/**
 * Describes one processing stage between decoded PCM and the output backend.
 * NOT_APPLIED must be recorded deliberately; an absent step is not proof that
 * a feature is disabled.
 */
enum class SampleProcessingOperation {
    SOFTWARE_VOLUME,
    EQUALIZER,
    DSP,
    SAMPLE_RATE_CONVERSION,
    SAMPLE_FORMAT_CONVERSION,
    CHANNEL_REMAP,
    DITHER,
    DYNAMIC_RANGE_COMPRESSION,
    LIMITER,
    CROSSFADE,
    OTHER
}

enum class SampleProcessingState { NOT_APPLIED, APPLIED, UNKNOWN }

data class SampleProcessingStep(
    val operation: SampleProcessingOperation,
    val state: SampleProcessingState
)

/**
 * Verification claims are deliberately independent. A platform report, a USB
 * bus capture and a DAC-side digital comparison prove different things.
 */
enum class FidelityVerificationStage {
    ANDROID_HAL_BIT_PERFECT_REPORTED,
    USB_TRANSPORT_VERIFIED,
    DAC_SIDE_DIGITAL_VERIFIED
}

data class FidelityVerificationEvidence(
    val stage: FidelityVerificationStage,
    val evidence: CapabilityEvidence,
    val scope: String
) {
    init {
        require(scope.isNotBlank()) { "Verification scope must not be blank." }

        when (stage) {
            FidelityVerificationStage.ANDROID_HAL_BIT_PERFECT_REPORTED -> {
                require(evidence.source == CapabilityEvidenceSource.ANDROID_API) {
                    "An Android HAL report must cite Android API evidence."
                }
                require(evidence.level != CapabilityEvidenceLevel.DECLARED) {
                    "A HAL report must be observed, not merely declared."
                }
            }

            FidelityVerificationStage.USB_TRANSPORT_VERIFIED,
            FidelityVerificationStage.DAC_SIDE_DIGITAL_VERIFIED -> {
                require(evidence.source == CapabilityEvidenceSource.PHYSICAL_TEST) {
                    "Transport and DAC-side verification require physical-test evidence."
                }
                require(evidence.level == CapabilityEvidenceLevel.PHYSICALLY_TESTED) {
                    "Transport and DAC-side verification require physically tested evidence."
                }
            }
        }
    }
}

/**
 * A point-in-time snapshot from decoded PCM to the selected output backend.
 * The model intentionally does not infer Android mixer behavior or physical
 * USB/DAC fidelity from matching format labels.
 */
data class AudioSignalPathSnapshot(
    val decodedPcmFormat: PcmFormat?,
    val outputPlan: OutputPlan?,
    val processing: List<SampleProcessingStep> = emptyList(),
    val verificationEvidence: List<FidelityVerificationEvidence> = emptyList()
) {
    init {
        require(processing.map { it.operation }.distinct().size == processing.size) {
            "Each processing operation may appear only once in a signal-path snapshot."
        }
        require(verificationEvidence.map { it.stage }.distinct().size == verificationEvidence.size) {
            "Each verification stage may appear only once in a snapshot."
        }
    }
}

enum class FidelityFormatMatch { MATCHED, MISMATCHED, UNKNOWN }

enum class BitPerfectEligibility {
    ELIGIBLE_FOR_END_TO_END_VERIFICATION,
    NOT_ELIGIBLE,
    UNKNOWN
}

data class AudioFidelityAssessment(
    val formatMatch: FidelityFormatMatch,
    val bitPerfectEligibility: BitPerfectEligibility,
    val verifiedStages: Set<FidelityVerificationStage>,
    val reasons: List<String>
)

/**
 * Produces conservative claims. "Eligible" only means the declared software
 * path is suitable for further end-to-end verification; it is not a claim that
 * USB packets or DAC output have been verified.
 */
object AudioFidelityAssessor {
    fun assess(snapshot: AudioSignalPathSnapshot): AudioFidelityAssessment {
        val reasons = mutableListOf<String>()
        val plan = snapshot.outputPlan
        val decodedFormat = snapshot.decodedPcmFormat

        val formatMatch = when {
            decodedFormat == null -> {
                reasons += "Decoded PCM format is unknown."
                FidelityFormatMatch.UNKNOWN
            }

            plan == null -> {
                reasons += "No output plan is active."
                FidelityFormatMatch.UNKNOWN
            }

            decodedFormat != plan.sourceFormat ||
                plan.sourceFormat != plan.negotiatedFormat -> {
                reasons += "Decoded PCM and negotiated output formats do not match exactly."
                FidelityFormatMatch.MISMATCHED
            }

            else -> {
                reasons += "Decoded PCM and negotiated output formats match exactly."
                FidelityFormatMatch.MATCHED
            }
        }

        val applied = snapshot.processing.filter { it.state == SampleProcessingState.APPLIED }
        val unknown = snapshot.processing.filter { it.state == SampleProcessingState.UNKNOWN }

        applied.forEach {
            reasons += "Sample-changing processing is active: ${it.operation}."
        }
        unknown.forEach {
            reasons += "Processing state is unknown: ${it.operation}."
        }

        val eligibility = when {
            formatMatch == FidelityFormatMatch.MISMATCHED -> BitPerfectEligibility.NOT_ELIGIBLE
            formatMatch == FidelityFormatMatch.UNKNOWN -> BitPerfectEligibility.UNKNOWN
            applied.isNotEmpty() -> BitPerfectEligibility.NOT_ELIGIBLE
            unknown.isNotEmpty() -> BitPerfectEligibility.UNKNOWN
            plan == null -> BitPerfectEligibility.UNKNOWN
            plan.samplePathGuarantee != OutputSamplePathGuarantee.DIRECT_PCM_PAYLOAD_PRESERVING -> {
                reasons += when (plan.samplePathGuarantee) {
                    OutputSamplePathGuarantee.PLATFORM_MANAGED ->
                        "The platform-managed output path is not proven to preserve PCM payloads unchanged."
                    OutputSamplePathGuarantee.DIRECT_EXCLUSIVE_UNVERIFIED ->
                        "The backend is exclusive/direct, but unchanged PCM payload delivery is not yet established."
                    OutputSamplePathGuarantee.UNKNOWN ->
                        "The backend's sample-payload preservation behavior is unknown."
                    OutputSamplePathGuarantee.DIRECT_PCM_PAYLOAD_PRESERVING ->
                        error("Handled above.")
                }
                BitPerfectEligibility.UNKNOWN
            }

            else -> {
                reasons += "The backend contract declares unchanged PCM payload delivery; end-to-end verification is still required."
                BitPerfectEligibility.ELIGIBLE_FOR_END_TO_END_VERIFICATION
            }
        }

        return AudioFidelityAssessment(
            formatMatch = formatMatch,
            bitPerfectEligibility = eligibility,
            verifiedStages = snapshot.verificationEvidence.map { it.stage }.toSet(),
            reasons = reasons
        )
    }
}
