package dev.bicky.sonicplayer.audio.output

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioDiagnosticsFormatterTest {
    @Test
    fun reportSeparatesPreferredTargetFromActualRoute() {
        val report = AudioDiagnosticsFormatter.format(
            AudioDiagnosticsSnapshot(
                capturedAtMs = 1_797_000_000_000L,
                device = "Example phone",
                androidVersion = "17 (API 37)",
                preferredUsbDevice = "USB DAC (id=12, USB device)",
                routingRequest = "AudioOutput.setPreferredDevice() was called.",
                activeRoute = "UNKNOWN — Media3 AudioOutput does not expose the AudioTrack routed-device value",
                mixerPreference = "Android preference readback matched the requested profile."
            )
        )

        assertTrue(report.contains("Preferred target: USB DAC"))
        assertTrue(report.contains("Active routed device: UNKNOWN"))
        assertTrue(report.contains("BIT-PERFECT STATUS: NOT VERIFIED"))
        assertTrue(report.contains("does not prove"))
        assertFalse(report.contains("BIT-PERFECT STATUS: VERIFIED"))
    }

    @Test
    fun reportKeepsProcessingInventoryExplicitlyIncomplete() {
        val report = AudioDiagnosticsFormatter.format(
            AudioDiagnosticsSnapshot(
                capturedAtMs = 1_797_000_000_000L,
                device = "Example phone",
                androidVersion = "17 (API 37)"
            )
        )

        assertTrue(report.contains("PROCESSING INVENTORY"))
        assertTrue(report.contains("INCOMPLETE"))
        assertTrue(report.contains("No decoded PCM format observed yet"))
    }
}
