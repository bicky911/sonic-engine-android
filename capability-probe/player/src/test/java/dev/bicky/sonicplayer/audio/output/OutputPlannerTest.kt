package dev.bicky.sonicplayer.audio.output

import dev.bicky.sonicplayer.audio.pcm.PcmChannelLayout
import dev.bicky.sonicplayer.audio.pcm.PcmFormat
import dev.bicky.sonicplayer.audio.pcm.PcmSampleEncoding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputPlannerTest {
    private val sourceFormat = PcmFormat(
        sampleRateHz = 44_100,
        channelLayout = PcmChannelLayout.STEREO,
        encoding = PcmSampleEncoding.SIGNED_INTEGER,
        validBitsPerSample = 24,
        containerBitsPerSample = 24
    )

    private fun capability(
        id: String,
        type: OutputBackendType,
        format: PcmFormat = sourceFormat,
        availability: OutputBackendAvailability = OutputBackendAvailability.AVAILABLE,
        samplePathGuarantee: OutputSamplePathGuarantee = OutputSamplePathGuarantee.UNKNOWN
    ) = OutputBackendCapabilities(
        backendId = id,
        backendType = type,
        availability = availability,
        supportedProfiles = if (availability == OutputBackendAvailability.AVAILABLE) {
            listOf(
                SupportedPcmProfile(
                    format = format,
                    clockingMode = OutputClockingMode.SYNCHRONOUS,
                    evidence = listOf(
                        CapabilityEvidence(
                            source = CapabilityEvidenceSource.USB_DESCRIPTOR,
                            level = CapabilityEvidenceLevel.DECLARED,
                            description = "Fixture profile used by unit test"
                        )
                    ),
                    samplePathGuarantee = samplePathGuarantee
                )
            )
        } else {
            emptyList()
        },
        routeId = "test-route"
    )

    @Test
    fun choosesExactFormatUsingExplicitBackendPreference() {
        val shared = capability("android-shared", OutputBackendType.ANDROID_SHARED)
        val direct = capability("native-usb", OutputBackendType.NATIVE_USB)

        val result = OutputPlanner.plan(
            request = AudioOutputRequest(sourceFormat),
            candidates = listOf(shared, direct),
            preferredBackendIds = listOf("native-usb", "android-shared")
        )

        assertTrue(result is OutputPlanningResult.Ready)
        val plan = (result as OutputPlanningResult.Ready).plan
        assertEquals("native-usb", plan.backendId)
        assertEquals(sourceFormat, plan.negotiatedFormat)
        assertEquals(sourceFormat, plan.sourceFormat)
        assertEquals(OutputClockingMode.SYNCHRONOUS, plan.clockingMode)
        assertTrue(plan.evidence.isNotEmpty())
    }

    @Test
    fun doesNotInventResamplingOrBitDepthConversion() {
        val only48k = capability(
            id = "android-shared",
            type = OutputBackendType.ANDROID_SHARED,
            format = sourceFormat.copy(sampleRateHz = 48_000)
        )

        val result = OutputPlanner.plan(
            request = AudioOutputRequest(sourceFormat),
            candidates = listOf(only48k)
        )

        assertTrue(result is OutputPlanningResult.Unavailable)
        assertEquals(
            OutputPlanningFailure.NO_EXACT_FORMAT_MATCH,
            (result as OutputPlanningResult.Unavailable).reason
        )
    }

    @Test
    fun ignoresBackendsThatAreNotAvailable() {
        val unavailable = capability(
            id = "native-usb",
            type = OutputBackendType.NATIVE_USB,
            availability = OutputBackendAvailability.PERMISSION_REQUIRED
        )
        val shared = capability("android-shared", OutputBackendType.ANDROID_SHARED)

        val result = OutputPlanner.plan(
            request = AudioOutputRequest(sourceFormat),
            candidates = listOf(unavailable, shared),
            preferredBackendIds = listOf("native-usb", "android-shared")
        )

        assertTrue(result is OutputPlanningResult.Ready)
        assertEquals("android-shared", (result as OutputPlanningResult.Ready).plan.backendId)
    }

    @Test
    fun reportsWhenNoBackendIsAvailable() {
        val unavailable = capability(
            id = "native-usb",
            type = OutputBackendType.NATIVE_USB,
            availability = OutputBackendAvailability.DISCONNECTED
        )

        val result = OutputPlanner.plan(
            request = AudioOutputRequest(sourceFormat),
            candidates = listOf(unavailable)
        )

        assertTrue(result is OutputPlanningResult.Unavailable)
        assertEquals(
            OutputPlanningFailure.NO_AVAILABLE_BACKEND,
            (result as OutputPlanningResult.Unavailable).reason
        )
    }

    @Test
    fun preservesChannelCountWithoutGuessingSpeakerPositions() {
        val multichannel = sourceFormat.copy(
            channelLayout = PcmChannelLayout.Unspecified(8)
        )
        val backend = capability(
            id = "native-usb",
            type = OutputBackendType.NATIVE_USB,
            format = multichannel
        )

        val result = OutputPlanner.plan(
            request = AudioOutputRequest(multichannel),
            candidates = listOf(backend)
        )

        assertTrue(result is OutputPlanningResult.Ready)
        assertEquals(8, (result as OutputPlanningResult.Ready).plan.negotiatedFormat.channelCount)
    }
    @Test
    fun carriesBackendSamplePathGuaranteeIntoOutputPlan() {
        val backend = capability(
            id = "native-usb",
            type = OutputBackendType.NATIVE_USB,
            samplePathGuarantee = OutputSamplePathGuarantee.DIRECT_PCM_PAYLOAD_PRESERVING
        )

        val result = OutputPlanner.plan(
            request = AudioOutputRequest(sourceFormat),
            candidates = listOf(backend)
        )

        assertTrue(result is OutputPlanningResult.Ready)
        assertEquals(
            OutputSamplePathGuarantee.DIRECT_PCM_PAYLOAD_PRESERVING,
            (result as OutputPlanningResult.Ready).plan.samplePathGuarantee
        )
    }

}
