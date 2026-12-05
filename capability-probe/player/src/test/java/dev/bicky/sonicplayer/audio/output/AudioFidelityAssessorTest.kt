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
        sourceFormat = outputFormat,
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

    private fun completeAudit(
        overrides: Map<SampleProcessingOperation, SampleProcessingState> = emptyMap()
    ) = SampleProcessingOperation.values().map { operation ->
        SampleProcessingStep(
            operation = operation,
            state = overrides[operation] ?: SampleProcessingState.NOT_APPLIED
        )
    }

    @Test
    fun completeUnchangedPathIsOnlyEligibleForFurtherVerification() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(),
                processing = completeAudit(),
                processingInventory = ProcessingInventoryStatus.COMPLETE
            )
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
    fun missingProcessingInventoryPreventsEligibility() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(decodedPcmFormat = format, outputPlan = plan())
        )

        assertEquals(FidelityFormatMatch.MATCHED, assessment.formatMatch)
        assertEquals(BitPerfectEligibility.UNKNOWN, assessment.bitPerfectEligibility)
    }

    @Test
    fun platformManagedAndroidOutputDoesNotGetBitPerfectEligibility() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(OutputSamplePathGuarantee.PLATFORM_MANAGED),
                processing = completeAudit(),
                processingInventory = ProcessingInventoryStatus.COMPLETE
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
                processing = completeAudit(
                    mapOf(SampleProcessingOperation.SOFTWARE_VOLUME to SampleProcessingState.APPLIED)
                ),
                processingInventory = ProcessingInventoryStatus.COMPLETE
            )
        )

        assertEquals(BitPerfectEligibility.NOT_ELIGIBLE, assessment.bitPerfectEligibility)
        assertTrue(assessment.reasons.any { it.contains("SOFTWARE_VOLUME") })
    }

    @Test
    fun media3StartupVolumeRampInvalidatesEligibility() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(),
                processing = completeAudit(
                    mapOf(
                        SampleProcessingOperation.MEDIA3_STARTUP_VOLUME_RAMP to SampleProcessingState.APPLIED
                    )
                ),
                processingInventory = ProcessingInventoryStatus.COMPLETE
            )
        )

        assertEquals(BitPerfectEligibility.NOT_ELIGIBLE, assessment.bitPerfectEligibility)
    }

    @Test
    fun media3DefaultAudioSinkProfileIsNotEligibleForBitPerfectOutput() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(
                    OutputSamplePathGuarantee.ANDROID_BIT_PERFECT_MIXER_SUPPORTED
                ),
                processing = Media3DefaultAudioSinkFidelityProfile.knownProcessing,
                processingInventory = Media3DefaultAudioSinkFidelityProfile.processingInventory
            )
        )

        assertEquals(BitPerfectEligibility.NOT_ELIGIBLE, assessment.bitPerfectEligibility)
        assertTrue(
            assessment.reasons.any {
                it.contains("MEDIA3_STARTUP_VOLUME_RAMP")
            }
        )
    }

    @Test
    fun activeEqualizerAndResamplingInvalidateEligibility() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(),
                processing = completeAudit(
                    mapOf(
                        SampleProcessingOperation.EQUALIZER to SampleProcessingState.APPLIED,
                        SampleProcessingOperation.SAMPLE_RATE_CONVERSION to SampleProcessingState.APPLIED
                    )
                ),
                processingInventory = ProcessingInventoryStatus.COMPLETE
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
                processing = completeAudit(
                    mapOf(SampleProcessingOperation.DSP to SampleProcessingState.UNKNOWN)
                ),
                processingInventory = ProcessingInventoryStatus.COMPLETE
            )
        )

        assertEquals(BitPerfectEligibility.UNKNOWN, assessment.bitPerfectEligibility)
    }

    @Test
    fun mismatchedDecodedAndOutputFormatsAreNotEligible() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(outputFormat = format.copy(sampleRateHz = 48_000)),
                processing = completeAudit(),
                processingInventory = ProcessingInventoryStatus.COMPLETE
            )
        )

        assertEquals(FidelityFormatMatch.MISMATCHED, assessment.formatMatch)
        assertEquals(BitPerfectEligibility.NOT_ELIGIBLE, assessment.bitPerfectEligibility)
    }

    @Test
    fun androidMixerReportAllowsFurtherVerificationButDoesNotImplyUsbOrDacProof() {
        val evidence = FidelityVerificationEvidence(
            stage = FidelityVerificationStage.ANDROID_BIT_PERFECT_MIXER_REPORTED,
            method = FidelityVerificationMethod.ANDROID_PREFERRED_MIXER_REPORT,
            evidence = CapabilityEvidence(
                source = CapabilityEvidenceSource.ANDROID_API,
                level = CapabilityEvidenceLevel.OBSERVED,
                description = "AudioManager reports preferred mixer BIT_PERFECT mode"
            ),
            scope = "Android API observation on one tested route"
        )
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(OutputSamplePathGuarantee.ANDROID_BIT_PERFECT_MIXER_SUPPORTED),
                processing = completeAudit(),
                processingInventory = ProcessingInventoryStatus.COMPLETE,
                verificationEvidence = listOf(evidence)
            )
        )

        assertTrue(
            assessment.verifiedStages.contains(
                FidelityVerificationStage.ANDROID_BIT_PERFECT_MIXER_REPORTED
            )
        )
        assertFalse(
            assessment.verifiedStages.contains(FidelityVerificationStage.USB_TRANSPORT_VERIFIED)
        )
        assertFalse(
            assessment.verifiedStages.contains(FidelityVerificationStage.DAC_SIDE_DIGITAL_VERIFIED)
        )
        assertEquals(
            BitPerfectEligibility.ELIGIBLE_FOR_END_TO_END_VERIFICATION,
            assessment.bitPerfectEligibility
        )
    }

    @Test
    fun androidBitPerfectSupportWithoutAnActiveSessionReportIsNotEligible() {
        val assessment = AudioFidelityAssessor.assess(
            AudioSignalPathSnapshot(
                decodedPcmFormat = format,
                outputPlan = plan(OutputSamplePathGuarantee.ANDROID_BIT_PERFECT_MIXER_SUPPORTED),
                processing = completeAudit(),
                processingInventory = ProcessingInventoryStatus.COMPLETE
            )
        )

        assertEquals(BitPerfectEligibility.UNKNOWN, assessment.bitPerfectEligibility)
    }

    @Test
    fun usbAndDacVerificationNeedSeparatePhysicalEvidence() {
        val usb = FidelityVerificationEvidence(
            stage = FidelityVerificationStage.USB_TRANSPORT_VERIFIED,
            method = FidelityVerificationMethod.USB_PAYLOAD_CAPTURE_AND_COMPARE,
            evidence = CapabilityEvidence(
                source = CapabilityEvidenceSource.PHYSICAL_TEST,
                level = CapabilityEvidenceLevel.PHYSICALLY_TESTED,
                description = "Captured and compared USB payload samples"
            ),
            scope = "Specific phone, OS build, backend and DAC"
        )
        val dac = FidelityVerificationEvidence(
            stage = FidelityVerificationStage.DAC_SIDE_DIGITAL_VERIFIED,
            method = FidelityVerificationMethod.DAC_DIGITAL_CAPTURE_AND_COMPARE,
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
                processing = completeAudit(),
                processingInventory = ProcessingInventoryStatus.COMPLETE,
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
            method = FidelityVerificationMethod.USB_PAYLOAD_CAPTURE_AND_COMPARE,
            evidence = CapabilityEvidence(
                source = CapabilityEvidenceSource.USB_DESCRIPTOR,
                level = CapabilityEvidenceLevel.DECLARED,
                description = "Advertises a PCM profile"
            ),
            scope = "Descriptor only"
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun completeInventoryCannotOmitUninspectedOperations() {
        AudioSignalPathSnapshot(
            decodedPcmFormat = format,
            outputPlan = plan(),
            processing = emptyList(),
            processingInventory = ProcessingInventoryStatus.COMPLETE
        )
    }
}
