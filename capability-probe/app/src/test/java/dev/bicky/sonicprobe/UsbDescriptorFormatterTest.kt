package dev.bicky.sonicprobe

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbDescriptorFormatterTest {
    @Test
    fun reportExplainsDeviceIdentityAudioTopologyAndPlaybackCandidate() {
        val inspection = sampleInspection()
        val report = formatUsbDeviceInspectionReport(inspection)

        assertTrue(report.contains("VID:PID 1234:5678"))
        assertTrue(report.contains("Manufacturer: Example Audio"))
        assertTrue(report.contains("Product: USB Headphone DAC"))
        assertTrue(report.contains("AudioControl"))
        assertTrue(report.contains("AudioStreaming"))
        assertTrue(report.contains("USB Audio Class version: 2.00"))
        assertTrue(report.contains("Interface 1, alternate setting 1"))
        assertTrue(report.contains("ISOCHRONOUS"))
        assertTrue(report.contains("ASYNCHRONOUS"))
        assertTrue(report.contains("candidate playback data endpoint"))
        assertTrue(report.contains("No interface was claimed"))
    }

    @Test
    fun reportDoesNotExposeSerialOrRawDescriptorPayload() {
        val report = formatUsbDeviceInspectionReport(sampleInspection()).lowercase()

        assertFalse(report.contains("serial number"))
        assertFalse(report.contains("serial:"))
        assertFalse(report.contains("raw descriptor hex"))
    }

    @Test
    fun reportsMalformedDescriptorStatusWithoutCallingItASuccess() {
        val inspection = sampleInspection().copy(
            descriptors = sampleInspection().descriptors.copy(
                status = "TRUNCATED: descriptor at offset 18 declares 9 byte(s), but only 3 remain."
            )
        )

        val report = formatUsbDeviceInspectionReport(inspection)

        assertTrue(report.contains("TRUNCATED:"))
        assertFalse(report.contains("Descriptor parse status: OK"))
    }

    private fun sampleInspection() = UsbDeviceInspectionReport(
        identity = UsbDeviceIdentityReport(
            vendorId = 0x1234,
            productId = 0x5678,
            manufacturerName = "Example Audio",
            productName = "USB Headphone DAC",
            deviceClass = 0,
            deviceSubclass = 0,
            deviceProtocol = 0
        ),
        descriptors = UsbDescriptorParseResult(
            descriptorByteCount = 64,
            status = "OK",
            device = UsbDeviceDescriptorReport(
                usbVersionBcd = 0x0200,
                deviceClass = 0,
                deviceSubclass = 0,
                deviceProtocol = 0,
                vendorId = 0x1234,
                productId = 0x5678,
                deviceVersionBcd = 0x0100,
                configurationCount = 1
            ),
            configurations = listOf(
                UsbConfigurationDescriptorReport(
                    interfaceCount = 2,
                    configurationValue = 1,
                    attributes = 0x80,
                    maxPower = 50
                )
            ),
            interfaces = listOf(
                UsbInterfaceDescriptorReport(
                    configurationValue = 1,
                    interfaceNumber = 0,
                    alternateSetting = 0,
                    declaredEndpointCount = 0,
                    interfaceClass = 1,
                    interfaceSubclass = 1,
                    interfaceProtocol = 0,
                    audioClassVersionBcd = 0x0200,
                    classSpecificInterfaceSubtypes = listOf(1, 2),
                    endpoints = emptyList()
                ),
                UsbInterfaceDescriptorReport(
                    configurationValue = 1,
                    interfaceNumber = 1,
                    alternateSetting = 1,
                    declaredEndpointCount = 1,
                    interfaceClass = 1,
                    interfaceSubclass = 2,
                    interfaceProtocol = 0x20,
                    audioClassVersionBcd = null,
                    classSpecificInterfaceSubtypes = listOf(1, 2),
                    endpoints = listOf(
                        UsbEndpointDescriptorReport(
                            address = 0x01,
                            direction = "OUT",
                            endpointNumber = 1,
                            attributes = 0x05,
                            transferType = 1,
                            synchronizationType = 1,
                            usageType = 0,
                            maxPacketSize = 192,
                            rawMaxPacketSize = 192,
                            transactionsPerMicroframe = 1,
                            interval = 1
                        )
                    )
                )
            ),
            unknownDescriptorTypes = emptyList()
        )
    )
}
