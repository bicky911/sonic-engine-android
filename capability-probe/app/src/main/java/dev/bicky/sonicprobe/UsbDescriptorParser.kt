package dev.bicky.sonicprobe

data class UsbDeviceDescriptorReport(
    val usbVersionBcd: Int,
    val deviceClass: Int,
    val deviceSubclass: Int,
    val deviceProtocol: Int,
    val vendorId: Int,
    val productId: Int,
    val deviceVersionBcd: Int,
    val configurationCount: Int
)

data class UsbConfigurationDescriptorReport(
    val interfaceCount: Int,
    val configurationValue: Int,
    val attributes: Int,
    val maxPower: Int
)

data class UsbEndpointDescriptorReport(
    val address: Int,
    val direction: String,
    val endpointNumber: Int,
    val attributes: Int,
    val transferType: Int,
    val synchronizationType: Int,
    val usageType: Int,
    val maxPacketSize: Int,
    val interval: Int
)

data class UsbInterfaceDescriptorReport(
    val configurationValue: Int?,
    val interfaceNumber: Int,
    val alternateSetting: Int,
    val declaredEndpointCount: Int,
    val interfaceClass: Int,
    val interfaceSubclass: Int,
    val interfaceProtocol: Int,
    val audioClassVersionBcd: Int?,
    val classSpecificInterfaceSubtypes: List<Int>,
    val endpoints: List<UsbEndpointDescriptorReport>
)

data class UsbDescriptorParseResult(
    val descriptorByteCount: Int,
    val status: String,
    val device: UsbDeviceDescriptorReport?,
    val configurations: List<UsbConfigurationDescriptorReport>,
    val interfaces: List<UsbInterfaceDescriptorReport>,
    val unknownDescriptorTypes: List<Int>
)

/**
 * Parses the length-prefixed descriptor stream returned by UsbDeviceConnection.getRawDescriptors().
 *
 * This initial placeholder intentionally reports that parsing is not implemented. Keep all parsing
 * logic pure so synthetic descriptor fixtures can exercise malformed and truncated input safely.
 */
fun parseUsbDescriptors(raw: ByteArray): UsbDescriptorParseResult =
    UsbDescriptorParseResult(
        descriptorByteCount = raw.size,
        status = "PARSER_NOT_IMPLEMENTED",
        device = null,
        configurations = emptyList(),
        interfaces = emptyList(),
        unknownDescriptorTypes = emptyList()
    )
