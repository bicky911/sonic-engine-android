package dev.bicky.sonicprobe

import android.media.AudioDeviceInfo
import android.media.AudioMixerAttributes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioCapabilityFormatterTest {
    @Test
    fun mixerBehaviorLabelsKnownAndUnknownValues() {
        assertTrue(mixerBehaviorLabel(AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT) == "DEFAULT")
        assertTrue(mixerBehaviorLabel(AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT) == "BIT_PERFECT")
        assertTrue(mixerBehaviorLabel(9876) == "UNKNOWN (9876)")
    }

    @Test
    fun usbOutputTypesAreIdentifiedWithoutDroppingOtherOutputTypes() {
        assertTrue(isUsbAudioOutputType(AudioDeviceInfo.TYPE_USB_DEVICE))
        assertTrue(isUsbAudioOutputType(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertTrue(isUsbAudioOutputType(AudioDeviceInfo.TYPE_USB_ACCESSORY))
        assertFalse(isUsbAudioOutputType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
    }

    @Test
    fun unknownEncodingAndMixerBehaviorAreRetainedInTheReport() {
        val output = sampleOutput(
            mixerProfiles = listOf(
                MixerProfileReport(
                    index = 0,
                    sampleRate = 96000,
                    encoding = 9876,
                    channelMask = 3,
                    channelIndexMask = 0,
                    behavior = 7654
                )
            )
        )
        val report = formatCapabilityReport(sampleSnapshot(outputs = listOf(output)))

        assertTrue(report.contains("Unknown encoding (9876)"))
        assertTrue(report.contains("UNKNOWN (7654)"))
        assertTrue(report.contains("96000 Hz"))
    }

    @Test
    fun emptyCapabilityArraysMeanArbitraryValues() {
        val output = sampleOutput()
        val report = formatCapabilityReport(sampleSnapshot(outputs = listOf(output)))

        assertTrue(report.contains("Sample rates: arbitrary"))
        assertTrue(report.contains("Encodings: arbitrary"))
        assertTrue(report.contains("Channel counts: arbitrary"))
        assertTrue(report.contains("Channel masks: arbitrary"))
        assertTrue(report.contains("Channel index masks: arbitrary"))
    }

    @Test
    fun mediaRouteEmptyResultIsNotTreatedAsConfirmedNoRoute() {
        val oldApiReport = formatCapabilityReport(
            sampleSnapshot(apiLevel = 32, mediaRouteLookupAvailable = false)
        )
        val emptyRouteReport = formatCapabilityReport(
            sampleSnapshot(
                outputs = listOf(sampleOutput()),
                apiLevel = 33,
                mediaRouteLookupAvailable = true,
                mediaRouteDeviceIds = emptyList(),
                mediaRouteQueryStatus = "INCONCLUSIVE: Android returned an empty list"
            )
        )

        assertTrue(oldApiReport.contains("Media route lookup: unavailable (requires API 33+)"))
        assertTrue(emptyRouteReport.contains("Media route lookup: available"))
        assertTrue(emptyRouteReport.contains("Media route query: INCONCLUSIVE"))
        assertTrue(emptyRouteReport.contains("Media route device IDs: not available (route query inconclusive)"))
        assertTrue(emptyRouteReport.contains("Media route for USAGE_MEDIA: unknown (query inconclusive)"))
        assertFalse(emptyRouteReport.contains("Media route for USAGE_MEDIA: no"))
    }

    @Test
    fun mediaRouteQueryFailureIsNotPresentedAsAnEmptyRoute() {
        val report = formatCapabilityReport(
            sampleSnapshot(
                outputs = listOf(sampleOutput()),
                apiLevel = 33,
                mediaRouteLookupAvailable = true,
                mediaRouteDeviceIds = emptyList(),
                mediaRouteQueryStatus = "ERROR: query failed"
            )
        )

        assertTrue(report.contains("Media route query: ERROR: query failed"))
        assertTrue(report.contains("Media route for USAGE_MEDIA: unknown (query inconclusive)"))
        assertFalse(report.contains("Media route for USAGE_MEDIA: no"))
        assertFalse(report.contains("Media route device IDs: none returned"))
    }

    @Test
    fun mixerQueryUnavailableIsDifferentFromAnEmptyProfileList() {
        val oldApi = sampleOutput(mixerQueryStatus = "API unavailable (requires API 34+)")
        val noProfiles = sampleOutput(mixerQueryStatus = "Queried; Android returned no mixer profiles")
        val oldApiReport = formatCapabilityReport(sampleSnapshot(outputs = listOf(oldApi), apiLevel = 33))
        val emptyReport = formatCapabilityReport(sampleSnapshot(outputs = listOf(noProfiles), apiLevel = 34))

        assertTrue(oldApiReport.contains("API unavailable (requires API 34+)"))
        assertTrue(emptyReport.contains("Queried; Android returned no mixer profiles"))
    }

    @Test
    fun diagnosticReportDoesNotIncludePersonalOrDeviceUniqueIdentifiers() {
        val report = formatCapabilityReport(sampleSnapshot(outputs = listOf(sampleOutput()))).lowercase()

        assertFalse(report.contains("serial number"))
        assertFalse(report.contains("imei"))
        assertFalse(report.contains("hardware address"))
        assertFalse(report.contains("file name"))
        assertFalse(report.contains("audio content"))
    }

    @Test
    fun combinedReportCanAppendUSBDescriptorInspection() {
        val base = sampleSnapshot()
        val inspection = UsbDeviceInspectionReport(
            identity = UsbDeviceIdentityReport(
                vendorId = 0x1234,
                productId = 0x5678,
                manufacturerName = "Example",
                productName = "DAC",
                deviceClass = 0,
                deviceSubclass = 0,
                deviceProtocol = 0
            ),
            descriptors = UsbDescriptorParseResult(
                descriptorByteCount = 18,
                status = "OK",
                device = null,
                configurations = emptyList(),
                interfaces = emptyList(),
                unknownDescriptorTypes = emptyList()
            )
        )

        val report = formatCapabilityReport(base, usbInspection = inspection)

        assertTrue(report.contains("USB DESCRIPTOR INSPECTION"))
        assertTrue(report.contains("VID:PID 1234:5678"))
    }

    @Test
    fun reportNeverClaimsAnActiveOrVerifiedStream() {
        val report = formatCapabilityReport(sampleSnapshot())

        assertTrue(report.contains("Active stream: NOT TESTED"))
        assertTrue(report.contains("Bit-perfect sample verification: NOT PERFORMED"))
    }

    private fun sampleSnapshot(
        outputs: List<OutputDeviceReport> = emptyList(),
        apiLevel: Int = 34,
        mediaRouteLookupAvailable: Boolean = true,
        mediaRouteDeviceIds: List<Int> = emptyList(),
        mediaRouteQueryStatus: String = "Queried successfully"
    ) = CapabilitySnapshot(
        capturedAtEpochMillis = 1_796_443_200_000L,
        manufacturer = "Samsung",
        model = "SM-S938B",
        androidRelease = "16",
        apiLevel = apiLevel,
        buildDisplay = "test-build",
        mediaRouteLookupAvailable = mediaRouteLookupAvailable,
        mediaRouteDeviceIds = mediaRouteDeviceIds,
        mediaRouteQueryStatus = mediaRouteQueryStatus,
        outputs = outputs
    )

    private fun sampleOutput(
        mixerQueryStatus: String = "Queried; Android returned no mixer profiles",
        mixerProfiles: List<MixerProfileReport> = emptyList()
    ) = OutputDeviceReport(
        id = 7,
        name = "USB Audio",
        type = AudioDeviceInfo.TYPE_USB_DEVICE,
        sampleRates = emptyList(),
        sampleRatesArbitrary = true,
        encodings = emptyList(),
        encodingsArbitrary = true,
        channelCounts = emptyList(),
        channelCountsArbitrary = true,
        channelMasks = emptyList(),
        channelMasksArbitrary = true,
        channelIndexMasks = emptyList(),
        channelIndexMasksArbitrary = true,
        mediaRoute = false,
        mixerQueryStatus = mixerQueryStatus,
        mixerProfiles = mixerProfiles
    )
}
