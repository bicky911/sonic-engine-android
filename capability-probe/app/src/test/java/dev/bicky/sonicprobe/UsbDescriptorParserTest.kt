package dev.bicky.sonicprobe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbDescriptorParserTest {
    @Test
    fun parsesAudioControlStreamingInterfacesAndIsochronousPlaybackEndpoint() {
        val raw = descriptorStream(
            deviceDescriptor(vendorId = 0x1234, productId = 0x5678, configurations = 1),
            configurationDescriptor(totalLength = 9 + 9 + 9 + 9 + 9 + 7, interfaces = 2),
            interfaceDescriptor(number = 0, alternate = 0, endpoints = 0, clazz = 1, subclass = 1, protocol = 0),
            audioControlHeader(versionBcd = 0x0200),
            interfaceDescriptor(number = 1, alternate = 0, endpoints = 0, clazz = 1, subclass = 2, protocol = 0x20),
            interfaceDescriptor(number = 1, alternate = 1, endpoints = 1, clazz = 1, subclass = 2, protocol = 0x20),
            audioStreamingGeneral(),
            endpointDescriptor(address = 0x01, attributes = 0x05, maxPacketSize = 192, interval = 1)
        )

        val result = parseUsbDescriptors(raw)

        assertEquals("OK", result.status)
        assertEquals(raw.size, result.descriptorByteCount)
        assertNotNull(result.device)
        assertEquals(0x1234, result.device!!.vendorId)
        assertEquals(0x5678, result.device!!.productId)
        assertEquals(0x0200, result.device!!.usbVersionBcd)
        assertEquals(1, result.configurations.size)
        assertEquals(3, result.interfaces.size)

        val control = result.interfaces[0]
        assertEquals(1, control.interfaceClass)
        assertEquals(1, control.interfaceSubclass)
        assertEquals(0x0200, control.audioClassVersionBcd)
        assertTrue(control.classSpecificInterfaceSubtypes.contains(1))

        val streamingAltZero = result.interfaces[1]
        val streamingAltOne = result.interfaces[2]
        assertEquals(0, streamingAltZero.alternateSetting)
        assertEquals(1, streamingAltOne.alternateSetting)
        assertEquals(2, streamingAltOne.interfaceSubclass)
        assertEquals(1, streamingAltOne.declaredEndpointCount)
        assertTrue(streamingAltOne.classSpecificInterfaceSubtypes.contains(1))

        val endpoint = streamingAltOne.endpoints.single()
        assertEquals("OUT", endpoint.direction)
        assertEquals(1, endpoint.endpointNumber)
        assertEquals(1, endpoint.transferType)
        assertEquals(1, endpoint.synchronizationType)
        assertEquals(0, endpoint.usageType)
        assertEquals(192, endpoint.maxPacketSize)
        assertEquals(1, endpoint.interval)
    }

    @Test
    fun keepsEveryInterfaceAlternateSettingAsASeparateRecord() {
        val raw = descriptorStream(
            configurationDescriptor(totalLength = 9 + 9 + 9 + 9, interfaces = 1),
            interfaceDescriptor(number = 2, alternate = 0, endpoints = 0, clazz = 1, subclass = 2, protocol = 0x20),
            interfaceDescriptor(number = 2, alternate = 1, endpoints = 1, clazz = 1, subclass = 2, protocol = 0x20),
            endpointDescriptor(address = 0x02, attributes = 0x02, maxPacketSize = 64, interval = 0)
        )

        val result = parseUsbDescriptors(raw)

        assertEquals(listOf(0, 1), result.interfaces.map { it.alternateSetting })
        assertEquals(0, result.interfaces[0].endpoints.size)
        assertEquals(1, result.interfaces[1].endpoints.size)
    }

    @Test
    fun decodesEndpointTransferSynchronizationUsageAndDirectionFields() {
        val raw = descriptorStream(
            interfaceDescriptor(number = 1, alternate = 1, endpoints = 3, clazz = 1, subclass = 2, protocol = 0x20),
            endpointDescriptor(address = 0x81, attributes = 0x01, maxPacketSize = 96, interval = 1),
            endpointDescriptor(address = 0x02, attributes = 0x25, maxPacketSize = 192, interval = 1),
            endpointDescriptor(address = 0x83, attributes = 0x03, maxPacketSize = 16, interval = 4)
        )

        val endpoints = parseUsbDescriptors(raw).interfaces.single().endpoints

        assertEquals("IN", endpoints[0].direction)
        assertEquals(1, endpoints[0].transferType)
        assertEquals(0, endpoints[0].synchronizationType)
        assertEquals(0, endpoints[0].usageType)

        assertEquals("OUT", endpoints[1].direction)
        assertEquals(1, endpoints[1].transferType)
        assertEquals(1, endpoints[1].synchronizationType)
        assertEquals(2, endpoints[1].usageType)

        assertEquals("IN", endpoints[2].direction)
        assertEquals(3, endpoints[2].transferType)
    }

    @Test
    fun preservesUnknownDescriptorTypesInsteadOfDroppingThem() {
        val raw = descriptorStream(
            byteArrayOf(2, 0xFF.toByte())
        )

        val result = parseUsbDescriptors(raw)

        assertEquals("OK", result.status)
        assertTrue(result.unknownDescriptorTypes.contains(0xFF))
    }

    @Test
    fun rejectsZeroLengthDescriptorWithoutLooping() {
        val result = parseUsbDescriptors(byteArrayOf(0, 2, 9, 9))

        assertTrue(result.status.startsWith("MALFORMED"))
        assertEquals(0, result.configurations.size)
    }

    @Test
    fun rejectsOneByteDescriptorHeader() {
        val result = parseUsbDescriptors(byteArrayOf(1))

        assertTrue(result.status.startsWith("MALFORMED"))
    }

    @Test
    fun reportsTruncatedDescriptorAndKeepsEarlierRecords() {
        val raw = descriptorStream(
            deviceDescriptor(vendorId = 0x1111, productId = 0x2222, configurations = 1),
            byteArrayOf(9, 2, 32)
        )

        val result = parseUsbDescriptors(raw)

        assertTrue(result.status.startsWith("TRUNCATED"))
        assertNotNull(result.device)
        assertEquals(0x1111, result.device!!.vendorId)
        assertEquals(0, result.configurations.size)
    }

    private fun descriptorStream(vararg descriptors: ByteArray): ByteArray =
        descriptors.fold(ByteArray(0)) { acc, descriptor -> acc + descriptor }

    private fun deviceDescriptor(vendorId: Int, productId: Int, configurations: Int) = byteArrayOf(
        18, 1, 0x00, 0x02, 0, 0, 0, 64,
        vendorId.toByte(), (vendorId shr 8).toByte(),
        productId.toByte(), (productId shr 8).toByte(),
        0x00, 0x01, 0, 0, 0, configurations.toByte()
    )

    private fun configurationDescriptor(totalLength: Int, interfaces: Int) = byteArrayOf(
        9, 2, totalLength.toByte(), (totalLength shr 8).toByte(),
        interfaces.toByte(), 1, 0, 0x80.toByte(), 50
    )

    private fun interfaceDescriptor(
        number: Int,
        alternate: Int,
        endpoints: Int,
        clazz: Int,
        subclass: Int,
        protocol: Int
    ) = byteArrayOf(
        9, 4, number.toByte(), alternate.toByte(), endpoints.toByte(),
        clazz.toByte(), subclass.toByte(), protocol.toByte(), 0
    )

    private fun audioControlHeader(versionBcd: Int) = byteArrayOf(
        9, 0x24, 0x01, versionBcd.toByte(), (versionBcd shr 8).toByte(),
        1, 1, 0, 0
    )

    private fun audioStreamingGeneral() = byteArrayOf(
        7, 0x24, 0x01, 1, 1, 0, 0
    )

    private fun endpointDescriptor(address: Int, attributes: Int, maxPacketSize: Int, interval: Int) =
        byteArrayOf(
            7, 5, address.toByte(), attributes.toByte(),
            maxPacketSize.toByte(), (maxPacketSize shr 8).toByte(), interval.toByte()
        )
}
