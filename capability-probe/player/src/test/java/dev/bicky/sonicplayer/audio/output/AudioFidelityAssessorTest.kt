package dev.bicky.sonicplayer.audio.output

import dev.bicky.sonicplayer.audio.pcm.PcmChannelLayout
import dev.bicky.sonicplayer.audio.pcm.PcmFormat
import dev.bicky.sonicplayer.audio.pcm.PcmSampleEncoding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFidelityAssessorTest {
    private val format = PcmFormat(
        sampleRateHz = 44_100,
        channelLayout = PcmChannelLayout.STEREO,
        encoding = PcmSampleEncoding.SIGNED_INTEGER,
        validBitsPerSample = 24,
        containerBitsPerSample = 24
    )

    private fun plan(
        guarantee: OutputSamplePathGuarantee = OutputSamplePathGuarantee.DIRECT_PCM_PAYLOAD_PRESERVING,
        outputFormat: PcmFormat = format
    ) = OutputPlan(
        backendId = "test-output",
        backendType = OutputBackendType.NATIVE_USB,
        routeId = "test-route",
        sourceFormat = format,
        negotiatedFormat = outputFormat,
        clockingMode = OutputClockingMode.SYNCHRONOUS,
        evidence = listOf(
            CapabilityEvidence(
                source = CapabilityEvidenceSource.PHYSICAL_TEST,
                level = CapabilityEvidenceLevel.PHYSICALLY_TESTED,
                description = "Unit-test backend fixture"
            )
        ),
        samplePathGuarantee = guarantee
    )

    @Test
    fun exactFormatAndPayloadPreservingPathAreOnlyEligibleForFurtherVerification() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(decodedPcmFormat = format, outputPlan = plan())
        )

        assertEquals(FidelityFormatMatch.MATCHED, assessment.formatMatch)
        assertEquals(
            BitPerfectEligibility.ELIGIBLE_FOR_END_TO_END_VERIFICATION,
            assessment.bitPerfectEligibility
        )
        assertTrue(assessment.verifiedStages.isEmpty())
        assertTrue(assessment.reasons.any { it.contains("end-to-end verification") })
    }

    @Test
    fun platformManagedAndroidOutputDoesNotGetBitPerfectEligibility() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(OutputSamplePathGuarantee.PLATFORM_MANAGED)
            )
        )

        assertEquals(FidelityFormatMatch.MATCHED, assessment.formatMatch)
        assertEquals(BitPerfectEligibility.UNKNOWN, assessment.bitPerfectEligibility)
    }

    @Test
    fun activeSoftwareVolumeInvalidatesEligibility() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(),
                processing = listOf(
                    SampleProcessingStep(
                        SampleProcessingOperation.SOFTWARE_VOLUME,
                        SampleProcessingState.APPLIED
                    )
                )
            )
        )

        assertEquals(BitPerfectEligibility.NOT_ELIGIBLE, assessment.bitPerfectEligibility)
        assertTrue(assessment.reasons.any { it.contains("SOFTWARE_VOLUME") })
    }

    @Test
    fun activeEqualizerAndResamplingInvalidateEligibility() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(),
                processing = listOf(
                    SampleProcessingStep(
                        SampleProcessingOperation.EQUALIZER,
                        SampleProcessingState.APPLIED
                    ),
                    SampleProcessingStep(
                        SampleProcessingOperation.SAMPLE_RATE_CONVERSION,
                        SampleProcessingState.APPLIED
                    )
                )
            )
        )

        assertEquals(BitPerfectEligibility.NOT_ELIGIBLE, assessment.bitPerfectEligibility)
    }

    @Test
    fun unknownProcessingStatePreventsEligibility() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(),
                processing = listOf(
                    SampleProcessingStep(
                        SampleProcessingOperation.DSP,
                        SampleProcessingState.UNKNOWN
                    )
                )
            )
        )

        assertEquals(BitPerfectEligibility.UNKNOWN, assessment.bitPerfectEligibility)
    }

    @Test
    fun mismatchedDecodedAndOutputFormatsAreNotEligible() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(outputFormat = format.copy(sampleRateHz = 48_000))
            )
        )

        assertEquals(FidelityFormatMatch.MISMATCHED, assessment.formatMatch)
        assertEquals(BitPerfectEligibility.NOT_ELIGIBLE, assessment.bitPerfectEligibility)
    }

    @Test
    fun androidHalReportDoesNotImplyUsbOrDacVerification() {
        val evidence = FidelityVerificationEvidence(
            stage = FidelityVerificationStage.ANDROID_HAL_BIT_PERFECT_REPORTED,
            evidence = CapabilityEvidence(
                source = CapabilityEvidenceSource.ANDROID_API,
                level = CapabilityEvidenceLevel.OBSERVED,
                description = "Platform reported bit-perfect mixer mode"
            ),
            scope = "Android API observation on one tested route"
        )
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(OutputSamplePathGuarantee.PLATFORM_MANAGED),
                verificationEvidence = listOf(evidence)
            )
        )

        assertTrue(
            assessment.verifiedStages.contains(
                FidelityVerificationStage.ANDROID_HAL_BIT_PERFECT_REPORTED
            )
        )
        assertFalse(
            assessment.verifiedStages.contains(FidelityVerificationStage.USB_TRANSPORT_VERIFIED)
        )
        assertFalse(
            assessment.verifiedStages.contains(FidelityVerificationStage.DAC_SIDE_DIGITAL_VERIFIED)
        )
        assertEquals(BitPerfectEligibility.UNKNOWN, assessment.bitPerfectEligibility)
    }

    @Test
    fun usbAndDacVerificationNeedSeparatePhysicalEvidence() {
        val usb = FidelityVerificationEvidence(
            stage = FidelityVerificationStage.USB_TRANSPORT_VERIFIED,
            evidence = CapabilityEvidence(
                source = CapabilityEvidenceSource.PHYSICAL_TEST,
                level = CapabilityEvidenceLevel.PHYSICALLY_TESTED,
                description = "Captured and compared USB payload samples"
            ),
            scope = "Specific phone, OS build, backend and DAC"
        )
        val dac = FidelityVerificationEvidence(
            stage = FidelityVerificationStage.DAC_SIDE_DIGITAL_VERIFIED,
            evidence = CapabilityEvidence(
                source = CapabilityEvidenceSource.PHYSICAL_TEST,
                level = CapabilityEvidenceLevel.PHYSICALLY_TESTED,
                description = "DAC digital output compared against source samples"
            ),
            scope = "Specific phone, OS build, backend and DAC"
        )

        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(),
                verificationEvidence = listOf(usb, dac)
            )
        )

        assertTrue(assessment.verifiedStages.contains(FidelityVerificationStage.USB_TRANSPORT_VERIFIED))
        assertTrue(assessment.verifiedStages.contains(FidelityVerificationStage.DAC_SIDE_DIGITAL_VERIFIED))
    }

    @Test(expected = IllegalArgumentException::class)
    fun usbTransportCannotBeMarkedVerifiedByDescriptorEvidenceAlone() {
        FidelityVerificationEvidence(
            stage = FidelityVerificationStage.USB_TRANSPORT_VERIFIED,
            evidence = CapabilityEvidence(
                source = CapabilityEvidenceSource.USB_DESCRIPTOR,
                level = CapabilityEvidenceLevel.DECLARED,
                description = "Advertises a PCM profile"
            ),
            scope = "Descriptor only"
        )
    }
}
